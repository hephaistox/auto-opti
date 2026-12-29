(ns auto-opti.execution.impl.http
  "The least of an HTTP client, without dependency: `fetch` in JavaScript, the client of the JDK on the JVM."
  {:no-doc true}
  #?(:clj (:import [java.net URI]
                   [java.net.http
                    HttpClient
                    HttpClient$Redirect
                    HttpRequest
                    HttpRequest$BodyPublishers
                    HttpResponse
                    HttpResponse$BodyHandlers]
                   [java.time Duration]
                   [java.util.function BiConsumer])))

(def ^:private timeout-ms "How long an answer is waited for." 30000)

#?(:clj (def ^:private client
          (delay (-> (HttpClient/newBuilder)
                     (.connectTimeout (Duration/ofMillis timeout-ms))
                     (.followRedirects HttpClient$Redirect/NORMAL)
                     .build))))

#?(:clj (defn- http-request
          ^HttpRequest [{:keys [method url headers body]}]
          (let [builder (-> (HttpRequest/newBuilder (URI/create url))
                            (.timeout (Duration/ofMillis timeout-ms))
                            (.method (.toUpperCase (name method))
                                     (if body
                                       (HttpRequest$BodyPublishers/ofString body)
                                       (HttpRequest$BodyPublishers/noBody))))]
            (doseq [[k v] headers] (.header builder k v))
            (.build builder))))

(defn send!
  "Sends the request `{:method :url :headers :body}`, whose body is a string or `nil`, and returns at once. `on-answer` is
  called once, with `{:status :body}`, the body being a string, or with `{:error message}` when there is no answer."
  [request on-answer]
  #?(:clj (when-let [http-request
                     (try (http-request request)
                          (catch IllegalArgumentException e (on-answer {:error (str e)}) nil))]
            (-> ^HttpClient @client
                (.sendAsync http-request (HttpResponse$BodyHandlers/ofString))
                (.whenComplete (reify
                                BiConsumer
                                  (accept [_ response e]
                                    (on-answer (if e
                                                 {:error (str e)}
                                                 {:status (.statusCode ^HttpResponse response)
                                                  :body (.body ^HttpResponse response)})))))))
     :cljs (let [{:keys [method url headers body]} request]
             (-> (js/fetch url
                           (clj->js (cond-> {:method (.toUpperCase (name method))
                                             :headers headers
                                             :signal (js/AbortSignal.timeout timeout-ms)}
                                      body (assoc :body body))))
                 (.then (fn [^js response]
                          (-> (.text response)
                              (.then (fn [text]
                                       {:status (.-status response)
                                        :body text})))))
                 (.catch (fn [e] {:error (str e)}))
                 (.then on-answer))))
  nil)

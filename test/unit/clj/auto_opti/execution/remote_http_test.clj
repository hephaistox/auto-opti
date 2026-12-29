(ns auto-opti.execution.remote-http-test
  "The remote executor and the Ring handlers together, through a true HTTP server, the one of the JDK."
  (:require
   [auto-opti                :as-alias opti]
   [auto-opti.execution      :as sut]
   [auto-opti.execution.ring :as opt-exec-ring]
   [clojure.edn              :as edn]
   [clojure.string           :as str]
   [clojure.test             :refer [deftest is testing]])
  (:import [com.sun.net.httpserver HttpExchange HttpHandler HttpServer]
           [java.net InetAddress InetSocketAddress]
           [java.util.concurrent CountDownLatch TimeUnit]))

(defn- serve
  "Answers the `exchange` with the `handlers`: the routes and the format, that an application gives."
  [handlers ^HttpExchange exchange]
  (let [verb ({"POST" :launch
               "GET" :result
               "DELETE" :stop}
              (.getRequestMethod exchange))
        body (slurp (.getRequestBody exchange) :encoding "UTF-8")
        {:keys [status body]}
        ((get handlers verb)
         {:body-params (when (seq body) (edn/read-string body))
          :path-params {:task-id (last (str/split (.getPath (.getRequestURI exchange)) #"/"))}})
        content (.getBytes (pr-str body) "UTF-8")]
    (.sendResponseHeaders exchange status (count content))
    (with-open [out (.getResponseBody exchange)] (.write out content))))

(defn- with-server
  "Calls `f` with a remote executor on a server launching the tasks of `registry`."
  [registry f]
  (let [handlers (opt-exec-ring/handlers (sut/local registry 2))
        server (HttpServer/create (InetSocketAddress. (InetAddress/getLoopbackAddress) 0) 0)
        url (str "http://127.0.0.1:" (.getPort (.getAddress server)) "/tasks")
        task-request (fn [method]
                       (fn [id]
                         {:method method
                          :url (str url "/" id)}))]
    (.createContext server
                    "/tasks"
                    (reify
                     HttpHandler
                       (handle [_ exchange] (serve handlers exchange))))
    (.start server)
    (try (f (sut/remote #::opti{:routes {:launch {:method :post
                                                  :url url}
                                         :result (task-request :get)
                                         :stop (task-request :delete)}
                                :poll-ms 5}))
         (finally (.stop server 0)))))

(defn- launch
  "The task and the promise of its end."
  [executor task-name task-data]
  (let [ended (promise)]
    [(sut/launch executor task-name task-data {::opti/on-end #(deliver ended %)}) ended]))

(defn- wait-for [[task ended]] (is (identical? task (deref ended 5000 :too-late))) task)

(deftest through-http-test
  (with-server
   {:square #(* % %)
    :identity identity
    :draw (fn [value]
            {::opti/error {:value value
                           :expected [0 10]}})
    :failing (fn [_] (throw (ex-info "wrong" {})))}
   (fn [executor]
     (testing "The same results as in this process"
       (is (= (mapv #(* % %) (range 20))
              (->> (range 20)
                   (mapv #(launch executor :square %))
                   (mapv #(sut/result executor (wait-for %)))))))
     (testing "The data go and come back as they are"
       (let [data {:a #{1.5 "é"}
                   "b" [nil #uuid "54b9758a-906f-4ec9-b1eb-1efef7f67e3b"]}]
         (is (= data (sut/result executor (wait-for (launch executor :identity data)))))))
     (testing "A domain error comes back as the function has returned it"
       (is (= #::opti{:status :failed
                      :reason :domain-error
                      :error {:value -2
                              :expected [0 10]}}
              (sut/state executor (wait-for (launch executor :draw -2))))))
     (testing "The failures are the ones of the server"
       (is (= #::opti{:status :failed
                      :reason :error
                      :message "The task has failed on the server"}
              (sut/state executor (wait-for (launch executor :failing 1)))))
       (is (= :not-found
              (::opti/reason (sut/state executor (wait-for (launch executor :unknown 1))))))))))

(deftest stop-through-http-test
  (let [started (promise)
        interrupted (promise)
        release (CountDownLatch. 1)]
    (with-server
     {:wait (fn [_]
              (deliver started true)
              (try (.await release 5 TimeUnit/SECONDS)
                   (catch InterruptedException e (deliver interrupted true) (throw e))))}
     (fn [executor]
       (let [[task _] (launch executor :wait nil)]
         (is (true? (deref started 5000 :too-late)))
         (is (= :cancelled (::opti/reason (sut/stop executor task))))
         (is (true? (deref interrupted 5000 :too-late)) "The task is stopped on the server"))))))

(deftest no-server-test
  (let [executor (with-server {} identity)]
    (is (= :remote-error
           (::opti/reason (sut/state executor (wait-for (launch executor :square 1))))))))

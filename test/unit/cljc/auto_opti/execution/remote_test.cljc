(ns auto-opti.execution.remote-test
  "The remote executor, on a server played by a function."
  (:require
   #?(:clj [clojure.test :refer [deftest is testing]]
      :cljs [cljs.test :refer [async deftest is testing] :include-macros true])
   [auto-opti           :as-alias opti]
   [auto-opti.execution :as sut]
   [clojure.edn         :as edn]))

(def ^:private routes
  {:launch {:method :post
            :url "/tasks"
            :headers {"Authorization" "me"}}
   :result (fn [id]
             {:method :get
              :url (str "/tasks/" id)})
   :stop (fn [id]
           {:method :delete
            :url (str "/tasks/" id)})})

(defn- server
  "A `send-fn` giving, for each method, its answers one after the other, the last one again and again. The requests are
  kept in the atom `requests`."
  [requests answers]
  (let [left (atom answers)]
    (fn [{:keys [method]
          :as request}
         on-answer]
      (swap! requests conj request)
      (let [[former _] (swap-vals! left update method #(if (next %) (rest %) %))]
        (on-answer (first (get former method)))))))

(defn- edn-answer
  [status body]
  {:status status
   :body (pr-str body)})

(def ^:private launched (edn-answer 202 {::opti/task-id "id-1"}))

(def ^:private running (edn-answer 200 {::opti/status :running}))

(defn- executor-on
  [requests answers]
  (sut/remote #::opti{:routes routes
                      :poll-ms 1
                      :send-fn (server requests answers)}))

(defn- once-over
  "Launches a task on `executor` and calls `check` with it once it is over. To be the last form of a test, as it is
  asynchronous in JavaScript."
  [executor check]
  #?(:clj (let [ended (promise)
                task (sut/launch executor :square 3 {::opti/on-end #(deliver ended %)})]
            (is (identical? task (deref ended 5000 :too-late)))
            (check task))
     :cljs (async done
                  (sut/launch executor :square 3 {::opti/on-end (fn [task] (check task) (done))}))))

(deftest validate-remote-test
  (is (nil? (sut/validate-remote {::opti/routes routes})))
  (is (every? some?
              (map sut/validate-remote
                   [nil
                    {}
                    {::opti/routes (dissoc routes :stop)}
                    {::opti/routes (assoc routes :launch "/tasks")}
                    #::opti{:routes routes
                            :poll-ms 0}])))
  (is (nil? (sut/remote {}))))

(deftest finished-test
  (let [requests (atom [])
        executor (executor-on requests
                              {:post [launched]
                               :get [running
                                     running
                                     (edn-answer 200
                                                 #::opti{:status :finished
                                                         :result {:a #{9}}})]})]
    (once-over
     executor
     (fn [task]
       (is (= {::opti/status :finished} (sut/state executor task)))
       (is (= {:a #{9}} (sut/result executor task)))
       (is (= [[:post "/tasks"] [:get "/tasks/id-1"] [:get "/tasks/id-1"] [:get "/tasks/id-1"]]
              (map (juxt :method :url) @requests))
           "The server is asked until the task is over")
       (let [{:keys [headers body]} (first @requests)]
         (is (= {"Accept" "application/edn"
                 "Authorization" "me"
                 "Content-Type" "application/edn"}
                headers))
         (is (= #::opti{:task-name :square
                        :task-data 3}
                (edn/read-string body))))))))

(deftest start-test
  (testing "The start of a task is told once, when the server says that it does not wait any more"
    (let [requests (atom [])
          started-after (atom [])
          waiting (edn-answer 200
                              #::opti{:status :running
                                      :waiting? true})
          executor (executor-on
                    requests
                    {:post [launched]
                     :get
                     [waiting waiting running running (edn-answer 200 #::opti{:status :finished})]})
          on-start (fn [task]
                     (is (= {::opti/status :running} (sut/state executor task)))
                     (swap! started-after conj (count @requests)))]
      #?(:clj (let [ended (promise)]
                (sut/launch executor
                            :square
                            3
                            #::opti{:on-start on-start
                                    :on-end #(deliver ended %)})
                (is (not= :too-late (deref ended 5000 :too-late)))
                (is (= [4] @started-after)))
         :cljs (async done
                      (sut/launch executor
                                  :square
                                  3
                                  #::opti{:on-start on-start
                                          :on-end (fn [_] (is (= [4] @started-after)) (done))}))))))

(deftest failed-on-the-server-test
  (let [failure #::opti{:status :failed
                        :reason :error
                        :message "wrong"}
        executor (executor-on (atom [])
                              {:post [launched]
                               :get [(edn-answer 200 failure)]})]
    (once-over executor
               (fn [task]
                 (is (= failure (sut/state executor task)) "The failure is the one of the server")
                 (is (nil? (sut/result executor task)))))))

(deftest launch-refused-test
  (let [requests (atom [])
        executor (executor-on requests {:post [(edn-answer 401 {:error :forbidden})]})]
    (once-over executor
               (fn [task]
                 (is (= [:failed :remote-error]
                        ((juxt ::opti/status ::opti/reason) (sut/state executor task))))
                 (is (= 1 (count @requests)) "A task is never sent twice")))))

(deftest unknown-answer-test
  (testing "A body that is not a map in EDN, as the page of a proxy"
    (let [executor (executor-on (atom [])
                                {:post [{:status 200
                                         :body "<html>Sign in</html>"}]})]
      (once-over executor #(is (= :remote-error (::opti/reason (sut/state executor %))))))))

(deftest network-failing-at-times-test
  (let [executor (executor-on (atom [])
                              {:post [launched]
                               :get [{:error "no network"}
                                     {:status 503
                                      :body ""}
                                     running
                                     {:error "no network"}
                                     (edn-answer 200
                                                 #::opti{:status :finished
                                                         :result 9})]})]
    (once-over executor
               #(is (= 9 (sut/result executor %)) "A few missing answers do not end the task"))))

(deftest network-lost-test
  (let [requests (atom [])
        executor (executor-on requests
                              {:post [launched]
                               :get [{:error "no network"}]})]
    (once-over executor
               (fn [task]
                 (is (= #::opti{:status :failed
                                :reason :remote-error
                                :message "no network"}
                        (sut/state executor task)))
                 (is (= 6 (count @requests)) "Given up after five missing answers")))))

(deftest forgotten-by-the-server-test
  (let [requests (atom [])
        executor (executor-on requests
                              {:post [launched]
                               :get [(edn-answer 404 {:error :task-not-found})]})]
    (once-over executor
               (fn [task]
                 (is (= :remote-error (::opti/reason (sut/state executor task))))
                 (is (= 2 (count @requests)) "Not asked again")))))

(deftest stop-test
  (let [cancelled #::opti{:status :failed
                          :reason :cancelled}
        methods-of #(map :method %)]
    (testing "A running task is over at once, and the server told"
      (let [requests (atom [])
            executor (sut/remote #::opti{:routes routes
                                         :poll-ms 60000
                                         :send-fn (server requests
                                                          {:post [launched]
                                                           :delete [{:error "no network"}]})})
            called (atom [])
            task (sut/launch executor
                             :square
                             3
                             {::opti/on-failure #(swap! called conj (::opti/reason %))})]
        (is (= #::opti{:status :running
                       :waiting? true}
               (sut/state executor task)))
        (is (= cancelled (sut/stop executor task) (sut/stop executor task)))
        (is (= [:cancelled] @called))
        (is (= [:post :delete] (methods-of @requests)) "Told once")))
    (testing "Before the server has given the id of the task, it is told once the id is known"
      (let [requests (atom [])
            answer (atom nil)
            executor (sut/remote #::opti{:routes routes
                                         :send-fn (fn [request on-answer]
                                                    (swap! requests conj request)
                                                    (reset! answer on-answer))})
            task (sut/launch executor :square 3)]
        (is (= cancelled (sut/stop executor task)))
        (is (= [:post] (methods-of @requests)))
        (@answer launched)
        (is (= [[:post "/tasks"] [:delete "/tasks/id-1"]] (map (juxt :method :url) @requests)))
        (is (= cancelled (sut/state executor task)))))))

(deftest wrong-url-test
  (testing
    "With the client of the platform, launching to a wrong address fails the task, and does not throw"
    (let [executor (sut/remote {::opti/routes
                                (assoc-in routes [:launch :url] "http://not a host/tasks")})]
      (once-over executor #(is (= :remote-error (::opti/reason (sut/state executor %))))))))

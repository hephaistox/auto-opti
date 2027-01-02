(ns auto-opti.execution.ring-test
  (:require
   [auto-opti                :as-alias opti]
   [auto-opti.execution      :as opt-exec]
   [auto-opti.execution.ring :as sut]
   [clojure.test             :refer [deftest is testing]])
  (:import [java.io ByteArrayInputStream]
           [java.util.concurrent CountDownLatch TimeUnit]))

(def ^:private registry
  {:square #(* % %)
   :failing (fn [_] (throw (ex-info "wrong" {})))
   :identity identity})

(defn- answer
  "The status and the body of the answer of the handler `verb`, without header: the format is up to a middleware."
  [handlers verb request]
  (let [{:keys [status body headers]} ((get handlers verb) request)]
    (is (= {} headers))
    [status body]))

(defn- launch
  "The id of the task launched."
  [handlers task-name task-data]
  (let [[status {::opti/keys [task-id]}] (answer handlers
                                                 :launch
                                                 {:body-params #::opti{:task-name task-name
                                                                       :task-data task-data}})]
    (is (= 202 status))
    (is (string? task-id))
    task-id))

(defn- result-once-over
  "The answer of `:result` for the task `id`, asked until the task is over, as a caller would do."
  [handlers id]
  (loop [nb-left 500]
    (let [[_ {::opti/keys [status]}
           :as
           result]
          (answer handlers :result {:params {:task-id id}})]
      (if (and (= :running status) (pos? nb-left))
        (do (Thread/sleep 10) (recur (dec nb-left)))
        result))))

(deftest finished-task-test
  (let [handlers (sut/handlers (opt-exec/local registry))
        id (launch handlers :square 3)]
    (is (= [200
            #::opti{:status :finished
                    :result 9}]
           (result-once-over handlers id)))
    (testing "The id is found where the usual routers put it"
      (doseq [params [:path-params :route-params :params]]
        (is (= [200 {::opti/status :finished}] (answer handlers :state {params {:task-id id}})))))
    (testing "A nil result is told from no result"
      (is (= [200
              #::opti{:status :finished
                      :result nil}]
             (result-once-over handlers (launch handlers :identity nil)))))))

(deftest body-test
  (let [handlers (sut/handlers (opt-exec/local registry))
        result-of (fn [request]
                    (let [[status {::opti/keys [task-id]}] (answer handlers :launch request)]
                      (is (= 202 status))
                      (::opti/result (second (result-once-over handlers task-id)))))
        body #::opti{:task-name :square
                     :task-data 3}]
    (is (= 9 (result-of {:body-params body}) (result-of {:body body}))
        "The decoded body is where the usual middlewares put it")
    (is (= 9
           (result-of {:body-params body
                       :body (ByteArrayInputStream. (byte-array 0))}))
        "The raw body is ignored")
    (is (= 9 (result-of {:body-params (assoc body ::opti/task-name "square")}))
        "A name is a string in JSON")))

(deftest failed-task-test
  (let [handlers (sut/handlers (opt-exec/local registry))]
    (is (= [200
            #::opti{:status :failed
                    :reason :error
                    :message "The task has failed on the server"}]
           (result-once-over handlers (launch handlers :failing 1)))
        "Neither the exception nor its message, which may tell of the inside of the server")
    (is (= [200
            #::opti{:status :failed
                    :reason :not-found
                    :task-name :unknown}]
           (result-once-over handlers (launch handlers :unknown 1)))
        "Only the tasks of the registry can be launched")))

(deftest stop-test
  (let [release (CountDownLatch. 1)
        handlers (sut/handlers (opt-exec/local {:wait (fn [_] (.await release 5 TimeUnit/SECONDS))}
                                               2))
        id (launch handlers :wait nil)
        request {:params {:task-id id}}]
    (is (= [200 :running] (update (answer handlers :result request) 1 ::opti/status)))
    (is (= [200
            #::opti{:status :failed
                    :reason :cancelled}]
           (answer handlers :stop request)
           (answer handlers :state request)))
    (.countDown release)))

(deftest wrong-requests-test
  (let [handlers (sut/handlers (opt-exec/local registry))]
    (testing "Without a decoded body, or without a task name"
      (doseq [body [nil
                    ""
                    "{:auto-opti/task-name :square}"
                    [1]
                    {}
                    {::opti/task-name ""}
                    {::opti/task-name 1}]]
        (is (= 400 (first (answer handlers :launch {:body-params body}))) (pr-str body))))
    (testing "An unknown task"
      (is (= [404 404 404]
             (map #(first (answer handlers % {:params {:task-id "unknown"}}))
                  [:state :stop :result])))
      (is (= 404 (first (answer handlers :state {})))))))

(deftest retention-refused-test
  (doseq [retention-ms [-1 nil "3600000"]]
    (is (nil? (sut/handlers (opt-exec/local registry) retention-ms)))
    (is (seq (get-in (sut/validate-retention-ms retention-ms) [:retention-ms :error]))
        "What was expected is told"))
  (is (nil? (sut/validate-retention-ms sut/default-retention-ms))))

(deftest retention-test
  (let [handlers (sut/handlers (opt-exec/local registry) 0)
        id (launch handlers :square 3)]
    (is (= 200 (first (result-once-over handlers id))))
    ;; The end of a task is noted just after its state changes: another launch may be needed to see it.
    (is (some (fn [_]
                (launch handlers :square 4)
                (Thread/sleep 10)
                (= 404 (first (answer handlers :state {:params {:task-id id}}))))
              (range 100))
        "A task over for longer than the retention is forgotten at the next launch")))

(deftest domain-error-test
  (let [error {:value -2
               :expected [0 10]}
        handlers (sut/handlers (opt-exec/local {:draw (constantly {::opti/error error})}))
        id (launch handlers :draw nil)
        failure [200
                 #::opti{:status :failed
                         :reason :domain-error
                         :error error}]]
    (is (= failure (result-once-over handlers id) (answer handlers :state {:params {:task-id id}}))
        "The error foreseen by the function is sent as it is")))

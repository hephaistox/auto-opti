(ns auto-opti.execution.supervised-test
  "The executor watching the tasks of another one, played by a port that ends its tasks when it is told to."
  (:require
   #?(:clj [clojure.test :refer [deftest is testing]]
      :cljs [cljs.test :refer [async deftest is testing] :include-macros true])
   [auto-opti                    :as-alias opti]
   [auto-opti.execution          :as sut]
   [auto-opti.execution.protocol :as opt-exec-protocol]))

(defn- played
  "An executor whose attempt number `n`, from `1`, begins at once, then ends when `(outcome-of n)` is a map, `{:result}` or
  `{:state}`, and never otherwise; when it is `:waiting`, it does not even begin. What it is asked is kept in the atom `asked`."
  [asked outcome-of]
  (reify
   opt-exec-protocol/ExecutionPort
     (launch [_ task-name task-data {::opti/keys [on-start on-success on-failure]}]
       (let [n (count (filter #(= :launch (first %))
                              (swap! asked conj [:launch task-name task-data])))
             outcome (outcome-of n)
             {:keys [result state]} (when (map? outcome) outcome)
             task {:n n
                   :on-failure on-failure}]
         (when (not= :waiting outcome) (on-start task))
         (cond
           result (on-success result)
           state (on-failure state))
         task))
     (state [_ _] nil)
     (stop [_ {:keys [n on-failure]}]
       (swap! asked conj [:stop n])
       (on-failure #::opti{:status :failed
                           :reason :cancelled}))
     (result [_ _] nil)))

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

(defn- supervised
  [executor alive-fn]
  (sut/supervised executor
                  #::opti{:timeout-ms 1
                          :alive-fn alive-fn
                          :max-replays 2}))

(deftest validate-supervised-test
  (let [params #::opti{:timeout-ms 1
                       :alive-fn (constantly true)}]
    (is (nil? (sut/validate-supervised params)))
    (is (every? some?
                (map sut/validate-supervised
                     [nil
                      (dissoc params ::opti/alive-fn)
                      (dissoc params ::opti/timeout-ms)
                      (assoc params ::opti/timeout-ms 0)
                      (assoc params ::opti/max-replays -1)])))
    (is (nil? (sut/supervised (sut/blocking {}) {})))
    (is (nil? (sut/supervised nil params)) "An executor that was refused")))

(deftest over-in-time-test
  (let [asked (atom [])
        looked-at (atom 0)
        executor (supervised (played asked (constantly {:result 9}))
                             (fn [_] (swap! looked-at inc) false))]
    (once-over executor
               (fn [task]
                 (is (= [{::opti/status :finished} 9]
                        [(sut/state executor task) (sut/result executor task)]))
                 (is (= [[:launch :square 3]] @asked))
                 (is (zero? @looked-at))))))

(deftest failure-test
  (testing "A failure is an end as any other: it is not replayed"
    (let [asked (atom [])
          state #::opti{:status :failed
                        :reason :domain-error
                        :error {:value -2}}
          executor (supervised (played asked (constantly {:state state})) (constantly false))]
      (once-over executor
                 (fn [task] (is (= state (sut/state executor task))) (is (= 1 (count @asked))))))))

(deftest replay-test
  (testing
    "Alive, a task is left alone; found stopped, it is given up, then launched again with the same data"
    (let [asked (atom [])
          looked-at (atom [])
          executor (supervised (played asked #(when (= 2 %) {:result 9}))
                               (fn [attempt] (< (count (swap! looked-at conj attempt)) 3)))]
      (once-over executor
                 (fn [task]
                   (is (= 9 (sut/result executor task)))
                   (is (= [[:launch :square 3] [:stop 1] [:launch :square 3]] @asked))
                   (is (= (repeat 3 [:square 3 1])
                          (map (juxt ::opti/task-name ::opti/task-data (comp :n ::opti/task))
                               @looked-at))))))))

(deftest given-up-test
  (testing "Found stopped after its last replay, a task fails"
    (let [asked (atom [])
          executor (supervised (played asked (constantly nil)) (constantly false))]
      (once-over executor
                 (fn [task]
                   (is (= #::opti{:status :failed
                                  :reason :not-alive
                                  :nb-replays 2}
                          (sut/state executor task)))
                   (is (= 3 (count (filter #(= :launch (first %)) @asked)))))))))

(deftest unknown-liveness-test
  (testing "When the liveness function throws, the task is left alone"
    (let [asked (atom [])
          nb-looks (atom 0)
          executor (supervised
                    (played asked #(when (= 2 %) {:result 9}))
                    (fn [_] (if (= 1 (swap! nb-looks inc)) (throw (ex-info "Unknown" {})) false)))]
      (once-over
       executor
       (fn [_] (is (= 2 @nb-looks)) (is (= 2 (count (filter #(= :launch (first %)) @asked)))))))))

(deftest stop-test
  (let [asked (atom [])
        ended (atom 0)
        executor (sut/supervised (played asked (constantly nil))
                                 #::opti{:timeout-ms 60000
                                         :alive-fn (constantly true)})
        task (sut/launch executor :square 3 {::opti/on-end (fn [_] (swap! ended inc))})]
    (is (= {::opti/status :running} (sut/state executor task)))
    (dotimes [_ 2]
      (is (= #::opti{:status :failed
                     :reason :cancelled}
             (sut/stop executor task))))
    (is (= [[:launch :square 3] [:stop 1]] @asked) "The task watched is stopped too")
    (is (= 1 @ended))))

(deftest waiting-test
  (testing "A task waiting for its turn is not looked at, however long it waits"
    (let [asked (atom [])
          looked-at (atom 0)
          executor (supervised (played asked (constantly :waiting))
                               (fn [_] (swap! looked-at inc) false))
          task (sut/launch executor :square 3)
          check (fn []
                  (is (zero? @looked-at))
                  (is (= [[:launch :square 3]] @asked))
                  (is (= #::opti{:status :running
                                 :waiting? true}
                         (sut/state executor task))))]
      #?(:clj (do (Thread/sleep 50) (check))
         :cljs (async done (js/setTimeout (fn [] (check) (done)) 50))))))

(ns auto-opti.execution-parallel-test
  "The local executor with several tasks at once, on the JVM only."
  (:require
   [auto-opti                :as-alias opti]
   [auto-opti.execution      :as sut]
   [auto-opti.execution-test :as execution-test]
   [clojure.test             :refer [deftest is testing]])
  (:import [java.util.concurrent CountDownLatch TimeUnit]))

(defn- wait-for [promise*] (deref promise* 5000 :too-late))

(defn- await-latch [^CountDownLatch latch] (.await latch 5 TimeUnit/SECONDS))

(defn- run-all
  "The results of the task `task-name` with each of the `datas`, in their order, once all are over."
  [executor task-name datas]
  (->> datas
       (mapv (fn [data]
               (let [ended (promise)]
                 [(sut/launch executor task-name data {::opti/on-end #(deliver ended %)}) ended])))
       (mapv
        (fn [[task ended]] (is (identical? task (wait-for ended))) (sut/result executor task)))))

(deftest same-results-test
  (is (= (run-all (sut/local {:dart execution-test/in-the-disk} 1) :dart (range 500))
         (run-all (sut/local {:dart execution-test/in-the-disk} 4) :dart (range 500)))
      "The same results, one at a time or in parallel"))

(deftest nb-parallel-test
  (testing "Three tasks run at once: each waits for the two others"
    (let [together (CountDownLatch. 3)]
      (is (= [true true true]
             (run-all (sut/local {:meet (fn [_] (.countDown together) (await-latch together))} 3)
                      :meet
                      (range 3))))))
  (testing "Never more than asked"
    (let [running (atom 0)
          most (atom 0)]
      (run-all (sut/local
                {:count
                 (fn [_] (swap! most max (swap! running inc)) (Thread/sleep 2) (swap! running dec))}
                3)
               :count
               (range 40))
      (is (<= 2 @most 3)))))

(def ^:dynamic *factor* 1)

(deftest bindings-test
  (is (= [6] (binding [*factor* 3] (run-all (sut/local {:scale #(* *factor* %)} 2) :scale [2])))
      "A task sees the dynamic variables of its caller, as when it is sequential"))

(deftest running-then-stop-test
  (let [started (promise)
        interrupted (promise)
        called (atom [])
        executor (sut/local {:identity identity
                             :sleep (fn [_]
                                      (deliver started true)
                                      (try (Thread/sleep 60000)
                                           (catch InterruptedException e
                                             (deliver interrupted true)
                                             (throw e))))}
                            2)
        task (sut/launch executor
                         :sleep
                         nil
                         #::opti{:on-success (fn [_] (swap! called conj :success))
                                 :on-failure #(swap! called conj (::opti/reason %))
                                 :on-end (fn [_] (swap! called conj :end))})]
    (is (true? (wait-for started)))
    (is (= {::opti/status :running} (sut/state executor task)))
    (is (nil? (sut/result executor task)) "Asking for the result does not wait")
    (is (= #::opti{:status :failed
                   :reason :cancelled}
           (sut/stop executor task)))
    (is (true? (wait-for interrupted)) "Its thread is interrupted")
    (is (= [42] (run-all executor :identity [42])) "The executor still runs tasks")
    (is (= :cancelled (::opti/reason (sut/state executor task))) "It stays cancelled")
    (is (= [:cancelled :end] @called)
        "A stopped task is a failure, its callbacks are called once")))

(deftest stop-a-waiting-task-test
  (let [release (CountDownLatch. 1)
        run? (atom false)
        executor (sut/local {:busy (fn [_] (await-latch release))
                             :run (fn [_] (reset! run? true))
                             :identity identity}
                            2)]
    (dotimes [_ 2] (sut/launch executor :busy nil))
    (let [waiting (sut/launch executor :run nil)]
      (is (= #::opti{:status :running
                     :waiting? true}
             (sut/state executor waiting)))
      (is (= :cancelled (::opti/reason (sut/stop executor waiting)))))
    (.countDown release)
    (is (= [1] (run-all executor :identity [1])))
    (is (false? @run?) "A task stopped before its turn is never run")))

(deftest failed-task-test
  (let [executor (sut/local {:failing (fn [_] (throw (AssertionError. "wrong")))} 2)
        ended (promise)
        task (sut/launch executor :failing nil {::opti/on-end #(deliver ended %)})]
    (is (identical? task (wait-for ended)))
    (is (= [:failed :error "wrong"]
           ((juxt ::opti/status ::opti/reason ::opti/message) (sut/state executor task))))))

(deftest supervised-test
  (testing
    "A task that hangs is interrupted, then replayed with its data and the dynamic variables of its caller"
    (let [nb-runs (atom 0)
          interrupted (promise)
          executor (sut/supervised (sut/local {:scale (fn [n]
                                                        (when (= 1 (swap! nb-runs inc))
                                                          (try (Thread/sleep 60000)
                                                               (catch InterruptedException e
                                                                 (deliver interrupted true)
                                                                 (throw e))))
                                                        (* *factor* n))})
                                   #::opti{:timeout-ms 50
                                           :alive-fn (fn [_] (not= 1 @nb-runs))})]
      (is (= [6] (binding [*factor* 3] (run-all executor :scale [2]))))
      (is (true? (wait-for interrupted)))
      (is (= 2 @nb-runs)))))

(deftest supervised-waiting-test
  (testing
    "The delay counts from the start of each task: those waiting for a thread are not looked at"
    (let [begun (atom #{})
          nb-runs (atom 0)
          too-early (atom [])
          executor (sut/supervised
                    (sut/local
                     {:slow (fn [n] (swap! begun conj n) (swap! nb-runs inc) (Thread/sleep 100) n)}
                     3)
                    #::opti{:timeout-ms 20
                            :alive-fn (fn [{::opti/keys [task-data]}]
                                        (or (contains? @begun task-data)
                                            (do (swap! too-early conj task-data) false)))})]
      (is (= (range 5) (run-all executor :slow (range 5))))
      (is (= [] @too-early))
      (is (= 5 @nb-runs) "None is replayed"))))

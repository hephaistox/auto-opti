(ns auto-opti.execution-test
  (:require
   #?(:clj [clojure.test :refer [deftest is testing]]
      :cljs [cljs.test :refer [async deftest is testing] :include-macros true])
   [auto-opti                     :as-alias opti]
   [auto-opti.execution           :as sut]
   [auto-opti.problems.montecarlo :as opt-mc]
   [auto-opti.seed                :as opt-seed]))

(defn- failing [_] (throw (ex-info "wrong" {:a 1})))

(deftest validate-nb-parallel-test
  (is (nil? (sut/validate-nb-parallel 1)))
  (is (every? #(some? (:nb-parallel (sut/validate-nb-parallel %))) [0 -1 1.5 nil "2"]))
  (testing "JavaScript has one thread"
    (is (= #?(:clj true
              :cljs false)
           (nil? (sut/validate-nb-parallel 2))))))

(deftest validate-registry-test
  (is (nil? (sut/validate-registry {:inc inc})))
  (is (every? #(some? (:registry (sut/validate-registry %))) [nil inc {"inc" inc} {:inc 1}])))

(deftest local-refused-test
  (is (nil? (sut/local nil)))
  (is (nil? (sut/local {} 0)))
  (is (nil? (sut/local {} "2"))))

(defn in-the-disk
  "Is the dart number `k` of the experiment in the disk? A task whose randomness only depends on its data."
  [k]
  (::opt-mc/in? (opt-mc/dart (opt-seed/at-address opt-seed/default [0 k]) 1.0)))

(def ^:private registry
  {:inc inc
   :identity identity
   :nothing (constantly nil)
   :failing failing
   :in-the-disk in-the-disk})

(defn- once-over
  "Launches the tasks `launches`, each `[task-name task-data]` or `[task-name task-data callbacks]`, and calls `check` with
  them once all are over. To be the last form of a test, as it is asynchronous in JavaScript."
  [executor launches check]
  (let [nb-left (atom (count launches))
        launch-all (fn [on-all-over]
                     (mapv (fn [[task-name
                                 task-data
                                 {::opti/keys [on-end]
                                  :as callbacks}]]
                             (sut/launch executor
                                         task-name
                                         task-data
                                         (assoc callbacks
                                                ::opti/on-end
                                                (fn [task]
                                                  (when on-end (on-end task))
                                                  (when (zero? (swap! nb-left dec))
                                                    (on-all-over))))))
                           launches))]
    #?(:clj (let [all-over (promise)
                  tasks (launch-all #(deliver all-over true))]
              (is (true? (deref all-over 5000 :too-late)))
              (check tasks))
       :cljs (async done
                    (let [tasks (atom nil)]
                      (reset! tasks (launch-all
                                     (fn [] (js/setTimeout #(do (check @tasks) (done)) 0)))))))))

(deftest results-test
  (let [executor (sut/local registry)]
    (once-over executor
               [[:inc 1] [:identity nil] [:identity false]]
               (fn [tasks]
                 (is (= [2 nil false] (map #(sut/result executor %) tasks))
                     "A result may be nil, or false")
                 (is (every? #(= {::opti/status :finished} (sut/state executor %)) tasks))
                 (is (= {::opti/status :finished} (sut/stop executor (first tasks)))
                     "Stopping a task already over does not change it")
                 (is (= 2 (sut/result executor (first tasks))))))))

(deftest failed-tasks-test
  (let [executor (sut/local registry)]
    (once-over executor
               [[:failing 1] [:unknown 1]]
               (fn [[failing-task unknown-task :as tasks]]
                 (is (= [:failed :error "wrong" {:a 1}]
                        ((juxt ::opti/status ::opti/reason
                               ::opti/message (comp ex-data ::opti/exception))
                         (sut/state executor failing-task)))
                     "The exception is kept, the caller goes on")
                 (is (= #::opti{:status :failed
                                :reason :not-found
                                :task-name :unknown}
                        (sut/state executor unknown-task)))
                 (is (= [nil nil] (map #(sut/result executor %) tasks)))))))

(deftest one-at-a-time-test
  (let [log (atom [])
        executor (sut/local {:log #(swap! log conj %)})]
    (once-over executor
               (mapv (fn [k] [:log k]) (range 20))
               (fn [_] (is (= (range 20) @log) "In the order of the launches")))))

(deftest callbacks-test
  (let [executor (sut/local registry)
        called (atom {})
        started {::opti/status :running}
        callbacks
        (fn [k]
          #::opti{:on-start #(swap! called update k (fnil conj []) [:start (sut/state executor %)])
                  :on-success #(swap! called update k (fnil conj []) [:success %])
                  :on-failure #(swap! called update k (fnil conj []) [:failure (::opti/reason %)])
                  :on-end #(swap! called update
                             k
                             (fnil conj [])
                             [:end (::opti/status (sut/state executor %))])})]
    (once-over
     executor
     [[:inc 1 (callbacks :success)]
      [:nothing 1 (callbacks :nil)]
      [:failing 1 (callbacks :error)]
      [:unknown 1 (callbacks :unknown)]
      [:failing 1 (select-keys (callbacks :only-end) [::opti/on-end])]
      [:failing 1 (select-keys (callbacks :only-success) [::opti/on-success])]
      [:inc 1 (assoc (callbacks :throwing) ::opti/on-success failing)]]
     (fn [tasks]
       (is
        (= {:success [[:start started] [:success 2] [:end :finished]]
            :nil [[:start started] [:success nil] [:end :finished]]
            :error [[:start started] [:failure :error] [:end :failed]]
            :unknown [[:failure :not-found] [:end :failed]]
            :only-end [[:end :failed]]
            :throwing [[:start started] [:end :finished]]}
           @called)
        "Start, unless there is nothing to run, success or failure, then end, each optional and called once")
       (is (= {::opti/status :finished} (sut/state executor (last tasks)))
           "A callback that throws does not change the task")))))

(deftest seeds-by-address-test
  (let [executor (sut/local registry)]
    (once-over executor
               (mapv (fn [k] [:in-the-disk k]) (range 50))
               (fn [tasks]
                 (is (= (mapv in-the-disk (range 50)) (mapv #(sut/result executor %) tasks))
                     "The executor gives the results of the functions called directly")))))

(deftest blocking-test
  (let [executor (sut/blocking registry)
        called (atom [])
        launch (fn [task-name]
                 (sut/launch executor
                             task-name
                             1
                             #::opti{:on-success #(swap! called conj [:success %])
                                     :on-failure #(swap! called conj
                                                    [:failure (::opti/reason %)])}))]
    (testing "The task is over when launch returns, its callbacks called"
      (let [task (launch :inc)]
        (is (= {::opti/status :finished} (sut/state executor task) (sut/stop executor task)))
        (is (= 2 (sut/result executor task)))
        (is (= [[:success 2]] @called))))
    (testing "A failure does not interrupt the caller"
      (is (= [:error :not-found]
             (map #(::opti/reason (sut/state executor (launch %))) [:failing :unknown])))
      (is (= [[:success 2] [:failure :error] [:failure :not-found]] @called)))
    (testing "Each result can be used before the next launch"
      (is (= 5 (nth (iterate #(sut/result executor (sut/launch executor :inc %)) 0) 5))))
    (is (= (mapv in-the-disk (range 50))
           (mapv #(sut/result executor (sut/launch executor :in-the-disk %)) (range 50)))
        "The same results as the functions called directly")
    (is (nil? (sut/blocking {"inc" inc})) "A registry refused")))

(deftest launch-never-waits-test
  (let [run? (atom false)
        executor (sut/local {:run (fn [_] (reset! run? true))
                             :wait (fn [release]
                                     #?(:clj (deref release 5000 nil)
                                        :cljs release))
                             :identity identity})
        release #?(:clj (promise)
                   :cljs nil)
        running (sut/launch executor :wait release)
        waiting (sut/launch executor :run nil)]
    (is (= :running (::opti/status (sut/state executor running))))
    (is (= #::opti{:status :running
                   :waiting? true}
           (sut/state executor waiting))
        "Even one at a time, launch returns before the end of the task")
    (is (= :cancelled (::opti/reason (sut/stop executor waiting))))
    #?(:clj (deliver release true))
    (once-over executor
               [[:identity 1]]
               (fn [_] (is (false? @run?) "A task stopped before its turn is never run")))))

(def ^:private out-of-range
  {:value -2
   :expected [0 10]})

(def ^:private checked-registry
  {:draw (fn [value] (if (<= 0 value 10) value {::opti/error (assoc out-of-range :value value)}))})

(deftest domain-error-test
  (let [seen (atom [])
        executor (sut/local checked-registry)
        failure #::opti{:status :failed
                        :reason :domain-error
                        :error out-of-range}]
    (testing "The same with a blocking executor"
      (let [executor (sut/blocking checked-registry)
            task (sut/launch executor :draw -2)]
        (is (= failure (sut/state executor task)))
        (is (nil? (sut/result executor task)))))
    (once-over executor
               [[:draw
                 -2
                 #::opti{:on-success #(swap! seen conj [:success %])
                         :on-failure #(swap! seen conj [:failure %])}]
                [:draw 3]]
               (fn [[refused drawn]]
                 (is (= failure (sut/state executor refused)) "The map of the function, unchanged")
                 (is (nil? (sut/result executor refused)))
                 (is (= [[:failure failure]] @seen))
                 (is (= 3 (sut/result executor drawn)))))))

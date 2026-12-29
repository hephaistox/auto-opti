(ns auto-opti.execution.impl.local
  "Adapter of the execution port running the tasks in this process: at most `nb-parallel` at once, or, when `blocking?`,
  each in the thread of the caller, during its launch.

  When it does not block:

  * On the JVM, the tasks run on a pool of `nb-parallel` platform threads, in the order of their launch.
  * In JavaScript, which has one thread, a task runs once the code launching it has given the hand back, one at a time.

  The `registry` maps the names of the tasks to their functions.

  A task holds its own state, nothing is kept by the adapter: a task the caller forgets is freed."
  {:no-doc true}
  (:require
   [auto-core.log                :as core-log]
   [auto-opti                    :as-alias opti]
   [auto-opti.execution.protocol :as opt-exec-protocol])
  #?(:clj (:import [java.util.concurrent
                    FutureTask
                    LinkedBlockingQueue
                    ThreadFactory
                    ThreadPoolExecutor
                    TimeUnit])))

(def max-nb-parallel
  "The most tasks this platform runs at once."
  #?(:clj Integer/MAX_VALUE
     :cljs 1))

(defrecord Task [outcome future-task])

(defn- call-back!
  "Calls `callback` with `arg`, if there is one. The exception it throws is logged: it changes neither the task nor the
  other callbacks."
  [callback arg]
  (when callback
    (try (callback arg)
         (catch #?(:clj Throwable
                   :cljs :default)
           e
           (core-log/error-exception e "A callback of a task has failed")))))

(defn- end!
  "Sets the `outcome` of the `task` and calls its `callbacks`, unless the task is already over."
  [{task-outcome :outcome
    :as task}
   {::opti/keys [on-success on-failure on-end]
    :as _callbacks}
   {:keys [state result]
    :as outcome}]
  (let [[former _] (swap-vals! task-outcome
                               #(if (= :running (get-in % [:state ::opti/status])) outcome %))]
    (when (= :running (get-in former [:state ::opti/status]))
      (if (= :finished (::opti/status state))
        (call-back! on-success result)
        (call-back! on-failure state))
      (call-back! on-end task))))

(defn- run!*
  "Runs `(task-fn task-data)` and ends the `task` with its result, or with the exception it throws. A task stopped before
  its turn is not run."
  [task task-fn task-data callbacks]
  (when (= :running (get-in @(:outcome task) [:state ::opti/status]))
    (end! task
          callbacks
          (try {:result (task-fn task-data)
                :state {::opti/status :finished}}
               (catch #?(:clj Throwable
                         :cljs :default)
                 e
                 {:state #::opti{:status :failed
                                 :reason :error
                                 :message (or (ex-message e) (str e))
                                 :exception e}})))))

(defrecord LocalAdapter
  ;; `thread-pool` is `nil` when `blocking?`, and always in JavaScript, which has one thread.
  [registry blocking? thread-pool]
  opt-exec-protocol/ExecutionPort
    (launch [_ task-name task-data callbacks]
      (let [task (->Task (atom {:callbacks callbacks
                                :state {::opti/status :running}})
                         (atom nil))
            task-fn (get registry task-name)]
        (cond
          (nil? task-fn) (end! task
                               callbacks
                               {:state #::opti{:status :failed
                                               :reason :not-found
                                               :task-name task-name}})
          blocking? (run!* task task-fn task-data callbacks)
          :else #?(:clj (let [future-task (FutureTask.
                                           ^Runnable
                                           (bound-fn [] (run!* task task-fn task-data callbacks))
                                           nil)]
                          (reset! (:future-task task) future-task)
                          (.execute ^ThreadPoolExecutor thread-pool future-task))
                   :cljs (js/setTimeout #(run!* task task-fn task-data callbacks) 0)))
        task))
    (state [_ task] (:state @(:outcome task)))
    (stop [this task]
      (end! task
            (:callbacks @(:outcome task))
            {:state #::opti{:status :failed
                            :reason :cancelled}})
      #?(:clj (when (= :cancelled (::opti/reason (opt-exec-protocol/state this task)))
                (some-> ^FutureTask @(:future-task task)
                        (.cancel true))))
      (opt-exec-protocol/state this task))
    (result [_ task] (:result @(:outcome task))))

#?(:clj
     (defn- make-thread-pool
       "A pool of `nb-parallel` threads: daemons, stopped after one second without a task, so it needs no closing."
       [nb-parallel]
       (doto (ThreadPoolExecutor. (int nb-parallel)
                                  (int nb-parallel)
                                  1
                                  TimeUnit/SECONDS
                                  (LinkedBlockingQueue.)
                                  (reify
                                   ThreadFactory
                                     (newThread [_ runnable]
                                       (doto (Thread. runnable "auto-opti-execution")
                                         (.setDaemon true)))))
         (.allowCoreThreadTimeOut true))))

(defn make
  [registry
   #?(:clj nb-parallel
      :cljs _nb-parallel)]
  (->LocalAdapter registry
                  false
                  #?(:clj (make-thread-pool nb-parallel)
                     :cljs nil)))

(defn make-blocking [registry] (->LocalAdapter registry true nil))

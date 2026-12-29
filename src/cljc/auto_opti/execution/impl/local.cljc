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
   [auto-opti                     :as-alias opti]
   [auto-opti.execution.impl.task :as opt-exec-task]
   [auto-opti.execution.protocol  :as opt-exec-protocol])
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

(defn- run!*
  "Runs `(task-fn task-data)` and ends the `task` with what it returns, or with the exception it throws. A task stopped before
  its turn is not run."
  [task task-fn task-data]
  (when (opt-exec-task/running? task)
    (opt-exec-task/start! task)
    (opt-exec-task/end! task
                        (try (opt-exec-task/returned (task-fn task-data))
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
      (let [task (->Task (opt-exec-task/running-outcome callbacks) (atom nil))
            task-fn (get registry task-name)]
        (cond
          (nil? task-fn) (opt-exec-task/end! task
                                             {:state #::opti{:status :failed
                                                             :reason :not-found
                                                             :task-name task-name}})
          blocking? (run!* task task-fn task-data)
          :else #?(:clj (let [future-task (FutureTask. ^Runnable
                                                       (bound-fn [] (run!* task task-fn task-data))
                                                       nil)]
                          (reset! (:future-task task) future-task)
                          (.execute ^ThreadPoolExecutor thread-pool future-task))
                   :cljs (js/setTimeout #(run!* task task-fn task-data) 0)))
        task))
    (state [_ task] (:state @(:outcome task)))
    (stop [this task]
      (opt-exec-task/cancel! task)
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

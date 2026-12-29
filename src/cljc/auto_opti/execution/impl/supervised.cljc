(ns auto-opti.execution.impl.supervised
  "Adapter of the execution port watching the tasks of another executor: past a delay since its function has begun, a task
  found stopped is given up and launched again, with the same data.

  A supervised task lives through several attempts, each one a task of the executor watched. Only the callbacks of the
  current attempt count."
  {:no-doc true}
  (:require
   [auto-core.log                 :as core-log]
   [auto-opti                     :as-alias opti]
   [auto-opti.execution.impl.task :as opt-exec-task]
   [auto-opti.execution.protocol  :as opt-exec-protocol]))

(defrecord Task
  ;; `launch-fn` launches an attempt, given its callbacks, and `alive-fn` tells whether an attempt is alive.
  ;; `nb-attempts` is also the number of the current attempt, `watched` its task once launched.
  [outcome launch-fn alive-fn nb-attempts watched])

(defn- alive?
  "What the liveness function says of the current attempt. When it throws, nobody knows: the task is left alone."
  [{:keys [alive-fn watched]}]
  (try (alive-fn @watched)
       (catch #?(:clj Throwable
                 :cljs :default)
         e
         (core-log/error-exception e "The liveness function of a task has failed")
         true)))

(defn- stop-watched!
  [executor {:keys [watched]}]
  (when-let [attempt @watched] (opt-exec-protocol/stop executor attempt)))

(declare watch!)

(defn- attempt!
  "Launches the attempt number `n` of the `task`, watched as soon as it begins."
  [{:keys [executor]
    :as adapter}
   {:keys [launch-fn nb-attempts watched]
    :as task}
   n]
  (let [current? #(= n @nb-attempts)
        end! (fn [outcome] (when (current?) (opt-exec-task/end! task outcome)))
        attempt (launch-fn #::opti{:on-start (fn [attempt]
                                               (when (current?)
                                                 (reset! watched attempt)
                                                 (opt-exec-task/start! task)
                                                 (watch! adapter task n)))
                                   :on-success #(end! {:result %
                                                       :state {::opti/status :finished}})
                                   :on-failure #(end! {:state %})})]
    (when (current?) (reset! watched attempt))
    ;; The task was over before this attempt: stopped by the caller, or ended by the attempt before
    (when (and (not (opt-exec-task/running? task))
               (= :running (::opti/status (opt-exec-protocol/state executor attempt))))
      (opt-exec-protocol/stop executor attempt))))

(defn- watch!
  "In `timeout-ms`, looks at the attempt number `n` of the `task`: alive, it is looked at again later."
  [{:keys [executor timeout-ms max-replays]
    :as adapter}
   {:keys [nb-attempts]
    :as task}
   n]
  (opt-exec-task/later! (fn []
                          (when (opt-exec-task/running? task)
                            (cond
                              (alive? task) (watch! adapter task n)
                              ;; Over while it was looked at
                              (not (opt-exec-task/running? task)) nil
                              (> n max-replays) (do (opt-exec-task/end!
                                                     task
                                                     {:state #::opti{:status :failed
                                                                     :reason :not-alive
                                                                     :nb-replays max-replays}})
                                                    (stop-watched! executor task))
                              :else (do
                                      ;; From here, what the attempt given up says is ignored, its cancellation first
                                      (reset! nb-attempts (inc n))
                                      (stop-watched! executor task)
                                      (attempt! adapter task (inc n))))))
                        timeout-ms))

(defrecord SupervisedAdapter [executor timeout-ms alive-fn max-replays]
  opt-exec-protocol/ExecutionPort
    (launch [this task-name task-data callbacks]
      (let [launch-fn #(opt-exec-protocol/launch executor task-name task-data %)
            task (->Task (opt-exec-task/running-outcome callbacks)
                         ;; A replay sees the dynamic variables of the caller, as the first attempt
                         #?(:clj (bound-fn* launch-fn)
                            :cljs launch-fn)
                         #(alive-fn #::opti{:task-name task-name
                                            :task-data task-data
                                            :task %})
                         (atom 1)
                         (atom nil))]
        (attempt! this task 1)
        task))
    (state [_ task] (:state @(:outcome task)))
    (stop [this task]
      (when (opt-exec-task/running? task)
        (opt-exec-task/cancel! task)
        (stop-watched! executor task))
      (opt-exec-protocol/state this task))
    (result [_ task] (:result @(:outcome task))))

(defn make
  [executor timeout-ms alive-fn max-replays]
  (->SupervisedAdapter executor timeout-ms alive-fn max-replays))

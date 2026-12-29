(ns auto-opti.execution.impl.task
  "The outcome of a task, shared by the adapters living on the side of the caller: an atom, the `:outcome` of the task,
  holding its `:state`, its `:result` when it is finished and its `:callbacks` until it is over."
  {:no-doc true}
  (:require
   [auto-core.log :as core-log]
   [auto-opti     :as-alias opti])
  #?(:clj (:import [java.util.concurrent CompletableFuture TimeUnit])))

(defn running-outcome
  "The atom of a task just launched."
  [callbacks]
  (atom {:callbacks callbacks
         :state #::opti{:status :running
                        :waiting? true}}))

(defn running? [task] (= :running (get-in @(:outcome task) [:state ::opti/status])))

(defn returned
  "The outcome of a task whose function has returned `value`: failed when it is a map with an `:auto-opti/error`, the
  domain error that the function has foreseen, finished otherwise."
  [value]
  (let [error (when (map? value) (::opti/error value))]
    (if (some? error)
      {:state #::opti{:status :failed
                      :reason :domain-error
                      :error error}}
      {:result value
       :state {::opti/status :finished}})))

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

(defn start!
  "Notes that the function of the `task` begins, and calls its callback, unless it is already noted."
  [{task-outcome :outcome
    :as task}]
  (let [[former _] (swap-vals! task-outcome update :state dissoc ::opti/waiting?)]
    (when (get-in former [:state ::opti/waiting?])
      (call-back! (get-in former [:callbacks ::opti/on-start]) task))))

(defn end!
  "Sets the `outcome` of the `task` and calls its callbacks, unless the task is already over."
  [{task-outcome :outcome
    :as task}
   {:keys [state result]
    :as outcome}]
  (let [[former _] (swap-vals! task-outcome
                               #(if (= :running (get-in % [:state ::opti/status])) outcome %))
        {::opti/keys [on-success on-failure on-end]} (:callbacks former)]
    (when (= :running (get-in former [:state ::opti/status]))
      (if (= :finished (::opti/status state))
        (call-back! on-success result)
        (call-back! on-failure state))
      (call-back! on-end task))))

(defn later!
  "Calls `f` in `ms` milliseconds."
  [f ms]
  #?(:clj (.execute (CompletableFuture/delayedExecutor ms TimeUnit/MILLISECONDS) f)
     :cljs (js/setTimeout f ms)))

(defn cancel!
  "Ends the `task` as stopped by the caller."
  [task]
  (end! task
        {:state #::opti{:status :failed
                        :reason :cancelled}}))

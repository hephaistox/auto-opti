(ns auto-opti.execution.impl.remote
  "Adapter of the execution port sending the tasks to the handlers of `auto-opti.execution.ring`, on another machine.

  The state of a task is kept here, so it is read without waiting. The server is asked for the result every `poll-ms`
  until the task is over. The bodies are sent and read in EDN."
  {:no-doc true}
  (:require
   [auto-opti                     :as-alias opti]
   [auto-opti.execution.impl.task :as opt-exec-task]
   [auto-opti.execution.protocol  :as opt-exec-protocol]
   [clojure.edn                   :as edn])
  #?(:clj (:import [java.util.concurrent CompletableFuture TimeUnit])))

(def ^:private max-misses
  "How many answers in a row may be missing or wrong before the task is given up: a network fails at times."
  5)

(defrecord Task [outcome remote-id])

(defn- later!
  "Calls `f` in `ms` milliseconds."
  [f ms]
  #?(:clj (.execute (CompletableFuture/delayedExecutor ms TimeUnit/MILLISECONDS) f)
     :cljs (js/setTimeout f ms)))

(defn- to-edn
  [value]
  (binding [*print-length* nil *print-level* nil *print-namespace-maps* false] (pr-str value)))

(defn- body-of
  "The map in the body of the `answer`, `nil` when it is an error or something else than a map in EDN."
  [{:keys [status body]
    :as _answer}]
  (when (and status (<= 200 status 299))
    (let [value (try (edn/read-string body)
                     (catch #?(:clj Exception
                               :cljs :default)
                       _
                       nil))]
      (when (map? value) value))))

(defn- fail!
  "Ends the `task` as the server has not answered as expected."
  [task
   {:keys [status error]
    :as _answer}]
  (opt-exec-task/end! task
                      {:state #::opti{:status :failed
                                      :reason :remote-error
                                      :message
                                      (or error (str "Unexpected answer, HTTP status " status))}}))

(defn- send-request!
  "Sends `request`, one of the routes, with the `body` if there is one."
  [send-fn request body on-answer]
  (send-fn (cond-> (update request :headers #(merge {"Accept" "application/edn"} %))
             body (-> (assoc :body (to-edn body))
                      (assoc-in [:headers "Content-Type"] "application/edn")))
           on-answer))

(defn- poll!
  "Asks for the result of the `task` in `poll-ms`, again and again until it is over."
  [{:keys [routes send-fn poll-ms]
    :as adapter}
   {:keys [remote-id]
    :as task}
   nb-misses]
  (later! (fn []
            (when (opt-exec-task/running? task)
              (send-request! send-fn
                             ((:result routes) @remote-id)
                             nil
                             (fn [{:keys [status]
                                   :as answer}]
                               (let [{::opti/keys [result]
                                      :as body}
                                     (body-of answer)]
                                 (case (::opti/status body)
                                   :running (poll! adapter task 0)
                                   :finished (opt-exec-task/end! task
                                                                 (opt-exec-task/returned result))
                                   :failed (opt-exec-task/end! task {:state body})
                                   ;; The server does not know the task any more, asking again is useless.
                                   (if (or (= 404 status) (>= (inc nb-misses) max-misses))
                                     (fail! task answer)
                                     (poll! adapter task (inc nb-misses)))))))))
          poll-ms))

(defn- stop-remote!
  "Asks the server to stop the `task`, if it is known there. Its answer does not matter: the task is already over here."
  [{:keys [routes send-fn]} {:keys [remote-id]}]
  (when-let [id @remote-id] (send-request! send-fn ((:stop routes) id) nil (constantly nil))))

(defrecord RemoteAdapter [routes send-fn poll-ms]
  opt-exec-protocol/ExecutionPort
    (launch [this task-name task-data callbacks]
      (let [task (->Task (opt-exec-task/running-outcome callbacks) (atom nil))]
        (send-request! send-fn
                       (:launch routes)
                       #::opti{:task-name task-name
                               :task-data task-data}
                       (fn [answer]
                         (if-let [id (::opti/task-id (body-of answer))]
                           (do (reset! (:remote-id task) id)
                               (if (opt-exec-task/running? task)
                                 (poll! this task 0)
                                 ;; Stopped before the server has given its id
                                 (stop-remote! this task)))
                           (fail! task answer))))
        task))
    (state [_ task] (:state @(:outcome task)))
    (stop [this task]
      (when (opt-exec-task/running? task) (opt-exec-task/cancel! task) (stop-remote! this task))
      (opt-exec-protocol/state this task))
    (result [_ task] (:result @(:outcome task))))

(defn make [routes send-fn poll-ms] (->RemoteAdapter routes send-fn poll-ms))

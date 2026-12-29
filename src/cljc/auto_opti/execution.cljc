(ns auto-opti.execution
  "Execution of tasks, by an executor: the caller launches a task by its name, with its data, without knowing where
  nor how it is executed. Build your own executor by implementing the port, `auto-opti.execution.protocol`.

  * [[launch]], [[state]], [[stop]] and [[result]] are the four verbs of the port, the same whatever the executor. None
    of them waits for the end of a task, as a browser can not, but with [[blocking]]: pass callbacks to [[launch]] to be
    told of it.
  * [[local]] is the executor running the tasks in this process, [[launch]] returning before their end; [[blocking]] runs
    each one during its launch.
  * [[remote]] is the executor sending the tasks to another machine, where `auto-opti.execution.ring`, on the JVM, exposes
    a [[local]] one.
  * [[supervised]] is the executor watching the tasks of another one: those found stopped are launched again.

  A task gives the same result whatever the executor if it only depends on its data: it draws its random numbers from a
  generator of its own, built from a seed found in its data (see `auto-opti.seed/at-address`)."
  (:require
   [auto-core.log                       :as core-log]
   [auto-core.schema                    :as core-schema]
   [auto-opti                           :as-alias opti]
   [auto-opti.execution.impl.http       :as opt-exec-http]
   [auto-opti.execution.impl.local      :as opt-exec-local]
   [auto-opti.execution.impl.remote     :as opt-exec-remote]
   [auto-opti.execution.impl.supervised :as opt-exec-supervised]
   [auto-opti.execution.protocol        :as opt-exec-protocol]))

(defn validate-nb-parallel
  "Returns `nil` when `nb-parallel` can be the one of a [[local]] executor, the errors otherwise: it is an integer, from
  `1`, and only `1` in JavaScript, which has one thread."
  [nb-parallel]
  (when-let [errors (core-schema/validate-data-humanize [:int {:min 1
                                                               :max opt-exec-local/max-nb-parallel}]
                                                        nb-parallel)]
    {:nb-parallel errors}))

(def registry-schema
  "Malli schema of a registry of tasks: the name of a task to its function, of one argument, the data of the task.

  A function returns its result, or `{:auto-opti/error error-map}` for a domain error it has foreseen, e.g. a value out of
  its range: the task is then failed, and the caller receives this map, whatever the executor."
  [:map-of :keyword fn?])

(defn validate-registry
  "Returns `nil` when `registry` can be the one of a [[local]] executor, the errors otherwise, see [[registry-schema]]."
  [registry]
  (when-let [errors (core-schema/validate-data-humanize registry-schema registry)]
    {:registry errors}))

(defn local
  "The executor running the tasks in this process, at most `nb-parallel` at once, `1` by default.

  `registry` maps the name of each task to its function, e.g. `{:square #(* % %)}`: only them can be launched.

  [[launch]] never waits for the task, see [[blocking]] for that. With `1`, the tasks run one after the other, in the
  order of their launch. With more, on the JVM only, they run on as many threads, the next one starting as soon as one is over. In JavaScript, a
  task starts once the code launching it has given the hand back.

  The caller chooses `nb-parallel` for its machine, e.g. `(.availableProcessors (Runtime/getRuntime))`.

  The threads are daemons: they do not prevent the program from ending, even if tasks are running.

  Returns nil and logs a warning when a parameter is refused, see [[validate-registry]] and [[validate-nb-parallel]]."
  ([registry] (local registry 1))
  ([registry nb-parallel]
   (if-let [error (merge (validate-registry registry) (validate-nb-parallel nb-parallel))]
     (do
       (core-log/warn-data
        error
        "executor not built, see `validate-registry` and `validate-nb-parallel` of `auto-opti.execution`")
       nil)
     (opt-exec-local/make registry nb-parallel))))

(defn blocking
  "The executor running each task in the thread of the caller, during [[launch]], which returns it over: its [[result]]
  can be read at once, in JavaScript too.

  For a loop using each result before the next launch. In a browser, the page is frozen while a task runs: prefer
  [[local]] for long ones, and to answer HTTP requests.

  `registry` is the one of [[local]]. Returns nil and logs a warning when it is refused, see [[validate-registry]]."
  [registry]
  (if-let [error (validate-registry registry)]
    (do (core-log/warn-data error "executor not built, see `auto-opti.execution/validate-registry`")
        nil)
    (opt-exec-local/make-blocking registry)))

(def remote-schema
  "Malli schema of the parameters of a [[remote]] executor."
  (let [request [:map
                 [:method :keyword]
                 [:url :string]
                 [:headers {:optional true}
                  [:map-of :string :string]]]]
    [:map {:closed true}
     [::opti/routes
      [:map {:closed true}
       [:launch request]
       [:result fn?]
       [:stop fn?]]]
     [::opti/poll-ms {:optional true}
      [:int {:min 1}]]
     [::opti/send-fn {:optional true}
      fn?]]))

(defn validate-remote
  "Returns `nil` when `params` can be the ones of a [[remote]] executor, the errors otherwise, see [[remote-schema]]."
  [params]
  (core-schema/validate-data-humanize remote-schema params))

(defn remote
  "The executor sending the tasks to another machine, where the handlers of `auto-opti.execution.ring` launch them.

  * `:auto-opti/routes` are the requests reaching these handlers, as the application has routed them. `:launch` is a
    request `{:method :post :url \"https://...\"}`, `:result` and `:stop` are functions from the id of a task to such a
    request. A request may have `:headers`, e.g. to authenticate.
  * `:auto-opti/poll-ms`, optional, is the time between two questions to the server on a running task, one second by
    default.
  * `:auto-opti/send-fn`, optional, sends the requests in place of the HTTP client of the platform: a function of the
    request, whose `:body` is a string or `nil`, and of a function to call once with the answer, `{:status :body}` with
    the body as a string, or `{:error message}`.

  The bodies are in EDN, to be turned to maps on the server by a middleware as Muuntaja: the data of the tasks and their
  results must be EDN values.

  A task fails with the reason `:remote-error` when the server refuses it, does not know it any more, or does not answer
  several times in a row: it may have been executed nevertheless.

  Returns nil and logs a warning when a parameter is refused, see [[validate-remote]]."
  [{::opti/keys [routes poll-ms send-fn]
    :or {poll-ms 1000
         send-fn opt-exec-http/send!}
    :as params}]
  (if-let [error (validate-remote params)]
    (do (core-log/warn-data error "executor not built, see `auto-opti.execution/validate-remote`")
        nil)
    (opt-exec-remote/make routes send-fn poll-ms)))

(def supervised-schema
  "Malli schema of the parameters of a [[supervised]] executor."
  [:map {:closed true}
   [::opti/timeout-ms [:int {:min 1}]]
   [::opti/alive-fn fn?]
   [::opti/max-replays {:optional true}
    [:int {:min 0}]]])

(defn validate-supervised
  "Returns `nil` when `params` can be the ones of a [[supervised]] executor, the errors otherwise, see
  [[supervised-schema]]."
  [params]
  (core-schema/validate-data-humanize supervised-schema params))

(defn supervised
  "The executor launching its tasks on `executor`, and replaying those found stopped. Without it, a task is waited for as
  long as it takes, and never replayed.

  * `:auto-opti/timeout-ms` is the delay after which a task still running is looked at, then again at each such delay. It
    counts from the moment the function of the task begins: a task waiting for its turn is not looked at. With [[remote]],
    that moment is known when the server is asked, so up to `:auto-opti/poll-ms` later.
  * `:auto-opti/alive-fn` tells whether a task is still working, as only the application knows it, e.g. by a heartbeat
    that its function notes somewhere. It receives `{:auto-opti/task-name :auto-opti/task-data :auto-opti/task}`, the last
    one being the task of `executor`, and answers at once. When it throws, the task is left alone.
  * `:auto-opti/max-replays`, optional, `3` by default: a task found stopped once more after so many replays is failed.

  A task found stopped is given up, see [[stop]], and launched again with the same data: it gives the same result if it
  only depends on them. A task that has failed is over, it is not replayed. The callbacks are called once, whatever the
  number of replays.

  With [[local]], a function that ignores its interruption keeps its thread: its replay waits for
  another one. In JavaScript,
  a function that never returns prevents everything else from running, supervision included.

  Returns nil and logs a warning when a parameter is refused, see [[validate-supervised]], or without `executor`."
  [executor
   {::opti/keys [timeout-ms alive-fn max-replays]
    :or {max-replays 3}
    :as params}]
  (if-let [error (or (validate-supervised params) (when-not executor {:executor ["missing"]}))]
    (do (core-log/warn-data error
                            "executor not built, see `auto-opti.execution/validate-supervised`")
        nil)
    (opt-exec-supervised/make executor timeout-ms alive-fn max-replays)))

(defn launch
  "Launches the task named `task-name` with `task-data` on `executor` and returns the task, to pass to the other verbs.
  It does not wait for the end of the task, unless the executor is [[blocking]].

  A task is given by its name, never by a function, so the same call suits an executor on another machine. A name the
  executor does not know gives a failed task.

  `callbacks`, optional, is a map of functions, all optional, each called once at most, in this order:

  * `:auto-opti/on-start`, with the task, when its function begins: not while it waits for its turn, nor when it is stopped
    before it,
  * `:auto-opti/on-success`, with the [[result]], when the task is finished,
  * `:auto-opti/on-failure`, with the [[state]], which tells the reason, when the task has failed or was stopped,
  * `:auto-opti/on-end`, with the task, in every case.

  They may be called before [[launch]] returns, and in another thread than the one of the caller."
  ([executor task-name task-data] (launch executor task-name task-data nil))
  ([executor task-name task-data callbacks]
   (opt-exec-protocol/launch executor task-name task-data callbacks)))

(defn state
  "The state of the `task`, without waiting: a map whose `:auto-opti/status` is

  * `:running` until the task is over, with `:auto-opti/waiting? true` as long as it waits for its turn,
  * `:finished`, the task has a [[result]],
  * `:failed`, with an `:auto-opti/reason`:
    * `:domain-error`, its function has returned an `:auto-opti/error`, found here unchanged, see [[registry-schema]],
    * `:error`, its function has thrown: a technical error, with the `:auto-opti/message` of the exception and the
      `:auto-opti/exception` itself; from another machine, a general message only,
    * `:cancelled`, after [[stop]],
    * `:not-found`, the executor does not know its name,
    * `:remote-error`, the server of a [[remote]] executor does not answer as expected, with an `:auto-opti/message`,
    * `:not-alive`, a [[supervised]] executor has found it stopped after its last replay."
  [executor task]
  (opt-exec-protocol/state executor task))

(defn stop
  "Gives up the `task` and returns its state. A task still running is failed at once, its reason is `:cancelled`; a task
  already over does not change.

  A task waiting for its turn is never run. The thread of a running one is interrupted: a function that ignores it keeps
  its thread until it returns, its result is lost."
  [executor task]
  (opt-exec-protocol/stop executor task))

(defn result
  "The result of the `task` when it is finished, `nil` otherwise, without waiting. As a result may be `nil`, only [[state]]
  tells whether the task is finished."
  [executor task]
  (opt-exec-protocol/result executor task))

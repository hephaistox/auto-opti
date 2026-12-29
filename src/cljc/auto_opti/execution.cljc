(ns auto-opti.execution
  "Execution of tasks, by an executor: the caller launches a task by its name, with its data, without knowing where nor how it is
  executed. Build your own executor by implementing the port, `auto-opti.execution.protocol`.

  * [[launch]], [[state]], [[stop]] and [[result]] are the four verbs of the port, the same whatever the executor. None
    of them waits for the end of a task, as a browser can not, but with [[blocking]]: pass callbacks to [[launch]] to be
    told of it.
  * [[local]] is the executor running the tasks in this process, [[launch]] returning before their end; [[blocking]] runs
    each one during its launch.
  * `auto-opti.execution.ring`, on the JVM, exposes an executor to the callers of another machine.

  A task gives the same result whatever the executor if it only depends on its data: it draws its random numbers from a
  generator of its own, built from a seed found in its data (see `auto-opti.seed/at-address`)."
  (:require
   [auto-core.log                  :as core-log]
   [auto-core.schema               :as core-schema]
   [auto-opti.execution.impl.local :as opt-exec-local]
   [auto-opti.execution.protocol   :as opt-exec-protocol]))

(defn validate-nb-parallel
  "Returns `nil` when `nb-parallel` can be the one of a [[local]] executor, the errors otherwise: it is an integer, from
  `1`, and only `1` in JavaScript, which has one thread."
  [nb-parallel]
  (when-let [errors (core-schema/validate-data-humanize [:int {:min 1
                                                               :max opt-exec-local/max-nb-parallel}]
                                                        nb-parallel)]
    {:nb-parallel errors}))

(def registry-schema
  "Malli schema of a registry of tasks: the name of a task to its function, of one argument, the data of the task."
  [:map-of :keyword fn?])

(defn validate-registry
  "Returns `nil` when `registry` can be the one of a [[local]] executor, the errors otherwise, see [[registry-schema]]."
  [registry]
  (when-let [errors (core-schema/validate-data-humanize registry-schema registry)]
    {:registry errors}))

(defn local
  "The executor running the tasks in this process, at most `nb-parallel` at once, `1` by default.

  `registry` maps the name of each task to its function, e.g. `{:square #(* % %)}`: only them can be launched.

  [[launch]] never waits for the task, see [[blocking]] for that. With `1`, the tasks run one after the other, in the order of their launch. With
  more, on the JVM only, they run on as many threads, the next one starting as soon as one is over. In JavaScript, a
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

(defn launch
  "Launches the task named `task-name` with `task-data` on `executor` and returns the task, to pass to the other verbs.
  It does not wait for the end of the task, unless the executor is [[blocking]].

  A task is given by its name, never by a function, so the same call suits an executor on another machine. A name the
  executor does not know gives a failed task.

  `callbacks`, optional, is a map of functions, all optional, called once when the task is over, in this order:

  * `:auto-opti/on-success`, with the [[result]], when the task is finished,
  * `:auto-opti/on-failure`, with the [[state]], which tells the reason, when the task has failed or was stopped,
  * `:auto-opti/on-end`, with the task, in every case.

  They may be called before [[launch]] returns, and in another thread than the one of the caller."
  ([executor task-name task-data] (launch executor task-name task-data nil))
  ([executor task-name task-data callbacks]
   (opt-exec-protocol/launch executor task-name task-data callbacks)))

(defn state
  "The state of the `task`, without waiting: a map whose `:auto-opti/status` is

  * `:running` until the task is over, even if it still waits for its turn,
  * `:finished`, the task has a [[result]],
  * `:failed`, with an `:auto-opti/reason`: `:cancelled` after [[stop]], `:not-found` when the executor does not know its
    name, or `:error` when it has thrown, with the `:auto-opti/message` of the exception and, in this process, the
    `:auto-opti/exception` itself."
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

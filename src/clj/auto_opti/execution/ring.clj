(ns auto-opti.execution.ring
  "Ring handlers exposing the four verbs of an executor over HTTP, for a caller on another machine.

  A handler is a function from a request map to a response map: the application routes them as it wants on its own web
  server, there is none here. It also protects these routes, limits the size of the requests, and so on: whoever reaches
  them can launch every task of the registry of the executor, and only them, as a task is launched by its name.

  The bodies are maps, in the requests, in `:body-params` or `:body`, as in the responses. A middleware of the application,
  as Muuntaja, turns them from and to the format asked by the caller, EDN or JSON for instance. A format without
  keywords nor uuids gives them as strings in the data of the tasks: turning them back is up to the application."
  (:require
   [auto-core.log       :as core-log]
   [auto-core.schema    :as core-schema]
   [auto-opti           :as-alias opti]
   [auto-opti.execution :as opt-exec]))

(def default-retention-ms "How long a task is kept once it is over, one hour." (* 60 60 1000))

(defn- response
  [status body]
  {:status status
   :headers {}
   :body body})

(defn- body-of
  "The decoded body of the `request`, where the usual middlewares put it, `nil` when it is not a map."
  [{:keys [body-params body]
    :as _request}]
  (some #(when (map? %) %) [body-params body]))

(defn- as-task-name
  "The keyword naming a task, given as such or, by a format without keywords as JSON, as a string; `nil` otherwise."
  [task-name]
  (when (or (keyword? task-name) (and (string? task-name) (seq task-name))) (keyword task-name)))

(defn- task-id
  "The `:task-id` of the `request`, where the usual routers put the parameters of a path."
  [{:keys [path-params route-params params]
    :as _request}]
  (some :task-id [path-params route-params params]))

(defn- public-state
  "The `state` of a task without what its exception tells of the inside of the server, which is only logged."
  [{::opti/keys [reason]
    :as state}]
  (cond-> (dissoc state ::opti/exception)
    (= :error reason) (assoc ::opti/message "The task has failed on the server")))

(defn- log-failure
  "Logs the exception of the task `id`, if it has thrown, as the caller is not told of it."
  [id {::opti/keys [exception]}]
  (when exception (core-log/error-exception exception (str "The task " id " has failed"))))

(defn- forget-old
  "The `tasks` without those over since more than `retention-ms`."
  [tasks now retention-ms]
  (into {}
        (remove (fn [[_ {:keys [ended-at]}]] (and ended-at (< (+ ended-at retention-ms) now))))
        tasks))

(defn validate-retention-ms
  "Returns `nil` when `retention-ms` can be the one of the [[handlers]], the errors otherwise: it is a number, from `0`."
  [retention-ms]
  (when-let [errors (core-schema/validate-data-humanize [:and number? [:>= 0]] retention-ms)]
    {:retention-ms errors}))

(defn handlers
  "The Ring handlers of the four verbs on `executor`, a map to be routed by the application:

  * `:launch`, whose request body is `{:auto-opti/task-name :a-name :auto-opti/task-data data}`, answers `202` and
    `{:auto-opti/task-id id}`, or `400` when the body has no task name,
  * `:state` answers the state of a task, see `auto-opti.execution/state`; the exception of a task and its
    message are not sent, as they may tell of the inside of the server: they are logged there with the id of the task. A
    domain error, the `:auto-opti/error` returned by the function of the task, is sent as it is,
  * `:stop` gives up a task and answers its state,
  * `:result` answers the state of a task, with its `:auto-opti/result` when it is finished.

  The three last ones find the task with the parameter `:task-id` of the path, or of the request, and answer `404` when
  it is unknown.

  A task is forgotten `retention-ms` after its end, [[default-retention-ms]] by default, at the next launch.

  The `executor` is an `auto-opti.execution/local`: with a `blocking` one, the answer to a launch would wait for the end
  of the task.

  Returns nil and logs a warning when `retention-ms` is refused, see [[validate-retention-ms]]."
  ([executor] (handlers executor default-retention-ms))
  ([executor retention-ms]
   (if-let [error (validate-retention-ms retention-ms)]
     (do (core-log/warn-data
          error
          "handlers not built, see `auto-opti.execution.ring/validate-retention-ms`")
         nil)
     (let [tasks (atom {})
           on-task (fn [f]
                     (fn [request]
                       (if-let [task (get-in @tasks [(task-id request) :task])]
                         (response 200 (f task))
                         (response 404 {:error :task-not-found}))))]
       {:launch (fn [request]
                  (let [{::opti/keys [task-name task-data]} (body-of request)]
                    (if-let [task-name (as-task-name task-name)]
                      (let [id (str (random-uuid))
                            now #(System/currentTimeMillis)]
                        (swap! tasks forget-old (now) retention-ms)
                        (->> {::opti/on-failure (partial log-failure id)
                              ::opti/on-end (fn [_] (swap! tasks assoc-in [id :ended-at] (now)))}
                             (opt-exec/launch executor task-name task-data)
                             (swap! tasks assoc-in [id :task]))
                        (response 202 {::opti/task-id id}))
                      (response 400
                                {:error :no-task-name
                                 :expected
                                 "{:auto-opti/task-name :a-name :auto-opti/task-data data}"}))))
        :state (on-task #(public-state (opt-exec/state executor %)))
        :stop (on-task #(public-state (opt-exec/stop executor %)))
        :result (on-task #(let [state (opt-exec/state executor %)]
                            (cond-> (public-state state)
                              (= :finished (::opti/status state))
                              (assoc ::opti/result (opt-exec/result executor %)))))}))))

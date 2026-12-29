# Execution

Launch tasks without knowing where nor how they are executed. A task is the name of a function and its data; an *executor* finds the function in its registry and runs it, with four verbs: `launch`, `state`, `stop` and `result`. These verbs are the same for every executor, so the one used can change without changing the code that launches the tasks.

## One task at a time

```clojure
(require '[auto-opti.execution :as opti-exec])

(let [executor (opti-exec/local {:add-one inc})
      ended (promise)
      task (opti-exec/launch executor :add-one 41 {:auto-opti/on-end #(deliver ended %)})]
  @ended
  [(opti-exec/state executor task) (opti-exec/result executor task)])
;; => [{:auto-opti/status :finished} 42]
```

`local` creates an executor that runs the tasks in this process. Its first parameter is its registry, the only functions that can be launched. As a task is launched by its name, the same call suits an executor on another machine, where a function could not be sent. By default they run one at a time, in the order of their launch.

With `local`, `launch` never waits for the task: here, the function `on-end`, called when the task is over, delivers a promise, on which the example waits. See the callbacks below.

## Several tasks at once

On the JVM, `local` takes as second parameter the number of tasks to run at once, chosen by the caller for its machine. The next task starts as soon as one is over:

```clojure
(require '[auto-opti.execution :as opti-exec])

(let [executor (opti-exec/local {:square #(* % %)} (.availableProcessors (Runtime/getRuntime)))
      launch (fn [n] (let [ended (promise)]
                       (opti-exec/launch executor :square n {:auto-opti/on-end #(deliver ended %)})
                       ended))]
  (->> (mapv launch (range 5))
       (mapv #(opti-exec/result executor (deref %)))))
;; => [0 1 4 9 16]
```

With `local`, no verb waits for the end of a task, as a browser can not. JavaScript has one thread: there, only `1` is accepted.

The results do not depend on the number of tasks at once, provided that a task only depends on its data. For random numbers, give each task its own seed, see `auto-opti.seed/at-address`.

## Wait for each task

With `blocking` instead of `local`, a task runs in the thread of the caller, and is over when `launch` returns. The other verbs are the same. It suits a loop that needs each result before the next launch, in JavaScript too:

```clojure
(require '[auto-opti.execution :as opti-exec])

(let [executor (opti-exec/blocking {:double #(* 2 %)})
      double-it #(opti-exec/result executor (opti-exec/launch executor :double %))]
  (->> (iterate double-it 1)
       (drop-while #(< % 100))
       first))
;; => 128
```

In a browser, the page is frozen while a task runs.

## Callbacks

The last parameter of `launch` is a map of functions, all optional, each called once at most:

- `:auto-opti/on-start`, with the task, when its function begins, so not while it waits for its turn,
- `:auto-opti/on-success`, with the result, when the task is finished,
- `:auto-opti/on-failure`, with the state of the task, when it has failed or was stopped,
- `:auto-opti/on-end`, with the task, in every case, after the one above.

```clojure
(require '[auto-opti.execution :as opti-exec])

(let [seen (atom [])
      callbacks {:auto-opti/on-success #(swap! seen conj [:success %])
                 :auto-opti/on-failure #(swap! seen conj [:failure (:auto-opti/reason %)])}
      executor (opti-exec/local {:divide-ten #(/ 10 %)})
      launch (fn [n] (let [ended (promise)]
                       (opti-exec/launch executor
                                         :divide-ten
                                         n
                                         (assoc callbacks :auto-opti/on-end #(deliver ended %)))
                       ended))]
  (run! deref (mapv launch [2 0]))
  @seen)
;; => [[:success 5] [:failure :error]]
```

## State

The state of a task is a map:

- `{:auto-opti/status :running}` until the task is over, with `:auto-opti/waiting? true` as long as it waits for its turn,
- `{:auto-opti/status :finished}`, its result can be read,
- `{:auto-opti/status :failed}` with an `:auto-opti/reason`: `:cancelled` when it was stopped, `:not-found` when its name is not in the registry, `:domain-error` with the `:auto-opti/error` its function has returned, `:error` with the `:auto-opti/message` and the `:auto-opti/exception` it has thrown, or `:remote-error` with an `:auto-opti/message` when another machine does not answer as expected, or `:not-alive` when it was found stopped once too often.

## Errors

A function can fail in two ways, that the caller tells apart by the reason:

- a *domain error* is foreseen by the function, as a draw out of its range or a machine with a negative number of parts. The function returns it, as a map under `:auto-opti/error`. The caller receives this map unchanged, whatever the executor, from another machine too,
- a *technical error* is an exception. From another machine, its details are not given.

```clojure
(require '[auto-opti.execution :as opti-exec])

(let [executor (opti-exec/blocking {:draw (fn [value]
                                            (if (<= 0 value 10)
                                              value
                                              {:auto-opti/error {:value value :expected [0 10]}}))})]
  (opti-exec/state executor (opti-exec/launch executor :draw -2)))
;; => {:auto-opti/status :failed, :auto-opti/reason :domain-error, :auto-opti/error {:value -2, :expected [0 10]}}
```

## Expose an executor to another machine

`auto-opti.execution.ring` gives four Ring handlers, `:launch`, `:state`, `:stop` and `:result`, functions from a request to a response. The application routes them on its own web server, and protects these routes: whoever reaches them can launch the tasks of the registry.

```clojure
(require '[auto-opti.execution :as opti-exec]
         '[auto-opti.execution.ring :as opti-exec-ring])

;; On the server: an executor, and its handlers, that the application routes
(let [executor (opti-exec/local {:square #(* % %)})
      {launch-handler :launch
       result-handler :result} (opti-exec-ring/handlers executor)
      ;; What the web server does with a first request, to launch the task
      launch-response (launch-handler {:body-params {:auto-opti/task-name :square
                                                     :auto-opti/task-data 3}})
      task-id (:auto-opti/task-id (:body launch-response))
      ;; What it does with the next ones, to read its result
      read-result #(:body (result-handler {:path-params {:task-id task-id}}))]
  ;; The other machine asks again until the task is over
  (loop [answer (read-result)]
    (if (= :running (:auto-opti/status answer))
      (do (Thread/sleep 10) (recur (read-result)))
      answer)))
;; => {:auto-opti/status :finished, :auto-opti/result 9}
```

The bodies are maps: a middleware of the application, as [Muuntaja](https://github.com/metosin/muuntaja), turns them from and to the format asked by the caller, EDN or JSON for instance. JSON has no keyword: a task name can be given as a string, but turning the data of the task back to the types it expects is up to the application.

When a task throws, the caller is told that it has failed, with a general message: the exception and its own message, which may tell of the inside of the server, are logged there with the id of the task.

The task is found with the parameter `:task-id` of the path. A finished task is kept one hour by default.

## Launch on another machine

`remote`, in Clojure and in ClojureScript, is the executor whose tasks are executed by the handlers above. The verbs and the callbacks do not change: `launch` returns at once, and the callbacks tell the end of the task. Give it the requests reaching the handlers, as the application has routed them:

```clojure
(require '[auto-opti.execution :as opti-exec])

(def routes
  {:launch {:method :post
            :url "https://example.com/tasks"
            :headers {"Authorization" "Bearer a-token"}}
   :result (fn [task-id] {:method :get
                          :url (str "https://example.com/tasks/" task-id)})
   :stop (fn [task-id] {:method :delete
                        :url (str "https://example.com/tasks/" task-id)})})

(def executor (opti-exec/remote {:auto-opti/routes routes}))

(opti-exec/validate-remote {:auto-opti/routes routes})
;; => nil
```

The server is asked for the result every second until the task is over, or every `:auto-opti/poll-ms` milliseconds. The bodies are sent and read in EDN, so the data and the results come back with their types; the server needs a middleware reading EDN, as Muuntaja.

The requests are sent by `fetch` in JavaScript, and by the HTTP client of the JDK on the JVM. To send them another way, or to test without network, pass `:auto-opti/send-fn`, a function of the request and of a callback for the answer:

```clojure
(require '[auto-opti.execution :as opti-exec])

(let [answers {:post "{:auto-opti/task-id \"id-1\"}"
               :get "{:auto-opti/status :finished :auto-opti/result 9}"}
      executor (opti-exec/remote {:auto-opti/routes {:launch {:method :post :url "/tasks"}
                                                     :result (fn [id] {:method :get :url (str "/tasks/" id)})
                                                     :stop (fn [id] {:method :delete :url (str "/tasks/" id)})}
                                  :auto-opti/poll-ms 10
                                  :auto-opti/send-fn (fn [{:keys [method]} on-answer]
                                                       (on-answer {:status 200 :body (get answers method)}))})
      result (promise)]
  (opti-exec/launch executor :square 3 {:auto-opti/on-success #(deliver result %)})
  @result)
;; => 9
```

A task fails with the reason `:remote-error` when the server refuses it, has forgotten it, or gives no valid answer five times in a row. It is never sent twice, but it may have been executed on the server nevertheless.

## Replay the tasks that stopped

A task may stop without a word, as when its machine is lost. By default, it is waited for as long as it takes. `supervised` surrounds another executor to watch its tasks: after a delay, it asks a function of yours whether the task is still working. If not, the task is given up and launched again with the same data, so with the same result.

Only the application knows whether a task works, for instance by a heartbeat that its function notes. Here, the first attempt says nothing, then hangs:

```clojure
(require '[auto-opti.execution :as opti-exec])

(let [heartbeats (atom {})
      nb-runs (atom 0)
      now #(System/currentTimeMillis)
      square (fn [n]
               (when (= 1 (swap! nb-runs inc)) (Thread/sleep 60000))
               (swap! heartbeats assoc n (now))
               (* n n))
      executor (opti-exec/supervised (opti-exec/local {:square square})
                                     {:auto-opti/timeout-ms 100
                                      :auto-opti/alive-fn (fn [{:auto-opti/keys [task-data]}]
                                                            (< (- (now) (get @heartbeats task-data 0)) 1000))})
      result (promise)]
  (opti-exec/launch executor :square 3 {:auto-opti/on-success #(deliver result %)})
  [@result @nb-runs])
;; => [9 2]
```

The verbs and the callbacks do not change. A task still alive is looked at again after each delay. The delay counts from the start of each task: with three threads and five tasks, that of the two last ones begins when they get a thread. After three replays, or `:auto-opti/max-replays`, a task found stopped once more fails with the reason `:not-alive`. A task that has failed is over: it is not replayed.

On another machine, a task found stopped may have been executed nevertheless: supervise only tasks that can be executed twice.

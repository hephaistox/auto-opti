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

The last parameter of `launch` is a map of functions, all optional, each called once when the task is over:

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

- `{:auto-opti/status :running}` until the task is over, even if it still waits for its turn,
- `{:auto-opti/status :finished}`, its result can be read,
- `{:auto-opti/status :failed}` with an `:auto-opti/reason`: `:cancelled` when it was stopped, `:not-found` when its name is not in the registry, or `:error` with the `:auto-opti/message` and the `:auto-opti/exception` it has thrown.

## From another machine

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

The task is found with the parameter `:task-id` of the path. A finished task is kept one hour by default.

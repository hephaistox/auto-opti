(ns auto-opti.execution.protocol
  "The execution port: what is expected from a support executing tasks, local or remote.
  This namespace is used to create a new adapter.

  Every adapter tells the two kinds of failure of a function apart, in the state of its task:

  * a domain error, foreseen by the function, which returns `{:auto-opti/error error-map}`: the reason is `:domain-error`
    and the state has this `:auto-opti/error`, unchanged,
  * a technical error, an exception it throws: the reason is `:error`."
  {:no-doc true})

(defprotocol ExecutionPort
  (launch [this task-name task-data callbacks]
   "Launches the function named `task-name` with `task-data`, and returns the task. Only the name and the data are given,
   so that they can be sent to another machine.

   `callbacks` is `nil` or a map of functions, all optional, each called once at most, in this order:

   * `:auto-opti/on-start`, with the task, when its function begins: a task which waits for its turn has not begun,
   * `:auto-opti/on-success`, with the result, when the task is finished,
   * `:auto-opti/on-failure`, with the state, when the task has failed or was stopped,
   * `:auto-opti/on-end`, with the task, in every case.")
  (state [this task]
   "The state of the `task`, without waiting, with `:auto-opti/waiting? true` as long as it waits for its turn.")
  (stop [this task]
   "Gives up the `task` if it is still running, and returns its state.")
  (result [this task]
   "The result of the `task` when it is finished, `nil` otherwise, without waiting."))

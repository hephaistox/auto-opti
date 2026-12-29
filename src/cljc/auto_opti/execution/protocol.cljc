(ns auto-opti.execution.protocol
  "The execution port: what is expected from a support executing tasks, local or remote.
  This namespace is used to create a new adapter."
  {:no-doc true})

(defprotocol ExecutionPort
  (launch [this task-name task-data callbacks]
   "Launches the function named `task-name` with `task-data`, and returns the task. Only the name and the data are given,
   so that they can be sent to another machine.

   `callbacks` is `nil` or a map of functions, all optional, called once when the task is over, in this order:

   * `:auto-opti/on-success`, with the result, when the task is finished,
   * `:auto-opti/on-failure`, with the state, when the task has failed or was stopped,
   * `:auto-opti/on-end`, with the task, in every case.")
  (state [this task]
   "The state of the `task`, without waiting.")
  (stop [this task]
   "Gives up the `task` if it is still running, and returns its state.")
  (result [this task]
   "The result of the `task` when it is finished, `nil` otherwise, without waiting."))

package everyui.worker

/** Why an ask of a worker (`Worker.ask`) failed: the worker's handler failed or threw (its message), the worker failed
  * to load or start (a script missing, its .wasm refused), it was closed, or an error escaped it. */
class WorkerFailure(message: String) extends RuntimeException(message)

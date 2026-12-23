package everyui.workerpage

import everyui.worker.WorkerSide
import rapid.Task

import scala.scalajs.js
import scala.scalajs.js.typedarray.Uint8Array

/** The worker page's "mls" worker, there only where the build was given Voidcraft's real voidcraft-mls web build
  * (`VOIDCRAFT_MLS_WEB`): as Voidcraft's own `MlsWorker` does, each ask is an op as its decimal words and its bytes,
  * handed to wasm-bindgen's `call(op, input)` once the worker's script has started the .wasm. The answer is the
  * library's own framing (a status byte, then items), read by the page. */
object MlsWorker {
  def main(args: Array[String]): Unit = WorkerSide.serve { (op, bytes) =>
    op.toIntOption match {
      case Some(n) => Task(js.Dynamic.global.wasm_bindgen.call(n, bytes).asInstanceOf[Uint8Array])
      case None => Task.error[Uint8Array](new IllegalArgumentException(s"voidcraft-mls has no op '$op'"))
    }
  }
}

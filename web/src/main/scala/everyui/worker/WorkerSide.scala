package everyui.worker

import org.scalajs.dom
import rapid.Task

import scala.scalajs.js
import scala.scalajs.js.typedarray.Uint8Array
import scala.util.{Failure, Success}

/** The worker's side of `Worker`: Scala.js running inside a dedicated worker (a `WebWorker`'s `entry`, linked on its
  * own by sbt-everyui), which answers the page's asks.
  *
  * {{{
  *   object CryptoWorker {
  *     def main(args: Array[String]): Unit = WorkerSide.serve { (op, bytes) =>
  *       op match {
  *         case "encrypt" => Task(Mls.call(1, bytes))
  *         case other => Task.error(new IllegalArgumentException(s"no $other"))
  *       }
  *     }
  *   }
  * }}}
  *
  * By the time it runs, the worker's script (sbt-everyui's `WebWorker.bootstrap`) has loaded its glue scripts and
  * started its .wasm: wasm-bindgen's functions are on their global (`js.Dynamic.global.wasm_bindgen`), and what the
  * start answered is `wasm`. Nothing here touches a document; nothing of the page is there. */
object WorkerSide {
  // the worker's global scope, as an object (Scala.js takes js.Dynamic.global only as the left of a selection)
  private def global: js.Dynamic = js.Dynamic.global.self
  // the worker's script's own record (self.everyuiWorker): its name, its .wasm, the messages held until serve
  private def boot: js.UndefOr[js.Dynamic] = global.everyuiWorker.asInstanceOf[js.UndefOr[js.Dynamic]]
  private var serving = false

  /** Whether this runs in a worker (no document, `importScripts` there). */
  def inWorker: Boolean =
    js.typeOf(js.Dynamic.global.document) == "undefined" && js.typeOf(js.Dynamic.global.importScripts) == "function"

  /** The worker's name, as its bundle names it. */
  def name: Option[String] = boot.toOption.map(_.name).filter(n => js.typeOf(n) == "string").map(_.toString)

  /** Where its .wasm is (with its `?v=`), if it has one. */
  def wasmUrl: Option[String] = boot.toOption.map(_.wasmUrl).filter(u => js.typeOf(u) == "string").map(_.toString)

  /** What starting its .wasm answered: the module's exports (`WasmInit.Instantiate`), or whatever wasm-bindgen's start
    * did (`WasmInit.Bindgen`); undefined where it has none. */
  def wasm: js.Dynamic = boot.toOption.map(_.wasm).getOrElse(js.undefined.asInstanceOf[js.Dynamic])

  /** Answers every ask of the page with `handler`'s Task for its operation and bytes: its bytes moved back, or its
    * failure (a throw too) as the ask's. The asks that came while the worker was starting are answered first, in the
    * order they came. Once only. */
  def serve(handler: (String, Uint8Array) => Task[Uint8Array]): Unit = {
    if (serving) throw new IllegalStateException("this worker serves already")
    serving = true
    val listener: js.Function1[dom.MessageEvent, Unit] = e => answer(handler, e.data.asInstanceOf[js.Any])
    val held: List[js.Any] = boot.toOption.toList.flatMap { b =>
      if (!js.isUndefined(b.hold)) global.removeEventListener("message", b.hold)
      val queued = b.held.asInstanceOf[js.UndefOr[js.Array[dom.MessageEvent]]].toOption.map(_.toList).getOrElse(Nil)
      b.held = js.Array()
      queued.map(_.data.asInstanceOf[js.Any])
    }
    global.addEventListener("message", listener)
    global.postMessage(js.Dynamic.literal(everyuiReady = true))
    held.foreach(answer(handler, _))
  }

  private def answer(handler: (String, Uint8Array) => Task[Uint8Array], data: js.Any): Unit = {
    val request = data.asInstanceOf[WorkerRequest]
    // a message that is no ask (an app's own, posted to the worker some other way) is not ours to answer
    if (data != null && !js.isUndefined(request.asInstanceOf[js.Dynamic].id)) {
      val id = request.id
      val task = try handler(request.op, request.bytes) catch { case e: Throwable => Task.error[Uint8Array](e) }
      task.attempt.map {
        case Success(bytes) =>
          val (sent, moved) = WorkerTransfer.sendable(bytes)
          WorkerTransfer.post(global, js.Dynamic.literal(id = id, bytes = sent), moved)
        case Failure(e) =>
          val why = Option(e.getMessage).filter(_.nonEmpty).getOrElse(e.getClass.getName)
          global.postMessage(js.Dynamic.literal(id = id, error = request.op + " failed: " + why))
          ()
      }.startUnit()
    }
  }
}

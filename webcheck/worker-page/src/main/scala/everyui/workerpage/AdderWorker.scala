package everyui.workerpage

import everyui.worker.WorkerSide
import rapid.Task

import scala.scalajs.js
import scala.scalajs.js.typedarray.Uint8Array

/** The worker page's workers' Scala.js ("adder", whose .wasm wasm-bindgen's stand-in started, and "plain", which
  * instantiated it itself): `add` adds its two bytes with the module's `add`; `echo` answers its bytes as they came;
  * `order` says what was there when it started (the glue before it, the module's exports, its .wasm's URL); `fail`
  * fails and `throw` throws. */
object AdderWorker {
  def main(args: Array[String]): Unit = {
    // what the worker had before its Scala.js ran: the glue's global, and the module started
    val glued = js.typeOf(js.Dynamic.global.adderGlueLoaded) != "undefined"
    val started = !js.isUndefined(WorkerSide.wasm) && js.typeOf(WorkerSide.wasm.add) == "function"
    WorkerSide.serve { (op, bytes) =>
      op match {
        case "add" =>
          val sum = WorkerSide.wasm.add(bytes(0).toInt, bytes(1).toInt).asInstanceOf[Int]
          val out = new Uint8Array(1)
          out(0) = sum.toShort
          Task.pure(out)
        case "echo" => Task.pure(bytes)
        case "order" =>
          val said = s"name=${WorkerSide.name.getOrElse("")} glue=$glued wasm=$started url=${WorkerSide.wasmUrl.getOrElse("")}"
          Task.pure(utf8(said))
        case "fail" => Task.error[Uint8Array](new IllegalStateException("asked to fail"))
        case _ => throw new IllegalArgumentException(s"no $op")
      }
    }
  }

  private def utf8(s: String): Uint8Array = {
    val b = s.getBytes("UTF-8")
    val out = new Uint8Array(b.length)
    b.indices.foreach(i => out(i) = (b(i) & 0xff).toShort)
    out
  }
}

package everyui.worker

import everyui.render.{StrictPage, TrustedTypes, WebAssets}
import org.scalajs.dom
import rapid.Task
import rapid.task.Completable

import scala.collection.mutable
import scala.scalajs.js
import scala.scalajs.js.typedarray.Uint8Array

/** A dedicated web worker the page started, which it asks things of by bytes: an operation's name and its input,
  * answered with the output, both moved between the threads rather than copied (`WorkerTransfer`). The worker is one
  * the bundle ships (sbt-everyui's `everyuiWebWorkers`), started by its name:
  *
  * {{{
  *   val crypto = Worker("crypto")
  *   crypto.ask("encrypt", plaintext).map(ciphertext => ...)
  *   crypto.close()
  * }}}
  *
  * whose Scala.js answers with `WorkerSide.serve`. Each ask is posted as its Task runs, with an id its reply carries
  * back, so asks may overlap and be answered in any order. Its Task fails (`WorkerFailure`) where the worker's handler
  * fails, where the worker cannot load or start (its script missing, its policy refusing its .wasm: every ask then and
  * after fails), where an error escapes it (the asks waiting fail), and on `close`. The web alone has workers: this is
  * everyui-web's, for an app's web code; a page's work in the background elsewhere is the platform's own. */
final class Worker private (val url: String) {
  private val waiting = mutable.Map.empty[Int, Completable[Uint8Array]]
  private var nextId = 0
  private var ready = false
  // why every ask fails from now on: closed, or failed to start
  private var ended: Option[String] = None

  private val worker: Option[dom.Worker] = try {
    // (handed a Trusted Type of the page's own address where the page is strict, which refuses any other)
    val w =
      if (StrictPage.on) js.Dynamic.newInstance(js.Dynamic.global.Worker)(TrustedTypes.scriptUrl(url)).asInstanceOf[dom.Worker]
      else new dom.Worker(url)
    w.onmessage = (e: dom.MessageEvent) => heard(e.data.asInstanceOf[WorkerReply])
    w.addEventListener("error", (e: dom.Event) => {
      // said here, not again as the page's own uncaught error
      e.preventDefault()
      val said: Any = e.asInstanceOf[js.Dynamic].message
      val why = said match {
        case s: String if s.nonEmpty => ": " + s
        case _ => ""
      }
      if (ready) failAll(s"an error escaped the worker at $url$why")
      else end(s"the worker at $url failed to load or start$why")
    })
    w.addEventListener("messageerror", (_: dom.Event) => failAll(s"a reply from the worker at $url could not be read"))
    Some(w)
  } catch {
    case e: Throwable =>
      ended = Some(s"the worker at $url could not be made: ${e.getMessage}")
      None
  }

  /** Asks the worker to do `op` with `bytes`, which are moved to it (left empty here, where they span their buffer):
    * the bytes it answers with. */
  def ask(op: String, bytes: Uint8Array): Task[Uint8Array] = Task.defer {
    (ended, worker) match {
      case (None, Some(w)) =>
        nextId += 1
        val id = nextId
        val reply = Task.completable[Uint8Array]
        waiting(id) = reply
        val (sent, moved) = WorkerTransfer.sendable(bytes)
        try WorkerTransfer.post(w.asInstanceOf[js.Dynamic], js.Dynamic.literal(id = id, op = op, bytes = sent), moved)
        catch {
          case e: Throwable =>
            waiting.remove(id)
            reply.failure(new WorkerFailure(s"$op could not be posted to the worker at $url: ${e.getMessage}"))
        }
        reply
      case (why, _) => Task.error[Uint8Array](new WorkerFailure(why.getOrElse(s"the worker at $url is not running")))
    }
  }

  /** Whether the worker has said it serves (`WorkerSide.serve`). */
  def serving: Boolean = ready

  /** Whether it is closed, or failed to start: every ask fails. */
  def closed: Boolean = ended.isDefined

  /** Stops the worker where it is, every ask still waiting failed. */
  def close(): Unit = if (ended.isEmpty) {
    worker.foreach(_.terminate())
    end(s"the worker at $url was closed")
  }

  private def heard(reply: WorkerReply): Unit = {
    if (reply.everyuiReady.contains(true)) ready = true
    reply.everyuiFailed.foreach { why =>
      worker.foreach(_.terminate())
      end(why)
    }
    reply.id.foreach { id =>
      waiting.remove(id).foreach { asked =>
        reply.error.toOption match {
          case Some(why) => asked.failure(new WorkerFailure(why))
          case None => asked.success(reply.bytes.getOrElse(new Uint8Array(0)))
        }
      }
    }
  }

  private def failAll(why: String): Unit = {
    val asked = waiting.values.toList
    waiting.clear()
    asked.foreach(_.failure(new WorkerFailure(why)))
  }

  private def end(why: String): Unit = if (ended.isEmpty) {
    ended = Some(why)
    failAll(why)
  }
}

object Worker {
  /** The bundle's worker of `name`, as its page names it (`<meta name="everyui-worker" data-name="<name>">`, written by
    * sbt-everyui's `WebWorkerFiles`), else at `everyui-workers/<name>/worker.js` where the bundle has its files. */
  def apply(name: String): Worker = at(url(name))

  /** A worker started from the script at `url`, which answers as `WorkerSide.serve` does. */
  def at(url: String): Worker = new Worker(url)

  /** Where the bundle's worker of `name` is. */
  def url(name: String): String = {
    val metas = dom.document.querySelectorAll("meta[name=everyui-worker]")
    val named = (0 until metas.length).map(metas(_).asInstanceOf[dom.Element]).find(_.getAttribute("data-name") == name)
    named.map(_.getAttribute("content")).filter(c => c != null && c.nonEmpty)
      .getOrElse(WebAssets.url(s"everyui-workers/$name/worker.js"))
  }

  /** Whether the browser has workers at all. */
  def supported: Boolean = js.typeOf(js.Dynamic.global.Worker) != "undefined"
}

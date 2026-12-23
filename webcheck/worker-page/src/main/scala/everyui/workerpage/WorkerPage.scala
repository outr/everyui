package everyui.workerpage

import everyui.component.WebView
import everyui.render.WebFrame
import everyui.worker.Worker
import org.scalajs.dom
import rapid.Task

import scala.scalajs.js
import scala.scalajs.js.typedarray.Uint8Array
import scala.util.{Failure, Success, Try}

/** The page webcheck's WorkerCheck drives: each of its two workers (sbt-everyui's `everyuiWebWorkers`: "adder", its
  * .wasm started through a stand-in for wasm-bindgen's glue, and "plain", which instantiates it itself) asked a round
  * trip through `Worker.ask`, under the bundle's own Content-Security-Policy, and a WebView's own HTML shown through the
  * frame host (`WebView.frameHost`) running its nonce'd script under the same, and one framed view given three sources in
  * a row, each shown. It says each check on the console as `[worker-page] ok …` or `[worker-page] FAILED …`, any
  * policy the page breaks as `[worker-page] csp …`, and `[worker-page] done` last. */
object WorkerPage {
  private def say(line: String): Unit = dom.console.log("[worker-page] " + line)

  private def check(what: String, ok: Boolean): Unit = say((if (ok) "ok " else "FAILED ") + what)

  private def bytes(values: Int*): Uint8Array = {
    val out = new Uint8Array(values.length)
    values.indices.foreach(i => out(i) = values(i).toShort)
    out
  }

  private def text(b: Uint8Array): String =
    new String((0 until b.length).map(i => b(i).toByte).toArray, "UTF-8")

  private def failedWith(t: Try[Uint8Array], words: String): Boolean = t match {
    case Failure(e) => Option(e.getMessage).exists(_.contains(words))
    case Success(_) => false
  }

  // the checks of one worker, in order
  private def round(name: String): Task[Unit] = {
    val worker = Worker(name)
    val big = new Uint8Array(1 << 20)
    (0 until big.length by 4096).foreach(i => big(i) = (i / 4096 % 251).toShort)
    for {
      sum <- worker.ask("add", bytes(2, 40)).attempt
      _ = check(s"$name: add 2 and 40 in the module (${sum.map(b => b(0).toString).getOrElse(sum.toString)})",
        sum.toOption.exists(b => b.length == 1 && b(0) == 42))
      order <- worker.ask("order", new Uint8Array(0)).attempt
      _ = check(s"$name: its glue, then its module, then its Scala.js (${order.map(text).getOrElse(order.toString)})",
        order.toOption.map(text).exists(t => t.contains(s"name=$name ") && t.contains("wasm=true") &&
          t.contains("adder.wasm?v=") && (name != "adder" || t.contains("glue=true"))))
      echoed <- worker.ask("echo", big).attempt
      _ = check(s"$name: a megabyte moved there and back, not copied (${big.length} left here)",
        big.length == 0 && echoed.toOption.exists(b => b.length == (1 << 20) && b(4096 * 7) == 7))
      failed <- worker.ask("fail", bytes()).attempt
      _ = check(s"$name: a failed task fails the ask", failedWith(failed, "asked to fail"))
      thrown <- worker.ask("nothing", bytes()).attempt
      _ = check(s"$name: a throw fails the ask, and the worker still serves", failedWith(thrown, "no nothing"))
      again <- worker.ask("add", bytes(1, 1)).attempt
      _ = check(s"$name: asked again after", again.toOption.exists(_(0) == 2))
      both <- Task.defer {
        // both posted before either is answered
        val first = Task.completable[Try[Uint8Array]]
        val second = Task.completable[Try[Uint8Array]]
        worker.ask("add", bytes(3, 4)).attempt.map(first.success(_)).startUnit()
        worker.ask("add", bytes(5, 6)).attempt.map(second.success(_)).startUnit()
        first.flatMap(a => second.map(b => (a, b)))
      }
      _ = check(s"$name: two asks at once, each its own answer",
        both._1.toOption.exists(_(0) == 7) && both._2.toOption.exists(_(0) == 11))
      _ = worker.close()
      closed <- worker.ask("add", bytes(1, 2)).attempt
      _ = check(s"$name: an ask after close fails", failedWith(closed, "closed") && worker.closed)
    } yield ()
  }

  // A WebView's own HTML, as Voidcraft's are: a blob in a frame sandboxed with scripts alone, with a policy of its own
  // whose script runs by its nonce and posts to the page. Under this page's script-src 'self' a blob frame inherits
  // that policy and its script is refused; through the frame host (everyui-frame/frame.html, served with
  // BundlePolicy.frame's policy) it runs. True where the page hears it within ten seconds.
  private def framed(): Task[Boolean] = Task.defer {
    val ran = Task.completable[Boolean]
    var answered = false
    def answer(ok: Boolean): Unit = if (!answered) {
      answered = true
      ran.success(ok)
    }
    WebView.frameHost = Some(WebView.frameShell)
    val iframe = dom.document.createElement("iframe").asInstanceOf[dom.html.IFrame]
    dom.document.body.appendChild(iframe)
    val frame = new WebFrame(iframe, "bridge")
    frame.sandbox(Some(Set("allow-scripts")))
    frame.hearSandboxed(true)
    frame.hear(said => if (said == "frame-ran") answer(true))
    val html = "<!doctype html><html><head><meta charset=\"utf-8\"><meta http-equiv=\"Content-Security-Policy\" " +
      "content=\"default-src 'none'; script-src 'nonce-n0nce'\"></head><body><p>Its own HTML</p>" +
      "<script nonce=\"n0nce\">parent.postMessage('frame-ran', '*');</script></body></html>"
    val blob = new dom.Blob(js.Array(html), new dom.BlobPropertyBag { `type` = "text/html" })
    frame.source(dom.URL.createObjectURL(blob))
    dom.window.setTimeout(() => answer(false), 10000)
    ran
  }

  // One framed view given three sources in a row, as Voidcraft's email reader re-makes its page: a blob, a new blob,
  // then the second's HTML rewritten into a third. Each must be a document of its own (the frame host's address with
  // `?s=<n>`): only the fragment changing would be a navigation within the first page's document, which neither says
  // it is ready nor shows the new HTML. For each source, whether its script ran and the view was told it was shown
  // (`onLoaded`, as the frame host says `shown`), with the frame's address.
  private def reframed(): Task[List[(Boolean, String)]] = {
    WebView.frameHost = Some(WebView.frameShell)
    val iframe = dom.document.createElement("iframe").asInstanceOf[dom.html.IFrame]
    dom.document.body.appendChild(iframe)
    val frame = new WebFrame(iframe, "bridge")
    frame.sandbox(Some(Set("allow-scripts")))
    frame.hearSandboxed(true)
    def page(label: String, words: String): String =
      "<!doctype html><html><head><meta charset=\"utf-8\"><meta http-equiv=\"Content-Security-Policy\" " +
        "content=\"default-src 'none'; script-src 'nonce-n0nce'\"></head><body><p id=\"words\">" + words + "</p>" +
        "<script nonce=\"n0nce\">parent.postMessage('" + label + ":' + document.getElementById('words').textContent, '*');" +
        "</script></body></html>"
    def blob(html: String): String =
      dom.URL.createObjectURL(new dom.Blob(js.Array(html), new dom.BlobPropertyBag { `type` = "text/html" }))
    // shown: `label:words` heard from the page and the view told, within ten seconds
    def show(url: String, expected: String): Task[(Boolean, String)] = Task.defer {
      val done = Task.completable[(Boolean, String)]
      var answered = false
      var ran = false
      var told = false
      def answer(ok: Boolean): Unit = if (!answered) {
        answered = true
        done.success(ok -> iframe.src)
      }
      frame.hear(said => if (said == expected) {
        ran = true
        if (told) answer(true)
      })
      frame.onLoaded(() => {
        told = true
        if (ran) answer(true)
      })
      frame.source(url)
      dom.window.setTimeout(() => answer(false), 10000)
      done
    }
    val second = page("second", "With its background")
    for {
      a <- show(blob(page("first", "The first page")), "first:The first page")
      b <- show(blob(second), "second:With its background")
      c <- show(blob(second.replace("With its background", "Its background hidden").replace("'second:", "'third:")),
        "third:Its background hidden")
      _ = frame.release()
      _ = iframe.parentNode.removeChild(iframe)
    } yield List(a, b, c)
  }

  def main(args: Array[String]): Unit = {
    dom.document.addEventListener("securitypolicyviolation", (e: dom.Event) => {
      val v = e.asInstanceOf[js.Dynamic]
      say(s"csp ${v.violatedDirective} ${v.blockedURI}")
    })
    check("the page is cross-origin isolated, as its server asked", js.Dynamic.global.crossOriginIsolated.asInstanceOf[Boolean])
    val missing = Worker.at("everyui-workers/none/worker.js")
    val all = for {
      _ <- round("adder")
      _ <- round("plain")
      gone <- missing.ask("add", bytes(1, 2)).attempt
      _ = check("a worker that is not there fails its ask", failedWith(gone, "failed to load or start") && missing.closed)
      ran <- framed()
      _ = check("a WebView's own HTML, shown through the frame host, runs its nonce'd script under the page's script-src 'self'", ran)
      shown <- reframed()
      _ = shown.zipWithIndex.foreach { case ((ok, at), i) =>
        check(s"a framed view's source ${i + 1} of three in a row, a document of its own ($at), said ready and was shown",
          ok && at.contains("s=" + (i + 1).toString + "#"))
      }
      // Voidcraft's real MLS library, where the build was given it and the check asks for it (`?mls`)
      _ <- if (dom.window.location.search.contains("mls")) MlsRound.run(check) else Task.unit
    } yield say("done")
    all.attempt.map {
      case Failure(e) => say("FAILED the checks threw " + e)
      case Success(_) => ()
    }.startUnit()
  }
}

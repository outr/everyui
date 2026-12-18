package everyui.sbt

import java.io.File
import java.nio.file.Files

/** The app's own code the web app's service worker runs for its pushes, handed to `WebApp.write` as its `push`
  * (`WebApp.write(out, manifest, version, Some(module.json(out, manifest.name)))`): with no window of the app in
  * sight, a data push is handed to it, and it answers the notice to show in the app's own words (a message decrypted
  * on the device, as Signal and WhatsApp show one); a reply typed into a notification and a button that runs in the
  * background (Mark read) are handed to it rather than to a page. Its files are `worker`'s,
  * a `WebWorker` of `everyuiWebWorkers` that `WebWorkerFiles` writes into `everyui-workers/<name>/` before
  * `WebApp.write` runs: its `scripts` (a wasm-bindgen glue, or the module itself in plain JavaScript), then its
  * Scala.js `entry` (`everyui.worker.ServiceWorkerPush.serve`), imported by the worker as it starts (`importScripts`,
  * each named with `?v=` of its bytes, so a new build is a new worker), and its `wasm`, started as its `init` says at
  * the first ask (`ServiceWorkerPush.wasm`, or `context.wasm()` in JavaScript). The same worker may serve the page too
  * (`Worker(name)`), its entry telling which it is in (`ServiceWorkerPush.inServiceWorker`).
  *
  * Where its handler is absent, throws, or does not answer within `answerWithin` milliseconds, the worker shows the
  * push's stand-in, so that no push goes unshown (a browser holds one that shows nothing against the site): the push's
  * own title and body, else `standInTitle` (the app's name where it is "") and `standInBody`. The files are the
  * bundle's own, listed in its manifest as the worker's (`bundle-manifest.json`), so a strict page's verifier sees
  * every one. The JavaScript contract (`self.everyuiPush`) is CONSUMING.md's "Decrypted pushes". (0.1.98) */
case class WebPushModule(worker: WebWorker, standInTitle: String = "", standInBody: String = "New notification",
                         answerWithin: Int = 8000) {
  require(answerWithin > 0 && answerWithin <= 60000, s"a push module answers within 1 to 60000 ms: $answerWithin")
  require(worker.scripts.nonEmpty || worker.entry.nonEmpty,
    s"the push module's worker ${worker.name} has neither scripts nor a Scala.js entry to run")

  /** What the service worker is told of it (`WebApp.worker`'s `push`), its files as `out` has them: each file's path
    * from the bundle's root with `?v=` of its bytes (none where `out` lacks it), the global wasm-bindgen's glue
    * defines, the stand-in's words (`appName` where `standInTitle` is ""), and the time it has. */
  def json(out: File, appName: String): fabric.Json = {
    import fabric.*
    val dir = WebWorker.directory + "/" + worker.name + "/"
    def at(path: String): String = {
      val file = new File(out, dir + path)
      dir + path + (if (file.isFile) "?v=" + WebScripts.hash(Files.readAllBytes(file.toPath)) else "")
    }
    val (init, global) = worker.init match {
      case WasmInit.Bindgen(g) => ("bindgen", g)
      case WasmInit.Instantiate => ("instantiate", "")
    }
    obj("name" -> str(worker.name), "scripts" -> arr(worker.scripts.map(s => str(at(s.path)))*),
      "main" -> worker.entry.map(_ => str(at(WebWorker.main))).getOrElse(Null),
      "wasm" -> worker.wasm.map(w => str(at(w.path))).getOrElse(Null), "init" -> str(init), "global" -> str(global),
      "title" -> str(if (standInTitle.nonEmpty) standInTitle else appName), "body" -> str(standInBody),
      "wait" -> num(answerWithin))
  }
}

package everyui.render

import org.scalajs.dom

import scala.scalajs.js

/** LiveKit's client in the page, for a call (LiveKitEngine): loaded by `<script src>` from the files served next to
  * the page, once, the first time a call connects or a preview opens (LiveKitPreview), and never before. The files
  * come in everyui-web (`everyui-livekit/<version>/`), and sbt-everyui's `everyuiWebGuests` copies them out beside the
  * page, so a Content-Security-Policy of `script-src 'self'` holds (a call also needs `connect-src` to reach the
  * LiveKit server's `wss:` address).
  *
  * {{{
  *   LiveKitScript.root = "/static/everyui-livekit/" + LiveKitScript.version   // served somewhere else
  * }}}
  */
object LiveKitScript {
  /** The version of livekit-client bundled (project/LiveKitAssets.scala). */
  val version: String = "2.23.0"

  /** Where its files are: relative to the page's base (its `<base href>`, else its address), under a sealed bundle's
    * (WebAssets), or a whole address. */
  var root: String = "everyui-livekit/" + version

  /** The client's module (`LivekitClient`: `Room`, `RoomEvent`, ...), once the script has loaded. */
  def client: js.Dynamic = dom.window.asInstanceOf[js.Dynamic].LivekitClient

  /** `f` with whether the client is in the page, as `PageScript.load`. */
  def load(f: Boolean => Unit): Unit = script.load(f)

  /** The name of LiveKit's end-to-end encryption worker beside the client (its `livekit-client.e2ee.worker.js`), which a
    * call encrypted end to end starts as a worker of the page's own origin, by its address (never a `blob:`), so a
    * strict page (its bundle manifest lists it as the worker `livekit-e2ee`) still has encrypted calls. (0.1.99) */
  val e2eeWorker: String = "livekit-client.e2ee.worker.js"

  /** Where the encryption worker is: beside the client, a whole address resolved against the page's base. (0.1.99) */
  def workerUrl: String = PageScript.file(root, e2eeWorker)

  private val script = new PageScript("call", () => !js.isUndefined(client),
    () => PageScript.file(root, "livekit-client.umd.js"))
}

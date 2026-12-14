package everyui.seo

/** One file of a web bundle, as its manifest (`BundleManifest`) lists it: `path` from the bundle's root (no leading
  * `/`), its `size` in bytes, its SHA-256 in hex (`sha256`) and as Subresource Integrity and CSP name it
  * (`integrity`, `sha256-<base64>`), the `contentType` to serve it with, its `role` (`BundleFile.Page`, …), the worker
  * it belongs to, if any, and whether a host may cache it for good (`immutable`: under the sealed bundle's `a/<hash>/`,
  * or a script named by its hash). */
case class BundleFile(path: String, size: Long, sha256: String, integrity: String, contentType: String, role: String,
                      worker: Option[String], immutable: Boolean)

object BundleFile {
  /** index.html. */
  val Page: String = "page"
  /** sw.js, the web app's service worker. */
  val ServiceWorker: String = "service-worker"
  /** A dedicated worker's own script (everyui-workers/<name>/worker.js), which loads the rest. */
  val Worker: String = "worker"
  /** A worker's other scripts: its glue, its Scala.js. */
  val WorkerScript: String = "worker-script"
  /** A WebAssembly module, the page's or a worker's. */
  val Wasm: String = "wasm"
  /** Any other script: main.js, the loader, webapp.js, a guest's. */
  val Script: String = "script"
  /** The frame host's page (everyui-frame/frame.html), which a WebView's own HTML is shown through: answered with a
    * frame's own policy (`BundlePolicy.frame`), never the page's. */
  val Frame: String = "frame"
  /** Anything else: fonts, pictures, translations, data. */
  val Asset: String = "asset"
}

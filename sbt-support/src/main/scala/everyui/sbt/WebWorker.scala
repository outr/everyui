package everyui.sbt

/** A dedicated web worker the bundle ships (the sbt setting `everyuiWebWorkers`), which the page starts with
  * everyui-web's `everyui.worker.Worker(name)`. Its script, written by `WebWorkerFiles`, loads in order:
  *
  *  1. `scripts`, each with `importScripts` (a wasm-bindgen glue, built `--target no-modules`);
  *  1. `wasm`, as `init` says, awaited: wasm-bindgen's `wasm_bindgen({ module_or_path })`, or instantiated itself;
  *  1. `entry`'s Scala.js: the app's object of that name, with a `main(args: Array[String])` that calls
  *     `everyui.worker.WorkerSide.serve`, linked from the app's own project on its own (`everyuiWebWorkerLinkJS`) as a
  *     script, so it carries only what the worker's code reaches.
  *
  * {{{
  *   everyuiWebWorkers += WebWorker("crypto", entry = Some("voidcraft.mls.CryptoWorker"),
  *     scripts = Seq(WebAsset(mls / "voidcraft_mls.js", "voidcraft_mls.js")),
  *     wasm = Some(WebAsset(mls / "voidcraft_mls_bg.wasm", "voidcraft_mls_bg.wasm")))
  * }}}
  *
  * Its files go in `everyui-workers/<name>/` at their paths, each named in the worker's script with `?v=<hash>` of its
  * bytes, and the worker's script so named in the page (`<meta name="everyui-worker">`), so a reload of a bundle not
  * sealed still takes no glue of one build with a .wasm of another; a sealed one has them all under `a/<hash>/` too.
  * `name` is lower-case letters, digits, `-` and `_`. */
case class WebWorker(name: String, entry: Option[String] = None, scripts: Seq[WebAsset] = Nil,
                     wasm: Option[WebAsset] = None, init: WasmInit = WasmInit.Bindgen()) {
  require(name.matches("[a-z0-9_-]+"), s"a web worker's name is lower-case letters, digits, '-' and '_': $name")
  private val paths = scripts.map(_.path) ++ wasm.map(_.path)
  require(paths.distinct.size == paths.size, s"the web worker $name has two files at the same path")
  require(!paths.exists(p => p == WebWorker.script || p == WebWorker.main),
    s"the web worker $name's files cannot be ${WebWorker.script} or ${WebWorker.main}, which are its own")
  require(name != WebBundleManifest.pdfjsWorker, s"a web worker cannot be named $name: the bundle's manifest names pdf.js's own so")
  require(name != WebBundleManifest.livekitWorker,
    s"a web worker cannot be named $name: the bundle's manifest names LiveKit's encryption worker so")
  init match {
    case WasmInit.Bindgen(global) => WebWorker.requireGlobal(name, global)
    case WasmInit.Instantiate => ()
  }
}

object WebWorker {
  /** The directory every worker's files go under, each in its own named after it. */
  val directory: String = "everyui-workers"
  /** The worker's own script, which loads the rest. */
  val script: String = "worker.js"
  /** Its Scala.js, as linked from `entry`. */
  val main: String = "main.js"

  /** The worker's script: `scripts` imported, `wasm` started as `init` says, then `main`, each a URL relative to the
    * script itself (with its `?v=`). Messages the page sends before the Scala.js serves them are held in
    * `self.everyuiWorker.held`, for `WorkerSide.serve` to answer first; where anything fails it posts
    * `{ everyuiFailed: <why> }`, which fails every ask the page makes of it. */
  def bootstrap(name: String, scripts: Seq[String], wasm: Option[String], init: WasmInit, main: Option[String]): String = {
    val imports = if (scripts.isEmpty) "" else s"    importScripts(${scripts.map(s => s"at(${quote(s)})").mkString(", ")});\n"
    val start = wasm.fold("") { _ =>
      init match {
        case WasmInit.Bindgen(global) =>
          requireGlobal(name, global)
          // by its bare name: the glue's top-level let is a global binding, never a property of self, and eval is out
          // (the worker's policy refuses it); self's still, where a glue puts its global there itself
          s"""    const glued = typeof $global === "function" ? $global : self[${quote(global)}];
             |    if (typeof glued !== "function") throw new Error("its scripts define no " + ${quote(global)} + " to start its WebAssembly");
             |    worker.wasm = await glued({ module_or_path: worker.wasmUrl });
             |""".stripMargin
        case WasmInit.Instantiate =>
          """    const response = await fetch(worker.wasmUrl);
            |    if (!response.ok) throw new Error(worker.wasmUrl + " answered " + response.status);
            |    const type = (response.headers.get("Content-Type") || "").split(";")[0].trim();
            |    let made;
            |    if (type === "application/wasm" && typeof WebAssembly.instantiateStreaming === "function") {
            |      made = await WebAssembly.instantiateStreaming(response, {});
            |    } else {
            |      console.warn("[everyui] " + worker.wasmUrl + " is served as " + (type || "nothing") + ", not application/wasm: compiled from its bytes, which is slower");
            |      made = await WebAssembly.instantiate(await response.arrayBuffer(), {});
            |    }
            |    worker.wasm = made.instance.exports;
            |""".stripMargin
      }
    }
    val scala = main.fold("")(m => s"    importScripts(at(${quote(m)}));\n")
    s"""// EveryUI's web worker "$name", written by sbt-everyui (WebWorkerFiles): its scripts, its WebAssembly, then its
       |// Scala.js, in that order. Messages that come before its Scala.js serves them are held for it (WorkerSide.serve).
       |(() => {
       |  const at = path => new URL(path, self.location.href).href;
       |  const worker = self.everyuiWorker = { name: ${quote(name)}, wasmUrl: ${wasm.fold("null")(w => s"at(${quote(w)})")}, wasm: null, held: [], hold: null, failed: null };
       |  worker.hold = e => { worker.held.push(e); };
       |  self.addEventListener("message", worker.hold);
       |  const fail = e => {
       |    worker.failed = "the worker " + worker.name + " failed to start: " + (e && e.message ? e.message : String(e));
       |    console.error("[everyui] " + worker.failed);
       |    self.postMessage({ everyuiFailed: worker.failed });
       |  };
       |  const start = async () => {
       |$imports$start$scala  };
       |  start().catch(fail);
       |})();
       |""".stripMargin
  }

  // the glue's global is written into the script as an identifier, so it has to be one
  private[sbt] def requireGlobal(name: String, global: String): Unit =
    require(WasmInit.isGlobalName(global), s"the web worker $name's WasmInit.Bindgen global is not a JavaScript " +
      s"identifier it can be named by (letters, digits, '_' and '$$', not a reserved word): $global")

  private def quote(s: String): String =
    "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("<", "\\u003c") + "\""
}

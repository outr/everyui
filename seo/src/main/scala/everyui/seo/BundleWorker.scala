package everyui.seo

/** A dedicated worker a web bundle ships, as its manifest lists it: its `name` (what the page starts it by), the path
  * of its own `script`, and whether it starts a WebAssembly module (`wasm`), for which its policy allows
  * `'wasm-unsafe-eval'`. */
case class BundleWorker(name: String, script: String, wasm: Boolean)

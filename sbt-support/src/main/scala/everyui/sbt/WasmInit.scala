package everyui.sbt

/** How a web worker (`WebWorker`) starts its WebAssembly module, before its Scala.js runs. */
enum WasmInit {
  /** wasm-bindgen's glue built `--target no-modules`: one of the worker's scripts defines `global` (`wasm_bindgen` by
    * default, `--no-modules-global` otherwise), and the worker awaits `global({ module_or_path: <the .wasm's URL> })`.
    * What it answers (the module's exports) is `WorkerSide.wasm`; the glue's own functions stay on `global`. */
  case Bindgen(global: String = "wasm_bindgen")

  /** A module that imports nothing, fetched and instantiated by the worker itself (`WebAssembly.instantiateStreaming`),
    * its exports `WorkerSide.wasm`. */
  case Instantiate
}

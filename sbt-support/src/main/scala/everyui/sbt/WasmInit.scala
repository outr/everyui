package everyui.sbt

/** How a web worker (`WebWorker`) starts its WebAssembly module, before its Scala.js runs. */
enum WasmInit {
  /** wasm-bindgen's glue built `--target no-modules`: one of the worker's scripts defines `global` (`wasm_bindgen` by
    * default, `--no-modules-global` otherwise), and the worker awaits `global({ module_or_path: <the .wasm's URL> })`.
    * What it answers (the module's exports) is `WorkerSide.wasm`; the glue's own functions stay on `global`.
    *
    * The glue declares it with a top-level `let` (wasm-bindgen 0.2.130's begins `let wasm_bindgen = (function(exports)
    * {`), which in a classic script is a global binding reached by its name alone and never a property of `self`, so
    * the worker's script names it bare: `global` must be a JavaScript identifier (`WasmInit.isGlobalName`), checked as
    * the build reads the setting. */
  case Bindgen(global: String = "wasm_bindgen")

  /** A module that imports nothing, fetched and instantiated by the worker itself (`WebAssembly.instantiateStreaming`),
    * its exports `WorkerSide.wasm`. */
  case Instantiate
}

object WasmInit {
  // JavaScript's reserved words and the globals no glue would name its own, and the names the worker's script keeps
  // for itself where it looks the glue's global up, which would hide it
  private val taken: Set[String] = Set("arguments", "await", "break", "case", "catch", "class", "const", "continue",
    "debugger", "default", "delete", "do", "else", "enum", "eval", "export", "extends", "false", "finally", "for",
    "function", "if", "implements", "import", "in", "instanceof", "interface", "let", "new", "null", "package",
    "private", "protected", "public", "return", "static", "super", "switch", "this", "throw", "true", "try", "typeof",
    "undefined", "var", "void", "while", "with", "yield", "NaN", "Infinity", "self", "globalThis", "importScripts",
    "at", "worker", "fail", "start", "glued")

  /** Whether `name` can be written in the worker's script as a bare identifier for `Bindgen`'s global: ASCII letters,
    * digits, `_` and `$`, not starting with a digit, and not a reserved word or one of the script's own names. */
  def isGlobalName(name: String): Boolean = name.matches("[A-Za-z_$][A-Za-z0-9_$]*") && !taken(name)
}

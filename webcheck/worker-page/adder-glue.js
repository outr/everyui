// A stand-in for wasm-bindgen's no-modules glue (`--target no-modules`), for the worker page's "adder" worker: a global
// function that takes { module_or_path }, instantiates the module there and answers its exports, as wasm_bindgen does.
// Declared with a top-level let, as the real glue declares its own (wasm-bindgen 0.2.130's begins
// `let wasm_bindgen = (function(exports) {`): a global binding reached by its name alone, not a property of self, which
// is how the worker's script has to find it.
let adder_bindgen = (function () {
  async function init(options) {
    const path = options && options.module_or_path;
    if (typeof path !== "string") throw new Error("adder_bindgen: no module_or_path");
    const made = await WebAssembly.instantiateStreaming(fetch(path), {});
    init.add = made.instance.exports.add;
    return made.instance.exports;
  }
  return init;
})();
self.adderGlueLoaded = true;

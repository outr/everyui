// A stand-in for wasm-bindgen's no-modules glue (`--target no-modules`), for the worker page's "adder" worker: a global
// function that takes { module_or_path }, instantiates the module there and answers its exports, as wasm_bindgen does.
var adder_bindgen = (function () {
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

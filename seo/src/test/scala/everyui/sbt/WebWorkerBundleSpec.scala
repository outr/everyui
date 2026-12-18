package everyui.sbt

import everyui.seo.{BundleFile, BundleManifest, BundlePolicy, BundlePolicyOptions, BundleWorker, FramePolicyOptions}
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.File
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.Files
import java.security.MessageDigest
import java.util.Base64

/** A bundle with a worker (`WebWorkerFiles`: its glue, its .wasm, its Scala.js) and an asset of the app's
  * (`WebAsset`), sealed: every file fingerprinted and listed in bundle-manifest.json with its SHA-256, read back by
  * everyui-seo's `BundleManifest`, and the policies and headers `BundlePolicy` writes from it. */
class WebWorkerBundleSpec extends AnyWordSpec with Matchers {
  private def put(dir: File, path: String, text: String): File = {
    val f = new File(dir, path)
    f.getParentFile.mkdirs()
    Files.write(f.toPath, text.getBytes(UTF_8))
    f
  }
  private def bytes(f: File): Array[Byte] = Files.readAllBytes(f.toPath)
  private def text(f: File): String = new String(bytes(f), UTF_8)
  private def sha(b: Array[Byte]): Array[Byte] = MessageDigest.getInstance("SHA-256").digest(b)
  private def hex(b: Array[Byte]): String = b.map(x => f"${x & 0xff}%02x").mkString
  private def walk(dir: File, path: String = ""): Seq[String] = dir.listFiles().toSeq.flatMap { f =>
    val p = if (path.isEmpty) f.getName else path + "/" + f.getName
    if (f.isDirectory) walk(f, p) else Seq(p)
  }

  private val inline = "window.started = 1;"
  private val glueText = (1 to 200).map(i => s"function g$i(a){return a+$i;}").mkString("\n")

  /** A bundle staged as an app's bundle task stages one: the scripts, a worker, an asset; sealed unless not. */
  private def bundle(wasmText: String = "\u0000asm" + "wasm bytes " * 300, sealing: Boolean = true): File = {
    val src = Files.createTempDirectory("worker-src").toFile
    val out = Files.createTempDirectory("worker-bundle").toFile
    val page = put(src, "index.html", "<!doctype html><html><head><title>A</title>" +
      s"<script>$inline</script><script type=\"application/ld+json\">{\"a\":1}</script></head>" +
      "<body><script src=\"main.js\"></script></body></html>")
    val main = put(src, "main.js", (1 to 300).map(i => s"function m$i(a){return a*$i;}").mkString("\n"))
    val glue = put(src, "mls/voidcraft_mls.js", glueText)
    val wasm = put(src, "mls/voidcraft_mls_bg.wasm", wasmText)
    val workerMain = put(src, "worker/main.js", "e2ee();")
    val data = put(src, "table.bin", "a table")
    WebScripts(Some(main), jsModule = false, None).writeTo(out, page)
    WebWorkerFiles(Seq(WebWorker("crypto", entry = Some("voidcraft.CryptoWorker"),
      scripts = Seq(WebAsset(glue, "voidcraft_mls.js")), wasm = Some(WebAsset(wasm, "voidcraft_mls_bg.wasm")))),
      Map("crypto" -> workerMain)).writeTo(out)
    WebAsset.writeTo(Seq(WebAsset(data, "data/table.bin")), out)
    if (sealing) WebBundle.seal(out) else WebBundleManifest.write(out)
    out
  }

  private def jsString(s: String): String =
    "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\""

  /** A worker's script (`WebWorker.bootstrap`, one glue script and a .wasm started by `WasmInit.Bindgen()`) run in
    * Node, in a context of its own whose `importScripts` runs `glue` there, as a worker's classic scripts share one
    * global scope: what the start answered and why it failed, if it did. */
  private def started(glue: String): String = {
    val script = WebWorker.bootstrap("w", Seq("glue.js"), Some("m.wasm?v=1"), WasmInit.Bindgen(), None)
    val js = "const vm = require('vm');\n" +
      "const ctx = { URL: URL, console: { error: function () {} }, location: { href: 'https://app.example/w/worker.js' } };\n" +
      "ctx.self = ctx;\nctx.addEventListener = function () {};\nctx.postMessage = function () {};\nvm.createContext(ctx);\n" +
      s"ctx.importScripts = function () { vm.runInContext(${jsString(glue)}, ctx); };\n" +
      s"vm.runInContext(${jsString(script)}, ctx);\n" +
      "setTimeout(function () { console.log(JSON.stringify({ wasm: ctx.everyuiWorker.wasm, failed: ctx.everyuiWorker.failed })); }, 100);\n"
    val node = new ProcessBuilder("node", "-").redirectErrorStream(true).start()
    node.getOutputStream.write(js.getBytes(UTF_8))
    node.getOutputStream.close()
    val printed = new String(node.getInputStream.readAllBytes(), UTF_8).trim
    node.waitFor() shouldBe 0
    printed
  }

  private lazy val out = bundle()
  private lazy val manifest = BundleManifest.read(out)
  private lazy val base = """a/[0-9a-f]{12}/""".r.findFirstIn(text(new File(out, "index.html"))).get

  "A sealed bundle's manifest" should {
    "list every file served, and only those: not itself, nor the compressed copies beside a file" in {
      val served = walk(out).filterNot(p => p == BundleManifest.fileName ||
        Seq(".br", ".gz").exists(s => p.endsWith(s) && new File(out, p.stripSuffix(s)).isFile)).sorted
      manifest.files.map(_.path) shouldBe served
      manifest.files.map(_.path) should contain allOf("index.html", WebBundle.listing)
      new File(out, base + "everyui-workers/crypto/voidcraft_mls_bg.wasm.br").isFile shouldBe true
    }
    "hash each file as it is on disk: SHA-256 in hex, and as integrity in base64" in {
      manifest.check(out) shouldBe empty
      manifest.files.foreach { f =>
        val digest = sha(bytes(new File(out, f.path)))
        f.sha256 shouldBe hex(digest)
        f.integrity shouldBe "sha256-" + Base64.getEncoder.encodeToString(digest)
        f.size shouldBe new File(out, f.path).length
      }
    }
    "name the build by the SHA-256 of its listing" in {
      manifest.fingerprint shouldBe hex(sha(manifest.listing.getBytes(UTF_8)))
      manifest.listing.linesIterator.size shouldBe manifest.files.size
      manifest.format shouldBe WebBundleManifest.format
      manifest.version should fullyMatch regex "[0-9a-f]{12}"
    }
    "find a file whatever its request's path looks like, and catch one changed on disk" in {
      val wasm = base + "everyui-workers/crypto/voidcraft_mls_bg.wasm"
      manifest.file("/" + wasm + "?v=123").map(_.path) shouldBe Some(wasm)
      manifest.file("nothing.js") shouldBe None
      val changed = Files.createTempDirectory("changed").toFile
      manifest.files.foreach(f => put(changed, f.path, text(new File(out, f.path))))
      put(changed, wasm, "another build's")
      manifest.check(changed).mkString should include("voidcraft_mls_bg.wasm")
      new File(changed, base + "data/table.bin").delete()
      manifest.check(changed).exists(_.contains("data/table.bin is missing")) shouldBe true
    }
  }

  "A worker's files" should {
    "be fingerprinted under the sealed base, each typed and given its role" in {
      def at(path: String): BundleFile = manifest.file(base + path).getOrElse(fail(s"$path is not listed"))
      val wasm = at("everyui-workers/crypto/voidcraft_mls_bg.wasm")
      (wasm.contentType, wasm.role, wasm.worker, wasm.immutable) shouldBe (("application/wasm", BundleFile.Wasm, Some("crypto"), true))
      at("everyui-workers/crypto/worker.js").role shouldBe BundleFile.Worker
      at("everyui-workers/crypto/voidcraft_mls.js").role shouldBe BundleFile.WorkerScript
      at("everyui-workers/crypto/main.js").role shouldBe BundleFile.WorkerScript
      at("data/table.bin").role shouldBe BundleFile.Asset
      manifest.file("index.html").map(f => (f.role, f.immutable)) shouldBe Some((BundleFile.Page, false))
      val main = manifest.files.find(f => f.path.matches("main\\.[0-9a-f]{12}\\.js")).getOrElse(fail("main.js is not hashed"))
      (main.role, main.immutable, main.contentType) shouldBe ((BundleFile.Script, true, "text/javascript; charset=utf-8"))
      manifest.workers shouldBe Seq(BundleWorker("crypto", base + "everyui-workers/crypto/worker.js", wasm = true))
      manifest.pageWasm shouldBe false
    }
    "be named in the page under the base, the worker's script by its hash" in {
      val script = bytes(new File(out, base + "everyui-workers/crypto/worker.js"))
      text(new File(out, "index.html")) should include(s"""<meta name="everyui-worker" data-name="crypto" content="${base}everyui-workers/crypto/worker.js?v=${WebScripts.hash(script)}">""")
    }
    "load the glue, then the .wasm awaited by wasm-bindgen's start, then the Scala.js, each by its hash" in {
      val dir = new File(out, base + "everyui-workers/crypto")
      val script = text(new File(dir, "worker.js"))
      def v(name: String): String = name + "?v=" + WebScripts.hash(bytes(new File(dir, name)))
      val glue = script.indexOf(s"""importScripts(at("${v("voidcraft_mls.js")}"))""")
      val wasm = script.indexOf(s"""wasmUrl: at("${v("voidcraft_mls_bg.wasm")}")""")
      val start = script.indexOf("""await glued({ module_or_path: worker.wasmUrl })""")
      val scala = script.indexOf(s"""importScripts(at("${v("main.js")}"))""")
      Seq(wasm, glue, start, scala).forall(_ >= 0) shouldBe true
      glue should be < start
      start should be < scala
      script should include("self.addEventListener(\"message\", worker.hold)")
      script should include("everyuiFailed")
    }
    "name wasm-bindgen's global bare, as its glue's top-level let is no property of self, and refuse one that is no identifier" in {
      val script = text(new File(out, base + "everyui-workers/crypto/worker.js"))
      script should include("""const glued = typeof wasm_bindgen === "function" ? wasm_bindgen : self["wasm_bindgen"];""")
      script should not include "eval("
      val named = WebWorker.bootstrap("w", Seq("g.js"), Some("m.wasm"), WasmInit.Bindgen("my_glue$1"), None)
      named should include("""typeof my_glue$1 === "function" ? my_glue$1 : self["my_glue$1"]""")
      Seq("wasm-bindgen", "1glue", "let", "self", "worker", "glued", "a;b", "", "wasm_bindgen()").foreach { bad =>
        WasmInit.isGlobalName(bad) shouldBe false
        an[IllegalArgumentException] should be thrownBy WebWorker("w", wasm = None, init = WasmInit.Bindgen(bad))
      }
      WasmInit.isGlobalName("wasm_bindgen") shouldBe true
      WasmInit.isGlobalName("$mls") shouldBe true
      an[IllegalArgumentException] should be thrownBy WebWorker(WebBundleManifest.pdfjsWorker)
    }
    "start wasm-bindgen's no-modules glue, whose global is a top-level let, in Node" in {
      // the shape wasm-bindgen 0.2.130's --target no-modules glue has: `let wasm_bindgen = (function(exports) {…})(…)`
      val letGlue = "let wasm_bindgen = (function (exports) {\n  async function init(o) { return { started: o.module_or_path }; }\n" +
        "  return Object.assign(init, exports);\n})({});\n"
      val selfGlue = "self.wasm_bindgen = async function (o) { return { started: 'on self ' + o.module_or_path }; };\n"
      started(letGlue) shouldBe """{"wasm":{"started":"https://app.example/w/m.wasm?v=1"},"failed":null}"""
      started(selfGlue) shouldBe """{"wasm":{"started":"on self https://app.example/w/m.wasm?v=1"},"failed":null}"""
      started("var nothing = 1;\n") shouldBe
        """{"wasm":null,"failed":"the worker w failed to start: its scripts define no wasm_bindgen to start its WebAssembly"}"""
    }
    "never pair one build's glue with another's .wasm: a new .wasm is a new base and a new name in the script" in {
      val other = bundle(wasmText = "\u0000asm" + "other wasm bytes " * 300)
      val otherBase = """a/[0-9a-f]{12}/""".r.findFirstIn(text(new File(other, "index.html"))).get
      otherBase should not be base
      text(new File(other, otherBase + "everyui-workers/crypto/worker.js")) should not be
        text(new File(out, base + "everyui-workers/crypto/worker.js"))
    }
    "be named without a base in a bundle not sealed, every file of it mutable" in {
      val unsealed = bundle(sealing = false)
      val read = BundleManifest.read(unsealed)
      text(new File(unsealed, "index.html")) should include("""content="everyui-workers/crypto/worker.js?v=""")
      read.files.exists(_.immutable) shouldBe false
      read.version shouldBe read.fingerprint.take(12)
      read.workers.map(_.script) shouldBe Seq("everyui-workers/crypto/worker.js")
      read.check(unsealed) shouldBe empty
    }
  }

  "WebAsset" should {
    "refuse a file at the top of the bundle, where it would not be fingerprinted, and a path out of it" in {
      val dir = Files.createTempDirectory("asset").toFile
      val f = put(dir, "x.wasm", "x")
      an[RuntimeException] should be thrownBy WebAsset.writeTo(Seq(WebAsset(f, "x.wasm")), dir)
      an[RuntimeException] should be thrownBy WebAsset.writeTo(Seq(WebAsset(f, "everyui-workers/x.wasm")), dir)
      an[IllegalArgumentException] should be thrownBy WebAsset(f, "../x.wasm")
      an[IllegalArgumentException] should be thrownBy WebAsset(f, "/x.wasm")
      an[IllegalArgumentException] should be thrownBy WebWorker("Crypto")
    }
  }

  "BundlePolicy" should {
    val inlineHash = "sha256-" + Base64.getEncoder.encodeToString(sha(inline.getBytes(UTF_8)))

    "allow the page's scripts from its origin and its inline script by its hash, no eval of any kind" in {
      manifest.inlineScripts shouldBe Seq(inlineHash)
      BundlePolicy.page(manifest) shouldBe
        s"script-src 'self' '$inlineHash'; worker-src 'self'; style-src 'self' 'unsafe-inline'; object-src 'none'; base-uri 'self'"
    }
    "allow WebAssembly in the worker that starts some, from its origin alone" in {
      BundlePolicy.worker(manifest, "crypto") shouldBe "default-src 'none'; script-src 'self' 'wasm-unsafe-eval'; connect-src 'self'"
      an[IllegalArgumentException] should be thrownBy BundlePolicy.worker(manifest, "none")
    }
    "allow WebAssembly in the page only where the app itself is built as some" in {
      val built = manifest.copy(inlineScripts = Nil, files = manifest.files :+
        BundleFile("a/x/wasm-1/main.wasm", 1, "00", "sha256-AA==", "application/wasm", BundleFile.Wasm, None, immutable = true))
      built.pageWasm shouldBe true
      BundlePolicy.page(built) should startWith("script-src 'self' 'wasm-unsafe-eval'; worker-src 'self';")
    }
    "add the server's own sources and directives, and refuse 'unsafe-eval'" in {
      val options = BundlePolicyOptions(workerSources = Seq("blob:"), scriptSources = Seq("https://cdn.example.com"),
        extra = Seq("img-src" -> "'self' data: https:", "frame-ancestors" -> "'none'"))
      BundlePolicy.page(manifest, options) shouldBe s"script-src 'self' '$inlineHash' https://cdn.example.com; " +
        "worker-src 'self' blob:; style-src 'self' 'unsafe-inline'; object-src 'none'; base-uri 'self'; " +
        "img-src 'self' data: https:; frame-ancestors 'none'"
      an[IllegalArgumentException] should be thrownBy BundlePolicyOptions(scriptSources = Seq("'unsafe-eval'"))
      an[IllegalArgumentException] should be thrownBy BundlePolicyOptions(extra = Seq("script-src" -> "'self' 'unsafe-eval'"))
    }
    "give each file its type, nosniff and caching, the page and the worker's script their policies" in {
      val wasm = "/" + base + "everyui-workers/crypto/voidcraft_mls_bg.wasm?v=1"
      BundlePolicy.headers(manifest, wasm).toMap shouldBe Map("Content-Type" -> "application/wasm",
        "X-Content-Type-Options" -> "nosniff", "Cache-Control" -> BundlePolicy.immutable)
      val worker = BundlePolicy.headers(manifest, base + "everyui-workers/crypto/worker.js").toMap
      worker("Content-Security-Policy") shouldBe BundlePolicy.worker(manifest, "crypto")
      worker("Content-Type") shouldBe "text/javascript; charset=utf-8"
      val page = BundlePolicy.headers(manifest, "/index.html").toMap
      page("Content-Security-Policy") shouldBe BundlePolicy.page(manifest)
      page("Cache-Control") shouldBe BundlePolicy.revalidate
      page.keySet should not contain "Cross-Origin-Opener-Policy"
      BundlePolicy.headers(manifest, "/settings") shouldBe empty
      BundlePolicy.pageHeaders(manifest).toMap.apply("Content-Security-Policy") shouldBe BundlePolicy.page(manifest)
    }
    "make the page cross-origin isolated only when asked, its worker and files saying they may be embedded" in {
      val isolated = BundlePolicyOptions(isolated = true)
      val page = BundlePolicy.pageHeaders(manifest, isolated).toMap
      page("Cross-Origin-Opener-Policy") shouldBe "same-origin"
      page("Cross-Origin-Embedder-Policy") shouldBe "require-corp"
      BundlePolicy.headers(manifest, base + "everyui-workers/crypto/worker.js", isolated).toMap
        .get("Cross-Origin-Embedder-Policy") shouldBe Some("require-corp")
      BundlePolicy.headers(manifest, base + "everyui-workers/crypto/voidcraft_mls_bg.wasm", isolated).toMap
        .get("Cross-Origin-Resource-Policy") shouldBe Some("same-origin")
    }
  }

  /** A bundle with EveryUI's own guests in it, as `everyuiWebGuests` copies them beside the page: pdf.js (its page
    * module, its worker, its image decoders and their JavaScript fallbacks, its CMaps) and the frame host; sealed. */
  private lazy val guests: File = {
    val src = Files.createTempDirectory("guests-src").toFile
    val out = Files.createTempDirectory("guests-bundle").toFile
    val page = put(src, "index.html", "<!doctype html><html><head><title>G</title></head><body><script src=\"main.js\"></script></body></html>")
    val main = put(src, "main.js", (1 to 300).map(i => s"function m$i(a){return a*$i;}").mkString("\n"))
    WebScripts(Some(main), jsModule = false, None).writeTo(out, page)
    val pdfjs = "everyui-pdfjs/6.5.438/"
    put(out, pdfjs + "pdf.min.mjs", "export const display = 1;")
    put(out, pdfjs + "load.mjs", "import * as pdfjs from \"./pdf.min.mjs\";")
    put(out, pdfjs + "pdf.worker.min.mjs", "WebAssembly.instantiate(bytes, imports);")
    put(out, pdfjs + "wasm/jbig2.wasm", "\u0000asm jbig2")
    put(out, pdfjs + "wasm/qcms_bg.wasm", "\u0000asm qcms")
    put(out, pdfjs + "wasm/jbig2_nowasm_fallback.js", "export default function () {}")
    put(out, pdfjs + "wasm/LICENSE_JBIG2", "a licence")
    put(out, pdfjs + "cmaps/Adobe-Japan1-0.bcmap", "a cmap")
    put(out, WebBundleManifest.frameShell, "<!doctype html><html><body><script>/* the frame host */</script></body></html>")
    WebBundle.seal(out, compress = false)
    out
  }
  private lazy val guestManifest = BundleManifest.read(guests)
  private lazy val guestBase = """a/[0-9a-f]{12}/""".r.findFirstIn(text(new File(guests, "index.html"))).get

  "pdf.js's files" should {
    def at(path: String): BundleFile =
      guestManifest.file(guestBase + "everyui-pdfjs/6.5.438/" + path).getOrElse(fail(s"$path is not listed"))

    "be listed as the worker pdfjs's, its image decoders with it, since pdf.js compiles them in its worker" in {
      (at("pdf.worker.min.mjs").role, at("pdf.worker.min.mjs").worker) shouldBe ((BundleFile.Worker, Some("pdfjs")))
      (at("wasm/jbig2.wasm").role, at("wasm/jbig2.wasm").worker) shouldBe ((BundleFile.Wasm, Some("pdfjs")))
      at("wasm/qcms_bg.wasm").worker shouldBe Some("pdfjs")
      (at("wasm/jbig2_nowasm_fallback.js").role, at("wasm/jbig2_nowasm_fallback.js").worker) shouldBe
        ((BundleFile.WorkerScript, Some("pdfjs")))
      at("wasm/LICENSE_JBIG2").role shouldBe BundleFile.Asset
      (at("pdf.min.mjs").role, at("pdf.min.mjs").worker) shouldBe ((BundleFile.Script, None))
      (at("load.mjs").role, at("load.mjs").worker) shouldBe ((BundleFile.Script, None))
      (at("cmaps/Adobe-Japan1-0.bcmap").role, at("cmaps/Adobe-Japan1-0.bcmap").worker) shouldBe ((BundleFile.Asset, None))
      guestManifest.workers shouldBe Seq(BundleWorker("pdfjs", guestBase + "everyui-pdfjs/6.5.438/pdf.worker.min.mjs", wasm = true))
      guestManifest.check(guests) shouldBe empty
    }
    "not make the page a WebAssembly page: pdf.js's worker has 'wasm-unsafe-eval', the page none" in {
      guestManifest.pageWasm shouldBe false
      BundlePolicy.page(guestManifest) shouldBe
        "script-src 'self'; worker-src 'self'; style-src 'self' 'unsafe-inline'; object-src 'none'; base-uri 'self'"
      BundlePolicy.worker(guestManifest, "pdfjs") shouldBe
        "default-src 'none'; script-src 'self' 'wasm-unsafe-eval'; connect-src 'self'"
      BundlePolicy.headers(guestManifest, guestBase + "everyui-pdfjs/6.5.438/pdf.worker.min.mjs").toMap
        .get("Content-Security-Policy") shouldBe Some(BundlePolicy.worker(guestManifest, "pdfjs"))
      BundlePolicy.headers(guestManifest, guestBase + "everyui-pdfjs/6.5.438/pdf.min.mjs").toMap
        .get("Content-Security-Policy") shouldBe None
    }
    "be listed the same in a bundle not sealed" in {
      val dir = Files.createTempDirectory("pdfjs-unsealed").toFile
      put(dir, "index.html", "<!doctype html><html><body></body></html>")
      put(dir, "everyui-pdfjs/6.5.438/pdf.worker.min.mjs", "worker")
      put(dir, "everyui-pdfjs/6.5.438/wasm/openjpeg.wasm", "\u0000asm")
      WebBundleManifest.write(dir)
      val read = BundleManifest.read(dir)
      read.workers shouldBe Seq(BundleWorker("pdfjs", "everyui-pdfjs/6.5.438/pdf.worker.min.mjs", wasm = true))
      read.pageWasm shouldBe false
    }
  }

  "LiveKit's encryption worker" should {
    "be listed as the worker livekit-e2ee, the client beside it a script, sealed or not (0.1.99)" in {
      val src = Files.createTempDirectory("livekit-src").toFile
      val out = Files.createTempDirectory("livekit-bundle").toFile
      val page = put(src, "index.html", "<!doctype html><html><head><title>L</title></head><body><script src=\"main.js\"></script></body></html>")
      val main = put(src, "main.js", (1 to 300).map(i => s"function m$i(a){return a*$i;}").mkString("\n"))
      WebScripts(Some(main), jsModule = false, None).writeTo(out, page)
      val livekit = "everyui-livekit/2.23.0/"
      put(out, livekit + "livekit-client.umd.js", "var LivekitClient = {};")
      put(out, livekit + "livekit-client.e2ee.worker.js", "onmessage = function () {};")
      put(out, livekit + "licenses/livekit-client.txt", "a licence")
      WebBundle.seal(out, compress = false)
      val manifest = BundleManifest.read(out)
      val base = """a/[0-9a-f]{12}/""".r.findFirstIn(text(new File(out, "index.html"))).get
      def at(path: String): BundleFile = manifest.file(base + livekit + path).getOrElse(fail(s"$path is not listed"))
      (at("livekit-client.e2ee.worker.js").role, at("livekit-client.e2ee.worker.js").worker) shouldBe
        ((BundleFile.Worker, Some(WebBundleManifest.livekitWorker)))
      (at("livekit-client.umd.js").role, at("livekit-client.umd.js").worker) shouldBe ((BundleFile.Script, None))
      at("licenses/livekit-client.txt").role shouldBe BundleFile.Asset
      manifest.workers shouldBe Seq(BundleWorker("livekit-e2ee", base + livekit + "livekit-client.e2ee.worker.js", wasm = false))
      BundlePolicy.worker(manifest, "livekit-e2ee") shouldBe "default-src 'none'; script-src 'self'; connect-src 'self'"
      BundlePolicy.headers(manifest, base + livekit + "livekit-client.e2ee.worker.js").toMap
        .get("Content-Security-Policy") shouldBe Some(BundlePolicy.worker(manifest, "livekit-e2ee"))
      manifest.pageWasm shouldBe false
      manifest.check(out) shouldBe empty

      val plain = Files.createTempDirectory("livekit-unsealed").toFile
      put(plain, "index.html", "<!doctype html><html><body></body></html>")
      put(plain, livekit + "livekit-client.e2ee.worker.js", "worker")
      WebBundleManifest.write(plain)
      BundleManifest.read(plain).workers shouldBe
        Seq(BundleWorker("livekit-e2ee", livekit + "livekit-client.e2ee.worker.js", wasm = false))
    }
    "not be a name an app's worker may take" in {
      an[IllegalArgumentException] should be thrownBy WebWorker("livekit-e2ee")
    }
  }

  "A frame host" should {
    val shell = WebBundleManifest.frameShell
    val strict = "default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline' https:; " +
      "img-src data: blob: https:; media-src data: blob: https:; font-src data: https:; base-uri 'none'; " +
      "form-action 'none'; frame-ancestors 'self'; sandbox allow-scripts allow-popups allow-popups-to-escape-sandbox allow-downloads"

    "be listed as the frame, and answered with a policy of its own, never the page's" in {
      val listed = guestManifest.file(guestBase + shell).getOrElse(fail("the frame host is not listed"))
      (listed.role, listed.worker, listed.contentType) shouldBe ((BundleFile.Frame, None, "text/html; charset=utf-8"))
      BundlePolicy.frame() shouldBe strict
      val headers = BundlePolicy.headers(guestManifest, "/" + guestBase + shell + "#3f2a").toMap
      headers shouldBe BundlePolicy.frameHeaders().toMap
      headers("Content-Security-Policy") shouldBe strict
      headers("Content-Security-Policy") should not be BundlePolicy.page(guestManifest)
      headers("Cache-Control") shouldBe BundlePolicy.revalidate
      headers("Referrer-Policy") shouldBe "no-referrer"
      headers("X-Content-Type-Options") shouldBe "nosniff"
      headers.keySet should not contain "Cross-Origin-Embedder-Policy"
      // as a WebView loads it, each source a document of its own (0.1.94)
      BundlePolicy.headers(guestManifest, "/" + guestBase + shell + "?s=3#3f2a").toMap shouldBe headers
      BundlePolicy.headers(guestManifest, guestBase + shell + "?v=1&s=12#3f2a").toMap shouldBe headers
    }
    "say, in an isolated page, that it may be embedded there" in {
      val isolated = BundlePolicy.headers(guestManifest, guestBase + shell, BundlePolicyOptions(isolated = true)).toMap
      isolated.get("Cross-Origin-Embedder-Policy") shouldBe Some("require-corp")
      isolated.get("Cross-Origin-Resource-Policy") shouldBe Some("same-origin")
    }
    "take the server's sources and directives in place of its own, never its scripts, its sandbox or its default" in {
      val options = FramePolicyOptions(connectSources = Seq("https://api.example.com"), imgSources = Seq("data:"),
        ancestors = Seq("https://app.example.com"), extra = Seq("form-action" -> "https://example.com"))
      BundlePolicy.frame(options) shouldBe "default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline' https:; " +
        "img-src data:; media-src data: blob: https:; font-src data: https:; connect-src https://api.example.com; " +
        "base-uri 'none'; frame-ancestors https://app.example.com; " +
        "sandbox allow-scripts allow-popups allow-popups-to-escape-sandbox allow-downloads; form-action https://example.com"
      BundlePolicy.frameHeaders(BundlePolicyOptions(frame = options)).toMap.apply("Content-Security-Policy") shouldBe
        BundlePolicy.frame(options)
      an[IllegalArgumentException] should be thrownBy FramePolicyOptions(sandbox = Seq("allow-scripts", "allow-same-origin"))
      an[IllegalArgumentException] should be thrownBy FramePolicyOptions(sandbox = Seq("allow-scripts", "allow-top-navigation"))
      an[IllegalArgumentException] should be thrownBy FramePolicyOptions(sandbox = Seq("allow-popups"))
      an[IllegalArgumentException] should be thrownBy FramePolicyOptions(extra = Seq("script-src" -> "'self'"))
      an[IllegalArgumentException] should be thrownBy FramePolicyOptions(extra = Seq("sandbox" -> "allow-same-origin"))
      an[IllegalArgumentException] should be thrownBy FramePolicyOptions(connectSources = Seq("'unsafe-eval'"))
    }
    "leave the page's own policy as it was" in {
      BundlePolicy.page(guestManifest, BundlePolicyOptions(frame = FramePolicyOptions(imgSources = Seq("data:")))) shouldBe
        BundlePolicy.page(guestManifest)
    }
  }
}

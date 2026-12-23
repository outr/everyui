package everyui.webcheck

import com.sun.net.httpserver.{HttpExchange, HttpServer}
import everyui.seo.{BundleManifest, BundlePolicy, BundlePolicyOptions}
import rapid.*

import java.net.InetSocketAddress
import java.nio.file.{Files, Paths}

/** Web workers and WebAssembly in a real (headless, muted) Chrome: the worker page (webcheck/worker-page), sealed as
  * an app's bundle is, with its two workers ("adder", its .wasm started through a stand-in for wasm-bindgen's
  * no-modules glue, and "plain", which instantiates it itself), served at http://127.0.0.1:<port> with the headers its
  * manifest gives (`BundlePolicy.headers`, cross-origin isolated): the page's Content-Security-Policy, each worker's
  * own, `application/wasm`. First the bundle on disk is held to its manifest (`BundleManifest.check`); then the page
  * asks each worker a round trip through `Worker.ask` and says how each went: the module's `add`, the order the
  * worker loaded in, a megabyte moved there and back, a failure and a throw failing their asks, two asks at once, an
  * ask after `close`, a worker that is not there, and a WebView's own HTML (a blob with a nonce'd script) shown through
  * the frame host under the page's `script-src 'self'`, and one framed view given three sources in a row, each a
  * document of its own that says it is ready and is shown; and pdf.js's .wasm, copied in with the frame host, are held
  * to be its worker's, not the page's. Any policy the page breaks fails it. Exits 1 where a check fails.
  *
  *   WorkerCheck <page dir> [--chrome <binary>]
  */
object WorkerCheck extends RapidApp {
  private val usage = "usage: WorkerCheck <page dir> [--chrome <binary>]"

  override def run(args: List[String]): Task[Unit] = {
    val chrome = args.dropWhile(_ != "--chrome").drop(1).headOption.getOrElse(DevTools.defaultChrome)
    val dir = Paths.get(args.headOption.getOrElse(sys.error(usage))).toAbsolutePath
    val manifest = BundleManifest.read(dir.toFile)
    val options = BundlePolicyOptions(isolated = true)
    var failed = List.empty[String]
    def check(what: String, ok: Boolean): Unit = {
      println((if (ok) "[workers] ok " else "[workers] FAILED ") + what)
      System.out.flush()
      if (!ok) failed :+= what
    }
    // Voidcraft's real MLS library, where the build was given it (VOIDCRAFT_MLS_WEB): the page's "mls" worker, and its
    // round trip asked for (`?mls`); else skipped, and said so
    val mls = manifest.worker("mls").exists(_.wasm)
    println(if (mls) "[workers] with Voidcraft's MLS library: a group, a Welcome and a message each way through its worker"
      else "[workers] skipped: the round trip through Voidcraft's real MLS library (VOIDCRAFT_MLS_WEB not set)")
    val differs = manifest.check(dir.toFile)
    check("the bundle on disk is the one its manifest lists" + differs.map("\n    " + _).mkString, differs.isEmpty)
    // pdf.js compiles its image decoders in its own worker, so they are that worker's and the page asks no WebAssembly
    check("pdf.js's .wasm are its worker's, with WebAssembly in its policy and none in the page's",
      manifest.worker("pdfjs").exists(_.wasm) && !manifest.pageWasm &&
        BundlePolicy.worker(manifest, "pdfjs", options).contains("'wasm-unsafe-eval'") &&
        !BundlePolicy.page(manifest, options).contains("wasm-unsafe-eval"))

    val site = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0)
    site.createContext("/", (x: HttpExchange) => try {
      val asked = x.getRequestURI.getPath.stripPrefix("/")
      val path = if (asked.isEmpty) manifest.page else asked
      val file = dir.resolve(path).normalize()
      if (file.startsWith(dir) && Files.isRegularFile(file) && manifest.file(path).isDefined) {
        val bytes = Files.readAllBytes(file)
        val headers = if (path == manifest.page) BundlePolicy.pageHeaders(manifest, options)
          else BundlePolicy.headers(manifest, path, options)
        headers.foreach { case (name, value) => x.getResponseHeaders.set(name, value) }
        x.sendResponseHeaders(200, bytes.length.toLong)
        x.getResponseBody.write(bytes)
      }
      else x.sendResponseHeaders(404, -1)
    } catch { case _: java.io.IOException => () } finally x.close())
    site.start()
    val origin = "http://127.0.0.1:" + site.getAddress.getPort.toString

    val all = DevTools.around(chrome) { b =>
      for {
        _ <- b.navigate(origin + (if (mls) "/?mls" else "/"))
        _ <- DevTools.until(Task(b.lines.toArray.map(_.toString)), 60.0)(_.exists(_.contains("[worker-page] done")))
        _ = {
          val lines = b.lines.toArray.map(_.toString).toList
          val said = lines.filter(_.startsWith("[worker-page] "))
          said.filter(l => l.startsWith("[worker-page] ok ") || l.startsWith("[worker-page] FAILED ")).foreach { l =>
            val rest = l.stripPrefix("[worker-page] ")
            check(rest.dropWhile(_ != ' ').trim, rest.startsWith("ok "))
          }
          val oks = said.count(_.startsWith("[worker-page] ok "))
          // isolation, eight for each worker, the one not there, the frame host, and three sources in a row through it;
          // and where the bundle has Voidcraft's MLS library, its five (MlsRound.checks)
          val expected = 22 + (if (mls) 5 else 0)
          check(s"the page said each of its checks ($oks of $expected ok)", oks == expected)
          check("the page said it was done", said.contains("[worker-page] done"))
          check("no policy broken (" + said.filter(_.contains(" csp ")).mkString("; ") + ")",
            !said.exists(_.startsWith("[worker-page] csp ")))
          check("no error in the page", !lines.exists(_.contains("[uncaught]")))
        }
      } yield ()
    }
    all.guarantee(Task(site.stop(0))).map { _ =>
      println(if (failed.isEmpty) "[workers] all passed" else "[workers] failed: " + failed.size)
      if (failed.nonEmpty) sys.exit(1)
    }
  }
}

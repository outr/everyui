package everyui.seo

/** The Content-Security-Policy and the other headers a server answers a web bundle's files with, from its manifest
  * (`BundleManifest`): pure functions of the manifest and the server's own additions (`BundlePolicyOptions`). Nothing
  * anywhere may evaluate code from text (no `'unsafe-eval'`); scripts and workers come from the page's own origin, the
  * page's inline scripts are allowed by their hashes alone, and `'wasm-unsafe-eval'` (compiling WebAssembly) only where
  * the bundle runs some: in a worker that starts a .wasm, and in the page only where the app itself is built as
  * WebAssembly.
  *
  * A worker's policy is its own: a dedicated worker started from a script of the page's origin is held to the policy
  * of that script's response, not the page's, so its script (everyui-workers/<name>/worker.js) must be served with
  * `worker`'s. Its glue, its Scala.js and its .wasm need only their types (`text/javascript`; `application/wasm`, which
  * `WebAssembly.instantiateStreaming` insists on) and `nosniff`. `headers` gives each its own, for a host to set on
  * every file it serves from the bundle:
  *
  * {{{
  *   val manifest = BundleManifest.read(bundleDir)
  *   BundlePolicy.headers(manifest, request.path).foreach((name, value) => response.setHeader(name, value))
  *   // the page as an app route answers it (/settings, /c/123):
  *   BundlePolicy.pageHeaders(manifest)
  * }}}
  *
  * For a typical bundle (main.js, a worker "crypto" with a .wasm, no inline script):
  *
  * {{{
  *   page:   script-src 'self'; worker-src 'self'; style-src 'self' 'unsafe-inline'; object-src 'none'; base-uri 'self'
  *   crypto: default-src 'none'; script-src 'self' 'wasm-unsafe-eval'; connect-src 'self'
  * }}}
  */
object BundlePolicy {
  val ContentSecurityPolicy: String = "Content-Security-Policy"

  /** The headers that make a page cross-origin isolated (`BundlePolicyOptions.isolated`). */
  val isolation: Seq[(String, String)] =
    Seq("Cross-Origin-Opener-Policy" -> "same-origin", "Cross-Origin-Embedder-Policy" -> "require-corp")

  /** `Cache-Control` for a file a host may keep for good, and for one it must ask again about. */
  val immutable: String = "public, max-age=31536000, immutable"
  val revalidate: String = "no-cache"

  /** The page's policy. */
  def page(manifest: BundleManifest, options: BundlePolicyOptions = BundlePolicyOptions()): String = {
    val scripts = Seq("'self'") ++ manifest.inlineScripts.map(h => s"'$h'") ++
      (if (manifest.pageWasm) Seq("'wasm-unsafe-eval'") else Nil) ++ options.scriptSources
    write(Seq("script-src" -> scripts, "worker-src" -> ("'self'" +: options.workerSources),
      "style-src" -> options.styleSources, "object-src" -> Seq("'none'"), "base-uri" -> Seq("'self'")), options.extra)
  }

  /** The policy of the worker of `name`, for its script's response. */
  def worker(manifest: BundleManifest, name: String, options: BundlePolicyOptions = BundlePolicyOptions()): String = {
    val worker = manifest.worker(name).getOrElse(throw new IllegalArgumentException(s"the bundle has no worker $name"))
    write(Seq("default-src" -> Seq("'none'"),
      "script-src" -> (Seq("'self'") ++ (if (worker.wasm) Seq("'wasm-unsafe-eval'") else Nil)),
      "connect-src" -> options.workerConnectSources), Nil)
  }

  /** The headers to answer `path` (a request's, with or without its leading `/` and query) with, where it is one of
    * the bundle's files: its `Content-Type`, `X-Content-Type-Options: nosniff` and `Cache-Control` (`immutable` or
    * `revalidate`), and the page's policy for the page, a worker's for its script. Where `isolated`, the page has
    * `isolation`, a worker's script `Cross-Origin-Embedder-Policy: require-corp` (a worker of an isolated page must say
    * so itself), and every other file `Cross-Origin-Resource-Policy: same-origin`. Empty for a path not in the bundle.
    * The host still says how it encodes a file (`Content-Encoding`, `Vary: Accept-Encoding`). */
  def headers(manifest: BundleManifest, path: String,
              options: BundlePolicyOptions = BundlePolicyOptions()): Seq[(String, String)] = manifest.file(path) match {
    case None => Nil
    case Some(f) =>
      val common = Seq("Content-Type" -> f.contentType, "X-Content-Type-Options" -> "nosniff",
        "Cache-Control" -> (if (f.immutable) immutable else revalidate))
      val own = f.role match {
        case BundleFile.Page => (ContentSecurityPolicy -> page(manifest, options)) +: (if (options.isolated) isolation else Nil)
        case BundleFile.Worker if f.worker.exists(w => manifest.worker(w).isDefined) =>
          (ContentSecurityPolicy -> worker(manifest, f.worker.get, options)) +:
            (if (options.isolated) Seq("Cross-Origin-Embedder-Policy" -> "require-corp") else Nil)
        case _ => if (options.isolated) Seq("Cross-Origin-Resource-Policy" -> "same-origin") else Nil
      }
      common ++ own
  }

  /** The page's headers wherever it is answered, an app route's (`/settings`) as well as its own path's: never cached
    * for good, whatever its manifest says. */
  def pageHeaders(manifest: BundleManifest, options: BundlePolicyOptions = BundlePolicyOptions()): Seq[(String, String)] =
    headers(manifest, manifest.page, options).map {
      case ("Cache-Control", _) => "Cache-Control" -> revalidate
      case other => other
    }

  private def write(directives: Seq[(String, Seq[String])], extra: Seq[(String, String)]): String =
    (directives.filter(_._2.nonEmpty).map { case (d, sources) => d + " " + sources.distinct.mkString(" ") } ++
      extra.map { case (d, v) => (d + " " + v).trim }).mkString("; ")
}

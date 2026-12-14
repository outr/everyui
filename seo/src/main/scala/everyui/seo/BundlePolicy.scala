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
  *
  * pdf.js (a PdfView's) is a worker too, `pdfjs` in the manifest: its pdf.worker.min.mjs compiles its image decoders
  * (jbig2.wasm, openjpeg.wasm, qcms_bg.wasm) in itself, so it has `'wasm-unsafe-eval'` and the page does not. Where its
  * worker cannot start, pdf.js runs the worker's code in the page instead, where the decoders, refused, fall back to
  * their JavaScript (slower; the page still needs no WebAssembly).
  *
  * A frame the page makes of its own text, a `blob:` or `data:` address or a `srcdoc`, is held to the page's policy as
  * well as its own, as a browser has it inherit the policy of the document that made it: under `script-src 'self'` a
  * WebView whose HTML is the app's (sandboxed, with its own `<meta>` policy and a nonce'd script) has its script
  * refused, whatever its own policy allows, and `'unsafe-inline'` in the page, the only source that would let it
  * through, is ignored once the page has an inline script's hash. The way out is a frame the page did not make: the
  * frame host (everyui-frame/frame.html, a guest's file in the bundle, role `frame`), which `headers` answers with
  * `frame`'s policy, never the page's, and which a WebView shows its HTML through where the app sets
  * `WebView.frameHost` (CONSUMING.md, "A WebView's own HTML under the page's policy"). (0.1.93)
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

  /** The frame host's policy (everyui-frame/frame.html): a document in an origin of its own (`sandbox`, whatever frames
    * it), framed by the app's page alone, its scripts inline and the HTML it is given the app's, which that HTML's own
    * `<meta>` policy narrows; nothing loaded from anywhere but what `options` allow. */
  def frame(options: FramePolicyOptions = FramePolicyOptions()): String = {
    val own = Seq("default-src" -> Seq("'none'"), "script-src" -> Seq("'unsafe-inline'"),
      "style-src" -> options.styleSources, "img-src" -> options.imgSources, "media-src" -> options.mediaSources,
      "font-src" -> options.fontSources, "connect-src" -> options.connectSources, "base-uri" -> Seq("'none'"),
      "form-action" -> Seq("'none'"), "frame-ancestors" -> options.ancestors)
    val named = options.extra.map(_._1.trim.toLowerCase).toSet
    write(own.filterNot(d => named(d._1)) :+ ("sandbox" -> options.sandbox), options.extra)
  }

  /** The headers to answer the frame host's page with, in the bundle (`headers` gives them its path) or at a route of
    * the server's own: HTML, `nosniff`, never cached for good (its policy is in its headers, which a cache would keep
    * with it), no referrer, `frame`'s policy, and where `isolated` what a frame of an isolated page must say itself. */
  def frameHeaders(options: BundlePolicyOptions = BundlePolicyOptions()): Seq[(String, String)] =
    Seq("Content-Type" -> "text/html; charset=utf-8", "X-Content-Type-Options" -> "nosniff",
      "Cache-Control" -> revalidate, "Referrer-Policy" -> "no-referrer", ContentSecurityPolicy -> frame(options.frame)) ++
      (if (options.isolated) Seq("Cross-Origin-Embedder-Policy" -> "require-corp",
        "Cross-Origin-Resource-Policy" -> "same-origin") else Nil)

  /** The headers to answer `path` (a request's, with or without its leading `/` and query) with, where it is one of
    * the bundle's files: its `Content-Type`, `X-Content-Type-Options: nosniff` and `Cache-Control` (`immutable` or
    * `revalidate`), and the page's policy for the page, a worker's for its script (pdf.js's among them), the frame host's
    * page `frameHeaders`. Where `isolated`, the page has `isolation`, a worker's script
    * `Cross-Origin-Embedder-Policy: require-corp` (a worker of an isolated page must say so itself), and every other
    * file `Cross-Origin-Resource-Policy: same-origin`. Empty for a path not in the bundle. The host still says
    * how it encodes a file (`Content-Encoding`, `Vary: Accept-Encoding`). */
  def headers(manifest: BundleManifest, path: String,
              options: BundlePolicyOptions = BundlePolicyOptions()): Seq[(String, String)] = manifest.file(path) match {
    case None => Nil
    case Some(f) if f.role == BundleFile.Frame => frameHeaders(options)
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

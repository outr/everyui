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
  *
  * A page whose every script, worker and WebAssembly module must be a file the manifest lists, for a verifier to check,
  * is held to `strictPage` instead (`BundlePolicyOptions.strict`, or reported beside today's policy first): nothing
  * inline, no `blob:` worker, no `'unsafe-inline'` style, and Trusted Types required of every script sink.
  * (CONSUMING.md, "A strict policy".) (0.1.97)
  */
object BundlePolicy {
  val ContentSecurityPolicy: String = "Content-Security-Policy"
  /** A policy the browser reports breaches of and holds nothing to (`StrictPolicyOptions.reportOnly`). (0.1.97) */
  val ContentSecurityPolicyReportOnly: String = "Content-Security-Policy-Report-Only"
  /** The header naming where a policy's `report-to` group posts (`StrictPolicyOptions.reportTo`). (0.1.97) */
  val ReportingEndpoints: String = "Reporting-Endpoints"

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

  /** The page's strict policy (`StrictPolicyOptions`): its scripts and workers from its own origin alone (and the
    * origins `strict` adds), its inline scripts by their hashes only where the page still has some (a page `WebStrict`
    * wrote has none), `'wasm-unsafe-eval'` only where the app itself is built as WebAssembly, no `blob:` or `data:`
    * worker, styles from files and constructed sheets (`'self'`, no `'unsafe-inline'`), its fetches and sockets to its
    * own origin, its own `blob:` and `data:` addresses and the origins `strict` names, no plugin, its base and forms
    * its own, framed by nobody, and every string a script sink is handed passed through a Trusted Types policy:
    * EveryUI's two (`StrictPolicyOptions.policies`) and the app's. For a typical bundle:
    *
    * {{{
    *   script-src 'self'; worker-src 'self'; style-src 'self'; connect-src 'self' blob: data:; object-src 'none';
    *   base-uri 'self'; form-action 'self'; frame-ancestors 'none'; require-trusted-types-for 'script';
    *   trusted-types everyui default
    * }}}
    *
    * `strict.extra` replaces a directive of the same name (`connect-src`, `style-src`), never the scripts', the
    * workers' or Trusted Types'. A directive whose sources are none is written `'none'`, never left out, as a directive
    * left out allows everything. (0.1.97) */
  def strictPage(manifest: BundleManifest, strict: StrictPolicyOptions = StrictPolicyOptions()): String = {
    def orNone(sources: Seq[String]): Seq[String] = if (sources.isEmpty) Seq("'none'") else sources
    val scripts = Seq("'self'") ++ manifest.inlineScripts.map(h => s"'$h'") ++
      (if (manifest.pageWasm) Seq("'wasm-unsafe-eval'") else Nil) ++ strict.scriptSources
    val reports = strict.reportTo.toSeq.flatMap(to => Seq("report-uri" -> Seq(to), "report-to" -> Seq(strict.reportGroup)))
    val own = Seq("script-src" -> scripts, "worker-src" -> ("'self'" +: strict.workerSources),
      "style-src" -> orNone(strict.styleSources), "connect-src" -> (Seq("'self'", "blob:", "data:") ++ strict.connectSources),
      "object-src" -> Seq("'none'"), "base-uri" -> Seq("'self'"), "form-action" -> orNone(strict.formActions),
      "frame-ancestors" -> orNone(strict.frameAncestors), "require-trusted-types-for" -> Seq("'script'"),
      "trusted-types" -> (StrictPolicyOptions.policies ++ strict.trustedTypes)) ++ reports
    val named = strict.extra.map(_._1.trim.toLowerCase).toSet
    write(own.filterNot(d => named(d._1)), strict.extra)
  }

  /** The page's policies as its headers, by `options.strict`: `page`'s as `Content-Security-Policy` where it is None
    * (as before 0.1.97); `strictPage`'s in its place where it is set; and where it is `reportOnly`, `page`'s still,
    * with `strictPage`'s as `Content-Security-Policy-Report-Only` beside it. Where strict has an address to report to
    * (`reportTo`), the `Reporting-Endpoints` header naming its group comes after. (0.1.97) */
  def pagePolicies(manifest: BundleManifest, options: BundlePolicyOptions = BundlePolicyOptions()): Seq[(String, String)] =
    options.strict match {
      case None => Seq(ContentSecurityPolicy -> page(manifest, options))
      case Some(strict) =>
        val policies =
          if (strict.reportOnly) Seq(ContentSecurityPolicy -> page(manifest, options),
            ContentSecurityPolicyReportOnly -> strictPage(manifest, strict))
          else Seq(ContentSecurityPolicy -> strictPage(manifest, strict))
        policies ++ strict.reportTo.map(to => ReportingEndpoints -> (strict.reportGroup + "=\"" + to + "\""))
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
    * `revalidate`), and the page's policies for the page (`pagePolicies`: strict where `options.strict` says), a
    * worker's for its script (pdf.js's among them), the frame host's page `frameHeaders`. Where `isolated`, the page
    * has `isolation`, a worker's script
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
        case BundleFile.Page => pagePolicies(manifest, options) ++ (if (options.isolated) isolation else Nil)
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

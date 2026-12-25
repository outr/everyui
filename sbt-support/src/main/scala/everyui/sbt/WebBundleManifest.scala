package everyui.sbt

import java.io.File
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.Files
import java.security.MessageDigest
import java.util.Base64

/** The bundle's manifest, `bundle-manifest.json` beside index.html: every file a host serves from the bundle (all
  * but the manifest itself and the Brotli and gzip copies `precompress` writes beside a file, which decode to it),
  * each with its SHA-256, so what a browser loads can be checked against what was built, and a server can state a
  * Content-Security-Policy that names the page's inline scripts by their hashes (everyui-seo's `BundleManifest` reads
  * it, `BundlePolicy` writes the policy). `WebBundle.seal` writes it last, before compressing; a bundle not sealed can
  * be given one with `write(out)`.
  *
  * {{{
  *   {
  *     "format": 1,
  *     "version": "<the sealed bundle's version, or the fingerprint's first twelve>",
  *     "fingerprint": "<hex SHA-256 of the listing: each file's path, a space and its hex SHA-256, a line each, in order>",
  *     "page": "index.html",
  *     "inlineScripts": ["sha256-<base64>", …],
  *     "workers": [{ "name": "crypto", "script": "a/<hash>/everyui-workers/crypto/worker.js", "wasm": true }],
  *     "files": [
  *       { "path": "index.html", "size": 1234, "sha256": "<hex>", "integrity": "sha256-<base64>",
  *         "type": "text/html; charset=utf-8", "role": "page", "immutable": false },
  *       { "path": "a/<hash>/everyui-workers/crypto/voidcraft_mls_bg.wasm", …, "type": "application/wasm",
  *         "role": "wasm", "worker": "crypto", "immutable": true },
  *       …
  *     ]
  *   }
  * }}}
  *
  * A file's `role` is `page` (index.html), `service-worker` (sw.js), `worker` (a worker's own script), `worker-script`
  * (a worker's other scripts: its glue, its Scala.js), `wasm` (a WebAssembly module, the page's or a worker's),
  * `script` (any other script: main.js, the loader, a guest's), `frame` (the frame host's page, `frameShell`, answered
  * with a frame's own policy) or `asset`. pdf.js's worker (everyui-pdfjs/<version>/pdf.worker.min.mjs) is listed as the
  * worker `pdfjs`, with its image decoders (wasm/) as its files: they are compiled in that worker, never in the page,
  * so they ask WebAssembly of its policy and not the page's. LiveKit's encryption worker
  * (everyui-livekit/<version>/livekit-client.e2ee.worker.js) is listed as the worker `livekit-e2ee` (0.1.99).
  * `inlineScripts` are the hashes of the page's inline scripts (a `<script>` with no `src`, not a JSON data block), as
  * a policy's `script-src` names them. The paths are sorted, `/` between their parts, with no leading `/`. */
object WebBundleManifest {
  val fileName: String = "bundle-manifest.json"
  val format: Int = 1

  /** Writes `out/bundle-manifest.json` for the bundle in `out`; `immutable` are the paths (a directory's ending in
    * `/`) a host may cache for good, as `web-assets.json` lists them, and `version` the bundle's. The service worker
    * (`WebApp.write`'s sw.js, where there is one) is first told the files (`WebApp.list`, 0.1.120). Answers the
    * fingerprint. */
  def write(out: File, immutable: Seq[String] = Nil, version: Option[String] = None): String = {
    WebApp.list(out, immutable.filter(_.endsWith("/")), Seq(fileName))
    val (text, fingerprint) = json(out, immutable, version)
    Files.write(new File(out, fileName).toPath, text.getBytes(UTF_8))
    fingerprint
  }

  /** The manifest of the bundle in `out`, as its JSON text, and its fingerprint. */
  def json(out: File, immutable: Seq[String] = Nil, version: Option[String] = None): (String, String) = {
    val all = walk(out, "")
    val present = all.map(_._1).toSet
    val files = all.filterNot { case (path, _) =>
      path == fileName || Seq(".br", ".gz").exists(s => path.endsWith(s) && present(path.stripSuffix(s)))
    }.sortBy(_._1)
    val entries = files.map { case (path, f) =>
      val bytes = Files.readAllBytes(f.toPath)
      val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
      val worker = workerOf(path)
      val role = roleOf(path, worker)
      (path, bytes.length.toLong, hex(digest), "sha256-" + Base64.getEncoder.encodeToString(digest), role, worker,
        immutable.exists(i => path == i || (i.endsWith("/") && path.startsWith(i))))
    }
    val listing = entries.map(e => e._1 + " " + e._3 + "\n").mkString
    val fingerprint = hex(MessageDigest.getInstance("SHA-256").digest(listing.getBytes(UTF_8)))
    val page = new File(out, "index.html")
    val inline = if (page.isFile) inlineScripts(new String(Files.readAllBytes(page.toPath), UTF_8)) else Nil
    val workers = entries.collect { case (path, _, _, _, "worker", Some(name), _) =>
      val wasm = entries.exists(e => e._6.contains(name) && e._5 == "wasm")
      s"""    { "name": ${quote(name)}, "script": ${quote(path)}, "wasm": $wasm }"""
    }
    val listed = entries.map { case (path, size, sha, integrity, role, worker, cached) =>
      s"""    { "path": ${quote(path)}, "size": $size, "sha256": "$sha", "integrity": "$integrity", """ +
        s""""type": ${quote(contentType(path))}, "role": "$role", """ + worker.fold("")(w => s""""worker": ${quote(w)}, """) +
        s""""immutable": $cached }"""
    }
    def list(items: Seq[String]): String = if (items.isEmpty) "[]" else items.mkString("[\n", ",\n", "\n  ]")
    val text = s"""{
  "format": $format,
  "version": ${quote(version.getOrElse(fingerprint.take(12)))},
  "fingerprint": "$fingerprint",
  "page": "index.html",
  "inlineScripts": ${if (inline.isEmpty) "[]" else inline.map(quote).mkString("[", ", ", "]")},
  "workers": ${list(workers)},
  "files": ${list(listed)}
}
"""
    (text, fingerprint)
  }

  /** The CSP hash (`sha256-<base64>`) of each inline script in `html`: a `<script>` with no `src`, whose type is not a
    * data block's (JSON), its text exactly as written. */
  def inlineScripts(html: String): Seq[String] = """(?is)<script\b([^>]*)>(.*?)</script\s*>""".r.findAllMatchIn(html).toSeq
    .filter { m =>
      val attributes = m.group(1)
      !"""(?i)\ssrc\s*=""".r.findFirstIn(attributes).isDefined &&
        !"""(?i)\stype\s*=\s*["']?[^"'\s>]*json""".r.findFirstIn(attributes).isDefined && m.group(2).nonEmpty
    }
    .map(m => "sha256-" + Base64.getEncoder.encodeToString(MessageDigest.getInstance("SHA-256").digest(m.group(2).getBytes(UTF_8))))
    .distinct

  /** The `Content-Type` a host serves `path` with, by its extension. */
  def contentType(path: String): String = path.substring(path.lastIndexOf('.') + 1).toLowerCase match {
    case "html" | "htm" => "text/html; charset=utf-8"
    case "js" | "mjs" => "text/javascript; charset=utf-8"
    case "wasm" => "application/wasm"
    case "json" | "arb" | "map" => "application/json"
    case "webmanifest" => "application/manifest+json"
    case "css" => "text/css; charset=utf-8"
    case "txt" => "text/plain; charset=utf-8"
    case "xml" => "application/xml"
    case "svg" => "image/svg+xml"
    case "png" => "image/png"
    case "jpg" | "jpeg" => "image/jpeg"
    case "gif" => "image/gif"
    case "webp" => "image/webp"
    case "avif" => "image/avif"
    case "ico" => "image/x-icon"
    case "woff2" => "font/woff2"
    case "woff" => "font/woff"
    case "ttf" => "font/ttf"
    case "otf" => "font/otf"
    case "pdf" => "application/pdf"
    case "mp3" => "audio/mpeg"
    case "mp4" => "video/mp4"
    case _ => "application/octet-stream"
  }

  /** The worker pdf.js's files are listed under: its own worker script and its image decoders. */
  val pdfjsWorker: String = "pdfjs"

  /** The worker LiveKit's end-to-end encryption worker is listed as (everyui-livekit/<version>/
    * livekit-client.e2ee.worker.js, which a call encrypted end to end starts by its address): its own script, a classic
    * one that loads nothing else. (0.1.99) */
  val livekitWorker: String = "livekit-e2ee"

  /** The frame host's page (everyui-web's, a guest's file), which a WebView's own HTML is shown through
    * (`WebView.frameHost`), listed with the role `frame` so a host answers it with the frame's own policy. */
  val frameShell: String = "everyui-frame/frame.html"

  // a worker's directory, sealed (a/<hash>/everyui-workers/<name>/…) or not
  private val workerPath = ("""^(?:""" + WebBundle.assets + """/[^/]+/)?""" + WebWorker.directory + """/([^/]+)/(.+)$""").r

  // pdf.js's worker (everyui-web's PdfView, everyui-pdfjs/<version>/): pdf.worker.min.mjs, a module worker the page
  // starts, and wasm/, its image decoders (jbig2.wasm, openjpeg.wasm, qcms_bg.wasm, and the JavaScript each falls
  // back to), which pdf.js 6 fetches and compiles inside that worker alone: pdf.min.mjs, in the page, compiles no
  // WebAssembly. Listed as a worker's, they give the worker 'wasm-unsafe-eval' and not the page.
  private val pdfjsPath = ("""^(?:""" + WebBundle.assets + """/[^/]+/)?everyui-pdfjs/[^/]+/(pdf\.worker\.min\.mjs|wasm/.+)$""").r

  // LiveKit's encryption worker (everyui-web's calls, everyui-livekit/<version>/), a classic worker the page starts by its
  // address, so a strict page (no blob: worker) still encrypts its calls
  private val livekitPath = ("""^(?:""" + WebBundle.assets + """/[^/]+/)?everyui-livekit/[^/]+/livekit-client\.e2ee\.worker\.js$""").r

  private val framePath = ("""^(?:""" + WebBundle.assets + """/[^/]+/)?""" + java.util.regex.Pattern.quote(frameShell) + "$").r

  private def workerOf(path: String): Option[String] = workerFile(path).map(_._1)

  // the worker a path is in, and whether it is that worker's own script
  private def workerFile(path: String): Option[(String, Boolean)] = path match {
    case workerPath(name, rest) => Some(name -> (rest == WebWorker.script))
    case pdfjsPath(rest) => Some(pdfjsWorker -> (rest == "pdf.worker.min.mjs"))
    case livekitPath() => Some(livekitWorker -> true)
    case _ => None
  }

  private def roleOf(path: String, worker: Option[String]): String = {
    val name = path.substring(path.lastIndexOf('/') + 1)
    val ext = name.substring(name.lastIndexOf('.') + 1).toLowerCase
    if (path == "index.html") "page"
    else if (path == "sw.js") "service-worker"
    else if (ext == "wasm") "wasm"
    else if (workerFile(path).exists(_._2)) "worker"
    else if (framePath.matches(path)) "frame"
    else if (worker.isDefined && (ext == "js" || ext == "mjs")) "worker-script"
    else if (ext == "js" || ext == "mjs") "script"
    else "asset"
  }

  private def hex(bytes: Array[Byte]): String = bytes.map(b => f"${b & 0xff}%02x").mkString

  private def quote(s: String): String = {
    val b = new StringBuilder("\"")
    s.foreach {
      case '"' => b.append("\\\"")
      case '\\' => b.append("\\\\")
      case c if c < ' ' => b.append(f"\\u${c.toInt}%04x")
      case c => b.append(c)
    }
    b.append('"').toString
  }

  private def walk(dir: File, path: String): Seq[(String, File)] =
    Option(dir.listFiles()).toSeq.flatten.flatMap { f =>
      val p = if (path.isEmpty) f.getName else path + "/" + f.getName
      if (f.isDirectory) walk(f, p) else Seq(p -> f)
    }
}

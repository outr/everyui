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
  * `script` (any other script: main.js, the loader, a guest's) or `asset`. `inlineScripts` are the hashes of the page's
  * inline scripts (a `<script>` with no `src`, not a JSON data block), as a policy's `script-src` names them. The paths
  * are sorted, `/` between their parts, with no leading `/`. */
object WebBundleManifest {
  val fileName: String = "bundle-manifest.json"
  val format: Int = 1

  /** Writes `out/bundle-manifest.json` for the bundle in `out`; `immutable` are the paths (a directory's ending in
    * `/`) a host may cache for good, as `web-assets.json` lists them, and `version` the bundle's. Answers the
    * fingerprint. */
  def write(out: File, immutable: Seq[String] = Nil, version: Option[String] = None): String = {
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

  // a worker's directory, sealed (a/<hash>/everyui-workers/<name>/…) or not
  private val workerPath = ("""^(?:""" + WebBundle.assets + """/[^/]+/)?""" + WebWorker.directory + """/([^/]+)/(.+)$""").r

  private def workerOf(path: String): Option[String] = workerFile(path).map(_._1)

  // the worker a path is in and its path in the worker's directory
  private def workerFile(path: String): Option[(String, String)] = path match {
    case workerPath(name, rest) => Some(name -> rest)
    case _ => None
  }

  private def roleOf(path: String, worker: Option[String]): String = {
    val name = path.substring(path.lastIndexOf('/') + 1)
    val ext = name.substring(name.lastIndexOf('.') + 1).toLowerCase
    if (path == "index.html") "page"
    else if (path == "sw.js") "service-worker"
    else if (ext == "wasm") "wasm"
    else if (workerFile(path).exists(_._2 == WebWorker.script)) "worker"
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

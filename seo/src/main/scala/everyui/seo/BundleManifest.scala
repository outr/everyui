package everyui.seo

import java.io.File
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.Files
import java.security.MessageDigest
import java.util.Base64

/** A web bundle's manifest, `bundle-manifest.json`, as sbt-everyui writes it beside the page (its `WebBundle.seal`,
  * or `WebBundleManifest.write` for a bundle not sealed): every file a host serves from the bundle with its SHA-256,
  * type and role, the page's inline scripts by their hashes, and its workers. A server that serves the bundle reads it
  * once (`read`) and answers each file with what `BundlePolicy.headers` says, the page with its
  * Content-Security-Policy; `check` holds the bundle on disk to it. The `fingerprint` names the whole build: the hex
  * SHA-256 of `listing`, each file's path, a space and its hex SHA-256, a line each, in the order of `files`, which
  * anyone with the files can work out again. */
case class BundleManifest(format: Int, version: String, fingerprint: String, page: String, inlineScripts: Seq[String],
                          workers: Seq[BundleWorker], files: Seq[BundleFile]) {
  private lazy val byPath: Map[String, BundleFile] = files.map(f => f.path -> f).toMap

  /** The file a request's `path` names (`/a/…/main.js?v=…` as well as `a/…/main.js`), if it is one of the bundle's. */
  def file(path: String): Option[BundleFile] = byPath.get(BundleManifest.normal(path))

  /** The worker of `name`. */
  def worker(name: String): Option[BundleWorker] = workers.find(_.name == name)

  /** Whether the page itself runs WebAssembly (an app built as `WebTarget.Wasm` or `Both`): a .wasm of no worker. A
    * worker's .wasm is not the page's, pdf.js's image decoders among them (listed as the worker `pdfjs`'s since 0.1.93,
    * as pdf.js compiles them in its worker). */
  def pageWasm: Boolean = files.exists(f => f.role == BundleFile.Wasm && f.worker.isEmpty)

  /** What `fingerprint` is the SHA-256 of. */
  def listing: String = files.map(f => f.path + " " + f.sha256 + "\n").mkString

  /** What in `dir` differs from this manifest: a file missing, one of another size or hash, or a listing whose hash is
    * not the fingerprint. Empty where the bundle on disk is the one listed. */
  def check(dir: File): Seq[String] = {
    val listed = if (BundleManifest.sha256Hex(listing.getBytes(UTF_8)) == fingerprint) Nil
      else Seq("the listing's SHA-256 is not the fingerprint " + fingerprint)
    listed ++ files.flatMap { f =>
      val on = new File(dir, f.path)
      if (!on.isFile) Seq(f.path + " is missing")
      else {
        val bytes = Files.readAllBytes(on.toPath)
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        Seq(
          if (bytes.length.toLong != f.size) Some(s"${f.path} is ${bytes.length} bytes, not ${f.size}") else None,
          if (BundleManifest.hex(digest) != f.sha256) Some(s"${f.path}'s SHA-256 is not ${f.sha256}") else None,
          if ("sha256-" + Base64.getEncoder.encodeToString(digest) != f.integrity) Some(s"${f.path}'s integrity is not ${f.integrity}")
          else None
        ).flatten
      }
    }
  }
}

object BundleManifest {
  /** The manifest's name beside the page. */
  val fileName: String = "bundle-manifest.json"

  /** The manifest in `bundle` (the bundle's directory), or the manifest file itself. */
  def read(bundle: File): BundleManifest = {
    val file = if (bundle.isDirectory) new File(bundle, fileName) else bundle
    parse(new String(Files.readAllBytes(file.toPath), UTF_8))
  }

  /** The manifest from its JSON text. */
  def parse(json: String): BundleManifest = {
    val root = obj(BundleJson.parse(json), "the manifest")
    BundleManifest(
      format = num(root, "format").toInt,
      version = text(root, "version"),
      fingerprint = text(root, "fingerprint"),
      page = root.get("page").map(_.toString).getOrElse("index.html"),
      inlineScripts = list(root, "inlineScripts").map(_.toString),
      workers = list(root, "workers").map { w =>
        val o = obj(w, "a worker")
        BundleWorker(text(o, "name"), text(o, "script"), flag(o, "wasm"))
      },
      files = list(root, "files").map { f =>
        val o = obj(f, "a file")
        BundleFile(text(o, "path"), num(o, "size").toLong, text(o, "sha256"), text(o, "integrity"), text(o, "type"),
          text(o, "role"), o.get("worker").collect { case s: String => s }, flag(o, "immutable"))
      }
    )
  }

  /** `path` as the manifest lists one: no query or fragment, no leading `/`. */
  def normal(path: String): String = path.takeWhile(c => c != '?' && c != '#').dropWhile(_ == '/')

  private[seo] def sha256Hex(bytes: Array[Byte]): String = hex(MessageDigest.getInstance("SHA-256").digest(bytes))

  private[seo] def hex(bytes: Array[Byte]): String = bytes.map(b => f"${b & 0xff}%02x").mkString

  private def obj(v: Any, what: String): Map[String, Any] = v match {
    case m: Map[?, ?] => m.asInstanceOf[Map[String, Any]]
    case _ => throw new IllegalArgumentException(s"$what is not an object")
  }

  private def text(o: Map[String, Any], key: String): String = o.get(key) match {
    case Some(s: String) => s
    case _ => throw new IllegalArgumentException(s"the manifest's $key is not a string")
  }

  private def num(o: Map[String, Any], key: String): Double = o.get(key) match {
    case Some(d: Double) => d
    case _ => throw new IllegalArgumentException(s"the manifest's $key is not a number")
  }

  private def flag(o: Map[String, Any], key: String): Boolean = o.get(key) match {
    case Some(b: Boolean) => b
    case _ => false
  }

  private def list(o: Map[String, Any], key: String): Vector[Any] = o.get(key) match {
    case Some(v: Vector[?]) => v
    case None => Vector.empty
    case _ => throw new IllegalArgumentException(s"the manifest's $key is not a list")
  }
}

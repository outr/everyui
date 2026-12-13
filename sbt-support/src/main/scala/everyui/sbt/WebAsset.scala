package everyui.sbt

import java.io.File
import java.nio.file.{Files, StandardCopyOption}

/** A file the web bundle ships that Scala.js does not write: a WebAssembly module, its JavaScript glue, data. `path`
  * is where it goes, relative and with `/` between its parts. From the app's build:
  *
  * {{{
  *   everyuiWebAssets += WebAsset(baseDirectory.value / "mls" / "voidcraft_mls_bg.wasm", "mls/voidcraft_mls_bg.wasm")
  *   // in the bundle task, once the scripts are written:
  *   WebAsset.writeTo(everyuiWebAssets.value, out)
  * }}}
  *
  * The page finds one through everyui-web's `WebAssets.url(path)`. In a bundle `WebBundle.seal` seals, it moves with
  * its directory under `a/<hash>/`, a name that changes whenever any file of the bundle does, so it is cached for good
  * and a reload never pairs a new page with an old copy; `precompress` writes its Brotli and gzip copies (a .wasm, .js,
  * .json or any other text), and the bundle's manifest (`WebBundleManifest`) lists it with its hash and type
  * (`application/wasm` for a .wasm). A worker's own files are WebAssets too (`WebWorker`), their paths relative to the
  * worker's directory. */
case class WebAsset(file: File, path: String) {
  require(WebAsset.relative(path), s"a web asset's path is relative, with no empty, '.' or '..' part: $path")
}

object WebAsset {
  /** Whether `path` is a plain relative path: parts between `/`, none empty, `.` or `..`, and no `\`. */
  def relative(path: String): Boolean =
    path.nonEmpty && !path.contains('\\') && path.split("/", -1).forall(p => p.nonEmpty && p != "." && p != "..")

  /** Copies each of `assets` to its path in `out`, which must be under a directory (`mls/x.wasm`, never `x.wasm`): a
    * file at the top of a bundle is one `WebBundle.seal` revalidates, never fingerprints. Not under `a/` (the sealed
    * bundle's own) nor `everyui-workers/` (`WebWorkerFiles`'). Answers the files written. */
  def writeTo(assets: Seq[WebAsset], out: File): Seq[File] = {
    val twice = assets.groupBy(_.path).collect { case (p, same) if same.size > 1 => p }
    if (twice.nonEmpty) sys.error("two web assets at the same path: " + twice.toSeq.sorted.mkString(", "))
    assets.map { a =>
      val top = a.path.takeWhile(_ != '/')
      if (!a.path.contains('/')) sys.error(s"the web asset ${a.path} is at the top of the bundle, where it would never " +
        "be fingerprinted: give it a directory (assets/" + a.path + ")")
      if (top == WebBundle.assets || top == WebWorker.directory)
        sys.error(s"the web asset ${a.path} is under $top/, which the bundle keeps for its own")
      if (!a.file.isFile) sys.error(s"the web asset ${a.path}'s file ${a.file} is not there")
      val target = new File(out, a.path)
      target.getParentFile.mkdirs()
      Files.copy(a.file.toPath, target.toPath, StandardCopyOption.REPLACE_EXISTING)
      target
    }
  }
}

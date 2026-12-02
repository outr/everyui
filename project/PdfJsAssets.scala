import sbt.*
import sbt.io.IO

/** pdf.js's files for everyui-web (everyui.media.PdfView), made as hls.js's are (HlsAssets): Mozilla's `pdfjs-dist`
  * npm package (Apache-2.0) fetched once from the registry, checked against the integrity npm publishes for it, and
  * unpacked.
  *
  * What comes out is everyui-web's resources under `everyui-pdfjs/<version>/`: pdf.js's display layer and its worker
  * (ES modules), a module of EveryUI's own that loads the first and says so (`load.mjs`), and what pdf.js asks for only
  * as a document needs it: the CMaps of CJK fonts, the standard fonts' data, its WebAssembly image decoders and colour
  * profile, with every licence. sbt-everyui's `everyuiWebGuests` copies them out next to the page, where the web's
  * PdfView loads the module by `<script type="module" src>` the first time a PDF is opened (everyui.render.PdfJs), so
  * a page that shows none loads none of it, a Content-Security-Policy of `script-src 'self'` holds, and nothing comes
  * from a CDN. */
object PdfJsAssets {
  import MonacoAssets.Npm

  val pdfjs: Npm = Npm("pdfjs-dist", "6.5.438",
    "sha512-vg8Pw1x+AFKy4AMDvhuWl5cOYV8d698UoEANoFFhc79hqXDnZQqnOXoxw3HG907WHOg1JYOvLhP756boddFxpA==")

  /** Where the root sits in the resources. */
  def root: String = "everyui-pdfjs/" + pdfjs.version

  // what is taken of the package, beside its two modules: directories pdf.js reads from as a document needs them
  private val trees = List("cmaps", "standard_fonts", "wasm", "iccs")

  /** The resources, written under `out`: every file, for a resource generator. */
  def generate(log: String => Unit, out: File): Seq[File] = {
    val base = out / root
    val stamp = out.getParentFile / (root.replace('/', '-') + ".staged")
    if (!stamp.exists || IO.read(stamp) != pdfjs.integrity + " 2") {
      IO.delete(base)
      val tgz = MonacoAssets.fetch(log, pdfjs)
      MonacoAssets.unpack(tgz, base, "package/build/pdf.min.mjs", "pdf.min.mjs")
      MonacoAssets.unpack(tgz, base, "package/build/pdf.worker.min.mjs", "pdf.worker.min.mjs")
      MonacoAssets.unpack(tgz, base, "package/LICENSE", "licenses/pdf.js.txt")
      trees.foreach(t => MonacoAssets.unpack(tgz, base, "package/" + t + "/", t + "/"))
      (base / "wasm" * "quickjs*").get().foreach(IO.delete)   // (scripting in forms: not run)
      List("pdf.min.mjs", "pdf.worker.min.mjs").foreach(name => strip(base / name))
      IO.write(base / "load.mjs", "// pdf.js put where EveryUI's PdfView finds it (everyui.render.PdfJs)\n" +
        "import * as pdfjs from \"./pdf.min.mjs\";\nwindow.everyuiPdfjs = pdfjs;\n")
      IO.write(stamp, pdfjs.integrity + " 2")
      log(s"PdfJsAssets: pdf.js ${pdfjs.version} staged in $base")
    }
    (base ** "*").get().filter(_.isFile)
  }

  // its source map is not shipped, so its comment goes
  private def strip(script: File): Unit =
    IO.write(script, IO.read(script).replaceAll("(?m)^//# sourceMappingURL=.*$", ""))
}

package everyui.render

import org.scalajs.dom

import scala.scalajs.js

/** pdf.js in the page, for a PdfView (PdfAccess): loaded as a module by `<script type="module" src>` from the files
  * served next to the page, once, the first PDF opened, and never before, so a page that shows none pays nothing for
  * it. The files come in everyui-web (`everyui-pdfjs/<version>/`, project/PdfJsAssets.scala), which sbt-everyui's
  * `everyuiWebGuests` copies out beside the page; pdf.js's worker, its fonts' data, its CMaps and its image decoders
  * are read from there too, as a document needs them.
  *
  * {{{
  *   PdfJs.root = "/static/everyui-pdfjs/" + PdfJs.version   // served somewhere else
  * }}} */
object PdfJs {
  /** The version of pdf.js bundled (project/PdfJsAssets.scala). */
  val version: String = "6.5.438"

  /** Where its files are: relative to the page's base, or a whole address. */
  var root: String = "everyui-pdfjs/" + version

  /** pdf.js's module, once it has loaded. */
  def lib: js.Dynamic = dom.window.asInstanceOf[js.Dynamic].everyuiPdfjs

  /** `f` with whether pdf.js is in the page: at once where it is, else once it has loaded or failed to. */
  def load(f: Boolean => Unit): Unit = script.load { ok =>
    if (ok) lib.GlobalWorkerOptions.workerSrc = file("pdf.worker.min.mjs")
    f(ok)
  }

  /** A directory of its files, as pdf.js takes one (ending in `/`). */
  def directory(name: String): String = file(name) + "/"

  private val script = new PageScript("pdf", () => !js.isUndefined(lib), () => file("load.mjs"), module = true)

  private def file(name: String): String = PageScript.file(root, name)
}

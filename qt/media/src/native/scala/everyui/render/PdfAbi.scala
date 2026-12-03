package everyui.render

import scala.scalanative.unsafe.*
import scala.scalanative.unsigned.*

/** everyui-qt-media's PDFs in the Qt layer's C ABI (everyui.h; everyui_qt_pdf.cpp) in Scala's own types. Scala Native's
  * edition, over the generated externs (`PdfLib`), which the binary answers itself (everyui_qt_pdf_load.cpp) and hands
  * on to the PDFs' library once it is open (`PdfLibrary`); the JVM's (media/src/jvm) has the same calls over FFM. */
object PdfAbi {
  /** Whether the PDFs' library is open: opened by the first call to ask, once. */
  def available: Boolean = PdfLibrary.loaded
  /** A PDF opened from `bytes`, its number; 0 where it is not, `status(0)` 1 damaged, 2 locked by a password. */
  def eui_pdf_open(bytes: Array[Byte], status: Array[Int]): Long =
    PdfLib.eui_pdf_open(if (bytes.isEmpty) null else bytes.at(0), bytes.length.toCSize, status.at(0))
  def eui_pdf_pages(doc: Long): Int = PdfLib.eui_pdf_pages(doc)
  def eui_pdf_page_size(doc: Long, page: Int, out: Array[Double]): Int = PdfLib.eui_pdf_page_size(doc, page, out.at(0))
  def eui_pdf_render(doc: Long, page: Int, scale: Double, name: String): Long =
    Zone.acquire { implicit z => PdfLib.eui_pdf_render(doc, page, scale, toCString(name)) }
  def eui_pdf_release(name: String): Unit = Zone.acquire { implicit z => PdfLib.eui_pdf_release(toCString(name)) }
  def eui_pdf_words(doc: Long, page: Int): String = {
    val p = PdfLib.eui_pdf_words(doc, page)
    if (p == null) ""
    else {
      val s = fromCString(p)
      everyui.qt.Lib.eui_free_str(p)
      s
    }
  }
  def eui_pdf_close(doc: Long): Unit = PdfLib.eui_pdf_close(doc)
}

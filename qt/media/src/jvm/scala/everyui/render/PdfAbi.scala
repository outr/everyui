package everyui.render

import everyui.qt.{Frame, QtLibrary}

import java.lang.foreign.{MemorySegment, ValueLayout}

/** everyui-qt-media's PDFs in the Qt layer's C ABI (everyui.h; everyui_qt_pdf.cpp) in Scala's own types. The JVM's
  * edition, over the generated FFM bindings (`PdfLib`, in libeveryui_qt_pdf.so, a library apart from the players' so a
  * machine without Qt PDF still loads them): loaded by the first PdfView that needs it (`available`); Scala Native's
  * (media/src/native) has the same calls over its externs. */
object PdfAbi {
  /** Whether the PDFs' library loads: tried once, and said once on the log where it does not (a PdfView then says it
    * has no renderer). */
  lazy val available: Boolean =
    try {
      QtLibrary.lookup("everyui_qt_pdf")
      true
    } catch {
      case e: IllegalStateException =>
        Platform.log("the PDFs' library did not load (Qt PDF installed?): PDFs have no renderer: " +
          String.valueOf(Option(e.getCause).getOrElse(e).getMessage))
        false
    }
  /** A PDF opened from `bytes`, its number; 0 where it is not, `status(0)` 1 damaged, 2 locked by a password. */
  def eui_pdf_open(bytes: Array[Byte], status: Array[Int]): Long = Frame { f =>
    val s = f.allocate(4L)
    val id = PdfLib.eui_pdf_open(f.bytes(bytes, bytes.length), bytes.length.toLong, s)
    status(0) = s.get(ValueLayout.JAVA_INT, 0L)
    id
  }
  def eui_pdf_pages(doc: Long): Int = PdfLib.eui_pdf_pages(doc)
  def eui_pdf_page_size(doc: Long, page: Int, out: Array[Double]): Int = Frame { f =>
    val o = f.allocate(16L)
    val n = PdfLib.eui_pdf_page_size(doc, page, o)
    MemorySegment.copy(o, ValueLayout.JAVA_DOUBLE, 0L, out, 0, 2)
    n
  }
  def eui_pdf_render(doc: Long, page: Int, scale: Double, name: String): Long =
    Frame(f => PdfLib.eui_pdf_render(doc, page, scale, f.str(name)))
  def eui_pdf_release(name: String): Unit = Frame(f => PdfLib.eui_pdf_release(f.str(name)))
  def eui_pdf_words(doc: Long, page: Int): String = {
    val p = PdfLib.eui_pdf_words(doc, page)
    if (p.address() == 0L) ""
    else {
      val s = Frame.string(p)
      everyui.qt.Lib.eui_free_str(p)
      s
    }
  }
  def eui_pdf_close(doc: Long): Unit = PdfLib.eui_pdf_close(doc)
}

package everyui.render

import everyui.media.{PdfDocument, PdfProblem}
import everyui.qt.{Host, Ids}

/** PDFs over Qt PDF (everyui_qt_pdf.cpp, libeveryui_qt_pdf.so), found by name (`PdfAccess`): a document opened from
  * its bytes, its pages drawn on Qt PDF's own threads into the layer's pictures (`QtPdfDocument`), each request
  * answered as it is drawn. Its library is loaded by the first view that asks (`loads`); where it does not load (no Qt
  * PDF on the machine) a PdfView says it has no renderer, and the players are untouched. */
class QtPdfDocs extends QtPdf {
  def loads(): Boolean = PdfAbi.available

  def open(bytes: Array[Byte], done: Either[PdfProblem, PdfDocument] => Unit): Unit = {
    QtPdfDocs.listen()
    val status = new Array[Int](1)
    val id = PdfAbi.eui_pdf_open(bytes, status)
    if (id == 0L) done(Left(if (status(0) == 2) PdfProblem.Encrypted else PdfProblem.Damaged("Qt PDF could not load it")))
    else done(Right(new QtPdfDocument(id)))
  }
}

object QtPdfDocs {
  private var listening = false
  private val waiting = scala.collection.mutable.LongMap.empty[Option[String] => Unit]

  /** `done` told of request `request` once its page is drawn (the picture's name) or not (None). */
  def await(request: Long, done: Option[String] => Unit): Unit = waiting(request) = done

  private def listen(): Unit = if (!listening) {
    listening = true
    Host.onWindow(Ids.PdfDrawn, (request, drawn, name) =>
      waiting.remove(request.toLong).foreach(f => f(if (drawn != 0.0) Some(name) else None)))
  }
}

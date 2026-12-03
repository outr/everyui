package everyui.render

import everyui.media.{PdfDocument, PdfProblem}

/** Qt PDF's renderer, where the build has it (everyui-qt-media's `QtPdfDocs`, which links Qt PDF): a PDF opened from
  * its bytes. Found by name (`PdfAccess`), as the players are (`QtMedia`), and its library (libeveryui_qt_pdf.so) loaded
  * by name as the first PdfView needs it. */
trait QtPdf extends everyui.qt.Instantiable {
  /** Whether its library loads (Qt PDF is on the machine): tried once, by the first PdfView that needs it. */
  def loads(): Boolean

  def open(bytes: Array[Byte], done: Either[PdfProblem, PdfDocument] => Unit): Unit
}

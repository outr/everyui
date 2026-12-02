package everyui.render

import everyui.media.{PdfDocument, PdfProblem}

/** Qt PDF's renderer, where the build has it (everyui-qt-media's `QtPdfDocs`, which links Qt PDF): a PDF opened from
  * its bytes. Found by name (`PdfAccess`), as the players are (`QtMedia`). */
trait QtPdf extends everyui.qt.Instantiable {
  def open(bytes: Array[Byte], done: Either[PdfProblem, PdfDocument] => Unit): Unit
}

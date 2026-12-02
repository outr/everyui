package everyui.render

import everyui.media.{PdfDocument, PdfProblem, PdfSource}
import everyui.tvos.{uiPdfAvailable, uiPdfOpen}

/** PDFs on an Apple TV (everyui.media.PdfView): PDFKit, which the tvOS SDK has (`TvPdfDocument`), where the system has
  * it (weakly linked); else none, and the view says so. A source that is not bytes is not read here (a television has
  * no files of the person's, and the view is given bytes), so it says it cannot be read; nothing opens a PDF in
  * another app or saves one. */
object PdfAccess {
  def renders(): Boolean = uiPdfAvailable()

  def opensFiles(): Boolean = false

  def read(source: PdfSource, done: Either[String, Array[Byte]] => Unit): Unit = source match {
    case PdfSource.Bytes(b) => done(Right(b))
    case _ => done(Left("Only a PDF's bytes are read on this platform"))
  }

  def open(bytes: Array[Byte], done: Either[PdfProblem, PdfDocument] => Unit): Unit = {
    val id = uiPdfOpen(bytes)
    if (id == -2) done(Left(PdfProblem.Encrypted))
    else if (id <= 0) done(Left(PdfProblem.Damaged("PDFKit could not open it")))
    else done(Right(new TvPdfDocument(id)))
  }
}

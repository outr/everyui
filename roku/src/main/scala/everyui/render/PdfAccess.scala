package everyui.render

import everyui.media.{PdfDocument, PdfProblem, PdfSource}

/** PDFs (everyui.media.PdfView): a Roku has nothing that draws one, so the view says it cannot be shown here, and offers
  * nothing else (no other app to open it in, nowhere to save it). */
object PdfAccess {
  def renders(): Boolean = false

  def opensFiles(): Boolean = false

  def read(source: PdfSource, done: Either[String, Array[Byte]] => Unit): Unit = done(Left("No PDFs on this platform"))

  def open(bytes: Array[Byte], done: Either[PdfProblem, PdfDocument] => Unit): Unit = done(Left(PdfProblem.NoRenderer))
}

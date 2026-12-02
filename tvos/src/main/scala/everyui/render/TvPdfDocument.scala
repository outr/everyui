package everyui.render

import everyui.media.{PdfDocument, PdfWord}
import everyui.tvos.{uiPdfClose, uiPdfPageHeight, uiPdfPageWidth, uiPdfPages, uiPdfRelease, uiPdfRender, uiPdfWords}

/** A PDF PDFKit has open (PdfAccess): a page drawn as a PNG file of the app's own, its `file:` address held until
  * `release`; a page's words with their boxes, as PDFKit reads them. */
class TvPdfDocument(id: Int) extends PdfDocument {
  private var held: List[String] = Nil
  private var closed = false

  val pageCount: Int = uiPdfPages(id)

  def pageSize(index: Int): (Double, Double) = (uiPdfPageWidth(id, index), uiPdfPageHeight(id, index))

  def render(index: Int, scale: Double, done: Option[String] => Unit): Unit =
    if (closed) done(None)
    else {
      val address = uiPdfRender(id, index, scale)
      if (address.isEmpty) done(None)
      else {
        held = address :: held
        done(Some(address))
      }
    }

  def release(address: String): Unit = if (held.contains(address)) {
    held = held.filter(_ != address)
    uiPdfRelease(address)
  }

  def readsWords: Boolean = true

  def words(index: Int, done: List[PdfWord] => Unit): Unit =
    if (closed) done(Nil)
    else done(uiPdfWords(id, index).split("\n").toList.filter(_.nonEmpty).flatMap { line =>
      val p = line.split("\t")
      if (p.length < 5) Nil else List(PdfWord(p(0), p(1).toDouble, p(2).toDouble, p(3).toDouble, p(4).toDouble))
    })

  def close(): Unit = if (!closed) {
    closed = true
    held.foreach(a => uiPdfRelease(a))
    held = Nil
    uiPdfClose(id)
  }
}

package everyui.render

import everyui.media.{PdfDocument, PdfWord}

/** A PDF Qt PDF has open (`QtPdfDocs`): a page drawn is a picture of the layer's own, named `everyui-pdf:<doc>/<n>`,
  * which a picture node shows from the layer's pictures (`Pictures`), and let go with `release`. Qt PDF reads every
  * page's words with their boxes. */
class QtPdfDocument(id: Long) extends PdfDocument {
  private var made = 0
  private var held: Set[String] = Set.empty
  private var closed = false

  val pageCount: Int = MediaAbi.eui_pdf_pages(id)

  def pageSize(index: Int): (Double, Double) = {
    val out = new Array[Double](2)
    if (MediaAbi.eui_pdf_page_size(id, index, out) != 0) (612.0, 792.0) else (out(0), out(1))
  }

  def render(index: Int, scale: Double, done: Option[String] => Unit): Unit = if (closed) done(None) else {
    made += 1
    val name = QtPdfDocument.scheme + id.toString + "/" + made.toString
    val request = MediaAbi.eui_pdf_render(id, index, scale, name)
    if (request == 0L) done(None)
    else QtPdfDocs.await(request, drawn => {
      if (drawn.nonEmpty && !closed) held += name
      else if (drawn.nonEmpty) MediaAbi.eui_pdf_release(name)
      done(if (closed) None else drawn)
    })
  }

  def release(address: String): Unit = if (held.contains(address)) {
    held -= address
    MediaAbi.eui_pdf_release(address)
  }

  def readsWords: Boolean = true

  def words(index: Int, done: List[PdfWord] => Unit): Unit = done(
    if (closed) Nil
    else MediaAbi.eui_pdf_words(id, index).split('\n').toList.filter(_.nonEmpty).flatMap { line =>
      val p = line.split('\t')
      if (p.length < 5) None
      else Some(PdfWord(p(0), p(1).toDouble, p(2).toDouble, p(3).toDouble, p(4).toDouble))
    })

  def close(): Unit = if (!closed) {
    closed = true
    held.foreach(MediaAbi.eui_pdf_release)
    held = Set.empty
    MediaAbi.eui_pdf_close(id)
  }
}

object QtPdfDocument {
  /** The start of a page's picture's name, which `Pictures` finds among the layer's own. */
  val scheme: String = "everyui-pdf:"
}

package everyui.media

/** A PDF a platform's renderer has open (`everyui.render.PdfAccess.open`): its pages' sizes, each page drawn as a
  * picture, and the words on it where the renderer reads them. Every call answers on the thread that draws. */
trait PdfDocument {
  /** How many pages it has. */
  def pageCount: Int

  /** Page `index`'s size in points (1/72 inch), as it is shown (its rotation applied). */
  def pageSize(index: Int): (Double, Double)

  /** Page `index` drawn `scale` pixels to a point, as a picture's address (`ImageView`), held until `release`; None
    * where it could not be drawn. */
  def render(index: Int, scale: Double, done: Option[String] => Unit): Unit

  /** Done with a picture `render` gave. */
  def release(address: String): Unit

  /** Whether the renderer reads a page's words (a selection, a copy): not Android's PdfRenderer before Android 15. */
  def readsWords: Boolean

  /** Page `index`'s words in reading order; empty where the renderer reads none. */
  def words(index: Int, done: List[PdfWord] => Unit): Unit

  /** Done with the document, and every picture it gave. */
  def close(): Unit
}

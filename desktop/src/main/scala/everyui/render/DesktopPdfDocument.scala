package everyui.render

import everyui.media.{PdfDocument, PdfWord}
import org.apache.pdfbox.pdmodel.PDDocument

import java.util.concurrent.{ExecutorService, Executors}

/** A PDF PDFBox has open (PdfAccess): read on a thread of its own (PDFBox is not to be used from two at once), a page
  * drawn to a picture (`Png`, held in memory as a source, `FileAccess.source`) and let go with `release`; a
  * page's words read by PDFBox's text stripper with each letter's place, put together at the spaces. */
class DesktopPdfDocument(doc: PDDocument, worker: ExecutorService) extends PdfDocument {
  private val renderer = new org.apache.pdfbox.rendering.PDFRenderer(doc)
  private var held: Set[String] = Set.empty
  @volatile private var closed = false

  val pageCount: Int = doc.getNumberOfPages

  private val sizes: Vector[(Double, Double)] = Vector.tabulate(pageCount) { i =>
    val page = doc.getPage(i)
    val box = page.getCropBox
    val turned = page.getRotation % 180 != 0
    if (turned) (box.getHeight.toDouble, box.getWidth.toDouble) else (box.getWidth.toDouble, box.getHeight.toDouble)
  }

  def pageSize(index: Int): (Double, Double) = sizes(index)

  def render(index: Int, scale: Double, done: Option[String] => Unit): Unit = work(done) { () =>
    val image = renderer.renderImage(index, scale.toFloat)
    val out = new java.io.ByteArrayOutputStream()
    javax.imageio.ImageIO.write(image, "png", out)
    out.toByteArray
  } { png =>
    val address = FileAccess.source(png, "image/png", inMemory = true)
    held += address
    Some(address)
  }

  def release(address: String): Unit = if (held.contains(address)) {
    held -= address
    FileAccess.release(address)
  }

  def readsWords: Boolean = true

  def words(index: Int, done: List[PdfWord] => Unit): Unit = work[List[PdfWord], List[PdfWord]](o => done(o.getOrElse(Nil))) {
    () => DesktopPdfWords.of(doc, index)
  }(Some(_))

  def close(): Unit = if (!closed) {
    closed = true
    held.foreach(FileAccess.release)
    held = Set.empty
    worker.execute(() => try doc.close() catch { case _: Throwable => () })
    worker.shutdown()
  }

  // `f` on the document's thread, what it made taken on the one that draws
  private def work[A, B](done: Option[B] => Unit)(f: () => A)(take: A => Option[B]): Unit =
    if (closed) done(None)
    else worker.execute(() => {
      val made = if (closed) None else try Some(f()) catch { case _: Throwable => None }
      Platform.later(() => done(if (closed) None else made.flatMap(take)))
    })
}

object DesktopPdfDocument {
  /** A document's own thread, a daemon, so an app ends with one open. */
  def worker(): ExecutorService = Executors.newSingleThreadExecutor { r =>
    val t = new Thread(r, "everyui-pdf")
    t.setDaemon(true)
    t
  }
}

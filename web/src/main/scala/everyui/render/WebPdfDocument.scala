package everyui.render

import everyui.media.{PdfDocument, PdfWord}
import org.scalajs.dom

import scala.scalajs.js

/** A PDF pdf.js has open (PdfAccess): a page drawn into a canvas of its own and handed on as a picture's object URL
  * (a PNG), let go with `release`; a page's words read from its text content (the text layer's), each run split at its
  * spaces, its box in points from the page's top left. */
class WebPdfDocument(doc: js.Dynamic, pages: Vector[js.Dynamic]) extends PdfDocument {
  private var held: Set[String] = Set.empty
  private var closed = false

  val pageCount: Int = pages.length

  private val sizes: Vector[(Double, Double)] = pages.map { p =>
    val v = p.getViewport(js.Dynamic.literal(scale = 1.0))
    (v.width.asInstanceOf[Double], v.height.asInstanceOf[Double])
  }

  def pageSize(index: Int): (Double, Double) = sizes(index)

  def render(index: Int, scale: Double, done: Option[String] => Unit): Unit = if (closed) done(None) else {
    val page = pages(index)
    val viewport = page.getViewport(js.Dynamic.literal(scale = scale))
    val canvas = dom.document.createElement("canvas").asInstanceOf[dom.html.Canvas]
    canvas.width = math.max(1, math.floor(viewport.width.asInstanceOf[Double]).toInt)
    canvas.height = math.max(1, math.floor(viewport.height.asInstanceOf[Double]).toInt)
    val context = canvas.getContext("2d")
    page.render(js.Dynamic.literal(canvasContext = context, canvas = canvas, viewport = viewport))
      .promise.asInstanceOf[js.Promise[Any]].`then`[Unit]((_: Any) => {
        canvas.asInstanceOf[js.Dynamic].toBlob((blob: dom.Blob) => {
          canvas.width = 0
          canvas.height = 0
          if (blob == null || closed) done(None)
          else {
            val address = dom.URL.createObjectURL(blob)
            held += address
            done(Some(address))
          }
        }, "image/png")
        ()
      }, js.defined((_: Any) => done(None)): js.UndefOr[js.Function1[Any, Unit]])
  }

  def release(address: String): Unit = if (held.contains(address)) {
    held -= address
    dom.URL.revokeObjectURL(address)
  }

  def readsWords: Boolean = true

  def words(index: Int, done: List[PdfWord] => Unit): Unit = if (closed) done(Nil) else {
    val page = pages(index)
    val viewport = page.getViewport(js.Dynamic.literal(scale = 1.0))
    page.getTextContent().asInstanceOf[js.Promise[js.Dynamic]].`then`[Unit]((content: js.Dynamic) => {
      val items = content.items.asInstanceOf[js.Array[js.Dynamic]]
      val out = List.newBuilder[PdfWord]
      items.foreach { item =>
        val text = item.str.asInstanceOf[js.UndefOr[String]].getOrElse("")
        if (text.trim.nonEmpty) {
          val t = PdfJs.lib.Util.transform(viewport.transform, item.transform).asInstanceOf[js.Array[Double]]
          val height = math.max(1.0, math.hypot(t(2), t(3)))
          val width = item.width.asInstanceOf[Double]
          val left = t(4)
          val top = t(5) - height
          // the run's words, each its share of the run's width by its letters
          val perChar = if (text.isEmpty) 0.0 else width / text.length
          var i = 0
          while (i < text.length) {
            while (i < text.length && text.charAt(i).isWhitespace) i += 1
            val start = i
            while (i < text.length && !text.charAt(i).isWhitespace) i += 1
            if (i > start) out += PdfWord(text.substring(start, i), left + start * perChar, top, (i - start) * perChar, height)
          }
        }
      }
      done(out.result())
    }, js.defined((_: Any) => done(Nil)): js.UndefOr[js.Function1[Any, Unit]])
  }

  def close(): Unit = if (!closed) {
    closed = true
    held.foreach(a => dom.URL.revokeObjectURL(a))
    held = Set.empty
    doc.destroy()
  }
}

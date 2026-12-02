package everyui.media

import everyui.Color
import everyui.component.{Container, ImageView}

/** One page of a PdfView: white until it is drawn, then its picture at the pixels asked for (`draw`), and the selected
  * words marked over it. A picture is let go once a sharper one has taken its place, or once the page is out of sight
  * (`letGo`). */
private[media] class PdfPageSlot(val index: Int) extends Container {
  private val picture = new ImageView
  private val marks = new Container
  private var shown: Option[String] = None
  private var drawn = 0.0
  private var asked = 0.0

  backgroundColor @= Color.White
  picture.sizedByPicture @= false
  picture.size.width := size.width()
  picture.size.height := size.height()
  marks.size.width := size.width()
  marks.size.height := size.height()
  children ++= List(picture, marks)

  /** Drawn at `pixels` to a point, unless it is or is being already. */
  def draw(doc: PdfDocument, pixels: Double): Unit = if (math.abs(pixels - drawn) > 0.01 && math.abs(pixels - asked) > 0.01) {
    asked = pixels
    doc.render(index, pixels, {
      case Some(address) if asked == pixels =>
        everyui.image.Image(address).map { loaded =>
          if (asked == pixels) {
            picture.image @= loaded
            shown.foreach(doc.release)
            shown = Some(address)
            drawn = pixels
          } else doc.release(address)
        }.startUnit()
      case Some(address) => doc.release(address)
      case None => asked = 0.0
    })
  }

  /** Its picture let go: white again until drawn. */
  def letGo(doc: Option[PdfDocument]): Unit = if (shown.nonEmpty || asked != 0.0) {
    picture.image @= everyui.image.Image.empty
    shown.foreach(a => doc.foreach(_.release(a)))
    shown = None
    drawn = 0.0
    asked = 0.0
  }

  /** The words `inside` marked as selected, `scale` units to a point. */
  def mark(inside: List[PdfWord], scale: Double): Unit =
    marks.children @= inside.map { w =>
      val m = new Container
      m.backgroundColor @= PdfView.selectionColour
      m.position.left @= w.left * scale
      m.position.top @= w.top * scale
      m.size.width @= w.width * scale
      m.size.height @= w.height * scale
      m
    }.toVector
}

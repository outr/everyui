package everyui.render

import android.content.Context
import android.graphics.{Canvas, Paint}
import android.widget.TextView

/** A TextView that can draw an edge round its letters (TextView.textOutline): the words drawn twice, as a stroke in
  * the edge's colour and then filled in their own, so the edge is outside every letter rather than eating into it.
  * Android's text has a shadow and no outline; this is the outline. */
final class OutlinedText(context: Context) extends TextView(context) with DrawnGround {
  private var stroke = 0f
  private var edge = 0
  // the colour is swapped for the stroke's while it is drawn, and a TextView redraws itself whenever its colour is
  // set: that is held off for the one frame
  private var drawing = false

  /** An edge `width` pixels wide each side in `colour`, or none for a width of 0. */
  def outline(width: Float, colour: Int): Unit = {
    stroke = width
    edge = colour
    // a TextView clips what it draws to its own box, widened only for a shadow: an edge reaching past the first and
    // last letters was cut off there. A shadow as wide as the edge, and clear, widens the box without drawing a thing
    if (getShadowColor == 0 || getShadowRadius <= 0f) setShadowLayer(if (width > 0f) width + 1f else 0f, 0f, 0f, 0)
    invalidate()
  }

  override def invalidate(): Unit = if (!drawing) super.invalidate()

  /** What its drawing is to `Overlap`: words, over an edge or a shadow of their own where it draws one, on its ground
    * where it paints one. */
  private[render] def kind: Int =
    Overlap.text(grounded, stroke > 0f, getShadowRadius > 0f && android.graphics.Color.alpha(getShadowColor) != 0, blurred)

  /** Whether its drawing overlaps itself (`Overlap`): a TextView says it does wherever it holds spans, and Android then
    * fades it, seen through, in a layer of its own size, stretched to the scaled root's pixels and soft. Words on their
    * own, a code span's wash under them included, are faded a draw at a time instead. */
  override def hasOverlappingRendering(): Boolean = Overlap.overlaps(kind)

  override def onDraw(canvas: Canvas): Unit =
    if (stroke <= 0f) super.onDraw(canvas)
    else {
      drawing = true
      val colours = getTextColors
      val paint = getPaint
      setTextColor(edge)
      paint.setStyle(Paint.Style.STROKE)
      paint.setStrokeJoin(Paint.Join.ROUND)
      paint.setStrokeWidth(stroke * 2f)
      super.onDraw(canvas)
      paint.setStyle(Paint.Style.FILL)
      paint.setStrokeWidth(0f)
      setTextColor(colours)
      super.onDraw(canvas)
      drawing = false
    }
}

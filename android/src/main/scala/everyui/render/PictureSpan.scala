package everyui.render

import android.graphics.{Bitmap, Canvas, Paint, Rect, RectF}
import android.graphics.drawable.Drawable
import android.text.style.ReplacementSpan
import android.view.View

/** A run's picture in place of its words (`TextRun.image`): a square `TextRun.pictureEm` times the letters' size, as
  * low under the line as the web sets it, so the lines are as tall before it loads as after; the picture is fitted in
  * it once `Host.bitmapThen` has it, and `view`, whose words it is among, drawn again. One that moves (a GIF or a WebP,
  * from Android 9) plays while it is told to (`play`), decoded to play the first time it is: what Android's render
  * thread does by itself from what the view drew once, so neither the words nor anything else is drawn again for a
  * frame. On the main thread. */
class PictureSpan(val uri: String, view: View) extends ReplacementSpan with Drawable.Callback {
  private var bitmap: Option[Bitmap] = None
  // what it plays from, where it moves, and what plays it; being decoded; and not to be decoded again, having failed
  private var bytes: Option[Array[Byte]] = None
  private var frames: MovingDrawable = null
  private var coming = false
  private var broken = false
  private var playing = false
  // the view's own pixels it is square, as the words were last laid out
  private var laid = 0f

  Host.bitmapThen(uri) { b =>
    if (b != null) {
      bitmap = Some(b)
      bytes = Host.movingBytes(b)
      decode()
      view.invalidate()
    }
  }

  /** Its frames moving, on from the one it rests at, or at rest: nothing for a still picture. */
  def play(on: Boolean): Unit = if (on != playing) {
    playing = on
    if (frames != null) frames.play(on) else decode()
  }

  private def decode(): Unit = if (playing && frames == null && !coming && !broken && laid > 0f) {
    for (held <- bytes; b <- bitmap) {
      coming = true
      // the screen's pixels it is drawn at: the app's view enlarges what is in it
      val side = laid * Host.scale.toFloat
      val scale = math.min(side / b.getWidth, side / b.getHeight)
      Host.moving(uri, held, math.ceil(b.getWidth * scale).toInt, math.ceil(b.getHeight * scale).toInt) { made =>
        coming = false
        if (made == null) broken = true
        else {
          frames = made
          // (held weakly by it, and for as long as the words are by the view)
          made.setCallback(this)
          made.play(playing)
          view.invalidate()
        }
      }
    }
  }

  // what its frames ask for: once as it starts or stops, and, drawn in software (a snapshot, a blur), at each frame
  override def invalidateDrawable(who: Drawable): Unit = view.invalidate()
  override def scheduleDrawable(who: Drawable, what: Runnable, when: Long): Unit = {
    view.postDelayed(what, math.max(0L, when - android.os.SystemClock.uptimeMillis()))
    ()
  }
  override def unscheduleDrawable(who: Drawable, what: Runnable): Unit = {
    view.removeCallbacks(what)
    ()
  }

  private def side(paint: Paint): Float = (paint.getTextSize * everyui.text.TextRun.pictureEm).toFloat

  override def getSize(paint: Paint, text: CharSequence, start: Int, end: Int, fm: Paint.FontMetricsInt): Int = {
    val s = side(paint)
    laid = s
    decode()
    if (fm != null) {
      // the square's bottom 0.3 of the letters' size under the line, its top above the letters' where it is taller
      val descent = math.round(paint.getTextSize * 0.3f)
      val ascent = -(math.round(s) - descent)
      val own = paint.getFontMetricsInt
      fm.ascent = math.min(own.ascent, ascent)
      fm.top = math.min(own.top, ascent)
      fm.descent = math.max(own.descent, descent)
      fm.bottom = math.max(own.bottom, descent)
    }
    math.round(s)
  }

  override def draw(canvas: Canvas, text: CharSequence, start: Int, end: Int, x: Float, top: Int, y: Int, bottom: Int,
                    paint: Paint): Unit = bitmap.foreach { b =>
    val s = side(paint)
    val scale = math.min(s / b.getWidth, s / b.getHeight)
    val w = b.getWidth * scale
    val h = b.getHeight * scale
    val down = y + paint.getTextSize * 0.3f - s
    val box = new RectF(x + (s - w) / 2f, down + (s - h) / 2f, x + (s + w) / 2f, down + (s + h) / 2f)
    if (frames == null) canvas.drawBitmap(b, null, box, PictureSpan.smooth)
    else {
      // (its bounds are whole pixels: a box of its own size, placed and scaled as the picture is)
      val own = new Rect(0, 0, frames.getIntrinsicWidth, frames.getIntrinsicHeight)
      if (frames.getBounds != own) frames.setBounds(own)
      val saved = canvas.save()
      canvas.translate(box.left, box.top)
      canvas.scale(box.width / own.width.toFloat, box.height / own.height.toFloat)
      frames.draw(canvas)
      canvas.restoreToCount(saved)
    }
  }
}

object PictureSpan {
  private val smooth = new Paint(Paint.FILTER_BITMAP_FLAG)
}

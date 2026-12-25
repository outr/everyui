package everyui.render

import android.graphics.{Bitmap, Canvas, ColorFilter, Paint, PixelFormat}
import android.graphics.drawable.{AnimatedImageDrawable, Drawable}

/** A moving picture as one view draws it: Android's `AnimatedImageDrawable`, stretched to its bounds (which
  * Android 9's own takes no notice of, drawing at the size it was decoded at), stopped and gone on with. Android's
  * `start` after a `stop` begins again from the first frame, so it is started once and never stopped: at rest, a copy
  * of the frame it was at is drawn instead, and Android moves only what is drawn. That goes for a view out of the
  * window and an app out of sight too. It plays as many times as its file says, and stays on its last frame.
  *
  * `whole`: its frames are decoded at the file's own size, so no larger ones are to be had. Android 9 and later. */
final class MovingDrawable(frames: AnimatedImageDrawable, val whole: Boolean) extends Drawable with Drawable.Callback {
  // (which tells `androidApiCheck` as much of all its methods)
  if (android.os.Build.VERSION.SDK_INT < 28) throw new IllegalStateException("A moving picture before Android 9")

  private val wide = math.max(1, frames.getIntrinsicWidth)
  private val high = math.max(1, frames.getIntrinsicHeight)
  private val paint = new Paint(Paint.FILTER_BITMAP_FLAG)
  private var filter: ColorFilter = null
  private var alpha = 255
  private var playing = false
  private var started = false
  // the frame it rests at, taken as it is first drawn at rest
  private var still: Bitmap = null

  frames.setBounds(0, 0, wide, high)
  frames.setCallback(this)

  /** Its frames moving, on from the one it rests at, or at rest. On the main thread. */
  def play(on: Boolean): Unit = if (on != playing) {
    playing = on
    if (on) {
      still = null
      if (!started) {
        started = true
        frames.start()
      }
    }
    invalidateSelf()
  }

  override def draw(canvas: Canvas): Unit = {
    val box = getBounds
    if (!box.isEmpty) {
      if (!playing && still == null) still = taken()
      if (still != null) canvas.drawBitmap(still, null, box, paint)
      else {
        val saved = canvas.save()
        canvas.translate(box.left.toFloat, box.top.toFloat)
        canvas.scale(box.width.toFloat / wide.toFloat, box.height.toFloat / high.toFloat)
        frames.draw(canvas)
        canvas.restoreToCount(saved)
      }
    }
  }

  // the frame it is at, in its own colours; null where there is no memory for it, and it stops where it is, to begin
  // again as it next plays
  private def taken(): Bitmap =
    try {
      val (w, h) = MovingSize.within(wide, high)
      val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
      val canvas = new Canvas(b)
      canvas.scale(w.toFloat / wide.toFloat, h.toFloat / high.toFloat)
      // (nothing it asks for as it is drawn here is for the view)
      frames.setCallback(null)
      try {
        frames.setColorFilter(null)
        frames.setAlpha(255)
        frames.draw(canvas)
      }
      finally {
        frames.setColorFilter(filter)
        frames.setAlpha(alpha)
        frames.setCallback(this)
      }
      b
    }
    catch {
      case _: OutOfMemoryError =>
        frames.stop()
        started = false
        null
    }

  override def getIntrinsicWidth: Int = wide
  override def getIntrinsicHeight: Int = high

  override def setAlpha(to: Int): Unit = if (to != alpha) {
    alpha = to
    paint.setAlpha(to)
    frames.setAlpha(to)
    invalidateSelf()
  }
  override def getAlpha: Int = alpha

  override def setColorFilter(to: ColorFilter): Unit = if (to != filter) {
    filter = to
    paint.setColorFilter(to)
    frames.setColorFilter(to)
    invalidateSelf()
  }
  override def getColorFilter: ColorFilter = filter

  override def getOpacity: Int = PixelFormat.TRANSLUCENT

  // what its frames ask of the view (drawn in software, for a snapshot or a blur, each asks for the next)
  override def invalidateDrawable(who: Drawable): Unit = if (playing) invalidateSelf()
  override def scheduleDrawable(who: Drawable, what: Runnable, when: Long): Unit = scheduleSelf(what, when)
  override def unscheduleDrawable(who: Drawable, what: Runnable): Unit = unscheduleSelf(what)
}

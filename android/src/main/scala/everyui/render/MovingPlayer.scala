package everyui.render

import android.widget.ImageView

/** A moving picture in one view, whose first frame the view already draws as it does any picture: decoded to play
  * (`MovingDecoder`) the first time it is told to, so one never played costs nothing more. On the main thread.
  *
  * @param bytes  the picture's own (`Host.movingBytes`)
  * @param size   the screen pixels the view draws it at, 0 where not known yet
  * @param failed told where it cannot be played after all: its first frame stays */
private[render] final class MovingPlayer(view: ImageView, source: String, bytes: Array[Byte], size: () => (Int, Int),
                                         failed: () => Unit) {
  private var playing = false
  private var frames: MovingDrawable = null
  // being decoded; not to be decoded again, having failed; and the view's no longer
  private var coming = false
  private var broken = false
  private var gone = false

  def play(on: Boolean): Unit = if (on != playing && !gone) {
    playing = on
    show()
    decode()
  }

  /** The view's size has changed: frames decoded smaller than it now shows them are decoded again, from the first. */
  def resized(): Unit = decode()

  /** The view's no longer: at rest, on the frame it was at while the view still draws it. */
  def drop(): Unit = {
    gone = true
    if (frames != null) frames.play(false)
    frames = null
  }

  private def show(): Unit = if (frames != null) {
    frames.play(playing)
    if (playing && !(view.getDrawable eq frames)) view.setImageDrawable(frames)
  }

  private def decode(): Unit = if (playing && !coming && !broken && !gone) {
    val (wide, high) = size()
    if (frames == null || (!frames.whole &&
      MovingSize.outgrown(frames.getIntrinsicWidth, frames.getIntrinsicHeight, wide, high))) {
      coming = true
      Host.moving(source, bytes, wide, high) { made =>
        coming = false
        if (!gone) {
          if (made == null) {
            broken = true
            if (frames == null) failed()
          }
          // (one at rest keeps the frame it is at, and is decoded larger as it next plays)
          else if (frames == null || playing) {
            frames = made
            show()
            decode()
          }
        }
      }
    }
  }
}

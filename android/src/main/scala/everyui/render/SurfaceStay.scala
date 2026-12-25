package everyui.render

/** Whether what a video is drawn into is kept while its view is out of the window ([[VideoTexture]]): for a moment, so
  * a row taken out and put back at once has the player drawing where it was, and no longer, as nobody may put it back.
  * Apart from Android's classes, so it is checked on the JVM (SurfaceStaySpec). */
private[everyui] final class SurfaceStay {
  private var absences = 0
  private var keeping = false

  /** The view leaves the window, with something to keep or not: which absence this is, for [[over]]. */
  def leaves(keep: Boolean): Int = {
    absences += 1
    keeping = keep
    absences
  }

  /** Whether it is out of the window with what it draws into kept. */
  def kept: Boolean = keeping

  /** The view is back: whether what it drew into was still kept, and is to be put back. */
  def returns(): Boolean = {
    val was = keeping
    keeping = false
    was
  }

  /** The moment allowed `absence` has passed: whether what was kept for it is to be let go, the view being still out on
    * that same absence. Told once. */
  def over(absence: Int): Boolean = keeping && absence == absences && returns()
}

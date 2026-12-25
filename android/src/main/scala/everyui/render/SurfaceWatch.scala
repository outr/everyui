package everyui.render

/** Whether pictures reach what a player draws into once that has changed while it plays ([[ExoMedia]]): looked at twice
  * a second until one has, or none has for too long.
  *
  * The player's word is not enough: Media3 says a first frame was rendered as it hands one to the decoder to show, and
  * a decoder that lost its way between two surfaces shows none of them. So what is asked is the time stamp of the
  * picture the view holds, which only a picture arriving changes. Only looks with the video playing and in sight count,
  * since the view takes no picture in otherwise. Apart from Android's classes, so it is checked on the JVM
  * (SurfaceWatchSpec). */
private[everyui] final class SurfaceWatch {
  private var surfaces = 0
  private var owed = false
  private var looking = false
  private var handed = false
  private var dark = 0
  private var held = 0L

  /** The player draws into another surface, or one put back, holding the picture of `stamp` (0 for none). A picture is
    * owed unless it is the player's first and nothing was drawn before it (`drawn`): that is a video opening, which
    * [[ExoMedia]] watches by itself. */
  def moved(stamp: Long, drawn: Boolean): Unit = {
    surfaces += 1
    owed = surfaces > 1 || drawn
    handed = false
    dark = 0
    held = stamp
  }

  /** The player says it has rendered a first frame to the surface it has now. */
  def rendered(): Unit = handed = true

  /** Whether looks are to begin: a picture is owed and none are under way. */
  def begin(): Boolean = owed && !looking && {
    looking = true
    dark = 0
    true
  }

  /** A look: whether the video is `playing`, whether its view is in sight (`shown`), and the time `stamp` of the picture
    * the view holds. A video that rests is looked at again from [[begin]], once it plays. */
  def look(playing: Boolean, shown: Boolean, stamp: Long): String = {
    val said =
      if (!owed || !playing) SurfaceWatch.Done
      else if (!shown) {
        dark = 0
        SurfaceWatch.Again
      }
      else if (stamp != held) {
        owed = false
        SurfaceWatch.Done
      }
      else {
        dark += 1
        if (dark < (if (handed) SurfaceWatch.Handed else SurfaceWatch.Unsaid)) SurfaceWatch.Again
        else {
          owed = false
          SurfaceWatch.Dark
        }
      }
    if (said != SurfaceWatch.Again) looking = false
    said
  }
}

private[everyui] object SurfaceWatch {
  /** Seconds between looks. */
  val Every = 0.5
  /** Looks in a row with no picture that are too many, where the player says it rendered one: two and a half seconds. */
  val Handed = 5
  /** The same where it has not said so: ten seconds, as a clip may hold one picture for a while (a slide show). */
  val Unsaid = 20

  /** What a look says: look `Again`, look no more (`Done`), or it plays with no picture (`Dark`), told once. */
  val Again = "again"
  val Done = "done"
  val Dark = "dark"
}

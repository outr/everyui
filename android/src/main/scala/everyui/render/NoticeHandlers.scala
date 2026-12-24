package everyui.render

/** The app's handlers of notices' buttons and replies that are running (`BackgroundAccess`), apart from Android's
  * classes so that they are checked on the JVM (NoticeHandlersSpec): what one shows under its notice's name after the
  * person whose notice it was signed out is not posted (`Notices`). */
private[render] final class NoticeHandlers {
  private var numbered = 0L
  // each one's number, its notice, and whether the person it began for is still the one here
  private var running = Vector.empty[(Long, String, () => Boolean)]

  /** A handler of the notice `notice` begun, for as long as it is on `here` says whether its person is still here: its
    * number, for `end`. */
  def begin(notice: String, here: () => Boolean): Long = synchronized {
    numbered += 1L
    running = running :+ ((numbered, notice, here))
    numbered
  }

  /** The handler `n` answered, or ran out of time. */
  def end(n: Long): Unit = synchronized {
    running = running.filter(_._1 != n)
  }

  /** Whether a notice named `notice` may be posted: not while a handler of it begun for someone who left is on. */
  def allows(notice: String): Boolean = {
    // (asked outside the lock: `here` takes the gate's)
    val asked = synchronized(running).filter(_._2 == notice)
    asked.forall(_._3())
  }
}

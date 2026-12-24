package everyui.render

/** What a notification passes as it is posted, apart from Android's classes so that it is checked on the JVM
  * (NoticeGateSpec): one is posted only while it is still wanted and nothing was closed for good since it came
  * (`Push.closeAll`, `Push.signedOut`), however long its pictures took; and a close, or a change of who is signed in,
  * waits for one being posted, so once it is done nothing from before it appears.
  *
  * Its lock is the outermost of those a notification is posted under: `NoticeSets`' (its groups' and sets') and then
  * `ConversationNotices`' are taken within it, never it within one of them. */
private[render] final class NoticeGate {
  private var closings = 0
  private var left = 0

  /** Where the closings stand, for what comes now to be compared with as it is posted (`pass`). */
  def now: Int = synchronized(closings)

  /** `f` run with nothing being posted meanwhile. */
  def hold[T](f: => T): T = synchronized(f)

  /** `f` run with nothing being posted meanwhile, and all that came before it never posted after. */
  def close(f: => Unit): Unit = synchronized {
    closings += 1
    f
  }

  /** How many times the person here has signed out (`leave`), for what began before to be told from what did after. */
  def departures: Int = synchronized(left)

  /** `close`, the person here signing out (`Push.signedOut`). */
  def leave(f: => Unit): Unit = synchronized {
    left += 1
    close(f)
  }

  /** `post` run where what came at `since` (`now` then) is still to be shown and `wanted`; whether it was. */
  def pass(since: Int, wanted: => Boolean = true)(post: => Unit): Boolean = synchronized {
    val still = since == closings && wanted
    if (still) post
    still
  }
}

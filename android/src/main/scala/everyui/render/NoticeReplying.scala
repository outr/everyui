package everyui.render

/** The replies typed into notifications that are on their way to the app (`NoticeSets`), apart from Android's classes
  * so that they are checked on the JVM (NoticeReplyingSpec): each from when it is heard until it is answered, and
  * whether the notification it was typed into was posted again or taken away meanwhile. Android spins on one until it
  * is. Guarded by `NoticeSets`. */
private[render] final class NoticeReplying {
  private var numbered = 0L
  // each reply's number, what its notification is shown as, and whether that has changed since
  private var waiting = Vector.empty[(Long, (String, Int), Boolean)]

  /** A reply typed into the notification `at` was heard: its number, for `end`. */
  def begin(at: (String, Int)): Long = {
    numbered += 1L
    waiting = waiting :+ ((numbered, at, false))
    numbered
  }

  /** The notification `at` was posted again, or taken away. */
  def changed(at: (String, Int)): Unit =
    waiting = waiting.map((n, a, c) => (n, a, c || a == at))

  /** Reply `n` was answered: whether its notification is as it was, so that it still spins. */
  def end(n: Long): Boolean = {
    val spins = waiting.exists((m, _, c) => m == n && !c)
    waiting = waiting.filter(_._1 != n)
    spins
  }

  /** Whether the notification `at` stands as it was when a reply not answered yet was typed into it. */
  def spins(at: (String, Int)): Boolean = waiting.exists((_, a, c) => a == at && !c)

  /** The notifications with a reply not answered yet. */
  def all: Set[(String, Int)] = waiting.map(_._2).toSet
}

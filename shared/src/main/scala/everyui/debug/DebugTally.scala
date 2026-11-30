package everyui.debug

/** Counts by what they are of (where a wake came from, what a timer was asked by), for a window of `Debug`'s, the most
  * first when read. Made only as a category is enabled; counted from any thread. */
final class DebugTally {
  private var counts: Map[String, Int] = Map.empty
  private var all: Int = 0

  def add(key: String): Unit = synchronized {
    counts = counts.updated(key, counts.getOrElse(key, 0) + 1)
    all += 1
  }

  /** How many have been counted since `clear`. */
  def total: Int = all
  def isEmpty: Boolean = all == 0

  /** The `n` most counted, as `what x3; other x1`. */
  def top(n: Int): String = synchronized {
    counts.toList.sortBy(e => -e._2).take(n).map(e => e._1 + " x" + e._2.toString).mkString("; ")
  }

  def clear(): Unit = synchronized {
    counts = Map.empty
    all = 0
  }
}

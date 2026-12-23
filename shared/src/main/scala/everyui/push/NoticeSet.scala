package everyui.push

/** A set of notifications of which at most `most` stand at once (`Notice.set`, or a push's "noticeSet" and
  * "noticeSetMost"): the few that stand alone beside a gathered one. As one more is posted, the oldest of the set (by
  * when each was last posted) is taken away, never the one being posted nor one whose reply is on its way, and the app
  * is told which (`BackgroundApp.onNoticeFolded`), to count it in the gathered one instead. `most` is held to
  * 1..`NoticeSet.limit`. Android's; elsewhere every notification stands. */
case class NoticeSet(name: String, most: Int) {
  /** `most`, held to 1..`NoticeSet.limit`. */
  def held: Int = math.max(1, math.min(NoticeSet.limit, most))
}

object NoticeSet {
  /** The most of a set that stand at once, however many it asks for: Android shows an app fifty notifications. */
  val limit: Int = 50

  /** The key of its name in a push. */
  val key: String = "noticeSet"
  /** The key of how many stand at most. */
  val mostKey: String = "noticeSetMost"
  /** The keys it is sent with. */
  val keys: Set[String] = Set(key, mostKey)

  /** The set a push's keys name; None without a name, or with no whole number of one or more. */
  def of(data: Map[String, String]): Option[NoticeSet] = {
    val name = data.getOrElse(key, "").trim
    val most = data.getOrElse(mostKey, "").trim.toIntOption.filter(_ >= 1)
    if (name.isEmpty) None else most.map(m => NoticeSet(name, math.min(limit, m)))
  }

  /** The keys and values `set` is sent with. */
  def fields(set: NoticeSet): Map[String, String] =
    if (set.name.trim.isEmpty) Map.empty else Map(key -> set.name.trim, mostKey -> set.held.toString)
}

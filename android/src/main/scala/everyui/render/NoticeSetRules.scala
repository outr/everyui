package everyui.render

import everyui.push.NoticeSet

/** The plain rules of what stands in the shade (`NoticeSets`), apart from Android's classes so that they are checked on
  * the JVM (NoticeSetSpec). Android is asked what it shows, so a process that has just begun knows as much as the one
  * that posted; but it posts and takes away a moment after it is asked to, so what this process did within `settles`
  * counts over what Android says. */
private[render] object NoticeSetRules {
  /** How long a post or a removal is taken to be on its way, in milliseconds. */
  val settles: Long = 2000L

  /** Whether `time` is within `settles` of `now`. */
  def recent(time: Long, now: Long): Boolean = math.abs(now - time) < settles

  /** What stands at `now`: what Android shows (`active`), less what was taken away since it was posted (`gone`, when by
    * tag and id), and what was posted just now (`posted`), which Android may not show yet or shows as it was. */
  def standing(active: List[NoticeStanding], posted: List[NoticeStanding], gone: Map[(String, Int), Long],
               now: Long): List[NoticeStanding] = {
    val fresh = posted.filter(p => recent(p.posted, now))
    fresh ++ active.filter(a => !fresh.exists(_.at == a.at) &&
      !gone.get(a.at).exists(t => recent(t, now) && t >= a.posted))
  }

  /** Which of `standing` are taken away as one more of `set` is posted as `posting`: the oldest over its most, never
    * the one posted (again) nor one whose reply is on its way (`replying`). Where too few may go, the set stands over
    * its most until the next is posted. */
  def leaving(standing: List[NoticeStanding], set: NoticeSet, posting: (String, Int),
              replying: Set[(String, Int)]): List[NoticeStanding] = {
    val others = standing.filter(s => s.set == set.name.trim && s.at != posting)
    others.filter(s => !replying.contains(s.at)).sortBy(s => (s.posted, s.tag, s.id))
      .take(math.max(0, others.size + 1 - set.held))
  }

  /** Whether a notification with `flags` and of `category` (Android's) says that something runs, so it stays where all
    * are taken away (`Push.closeAll`): an ongoing notice, a foreground service's, a player's. */
  def stays(flags: Int, category: String): Boolean = (flags & (ongoing | service)) != 0 || category == "transport"

  // Notification's FLAG_ONGOING_EVENT and FLAG_FOREGROUND_SERVICE
  private val ongoing = 0x02
  private val service = 0x40

  /** Whether a notification's going, as Android tells of it at `now`, is the person's swipe: it tells of a time that
    * ran out the same way, so not at or past the `deadline` the notification was posted with (0 for none). */
  def swiped(deadline: Long, now: Long): Boolean = deadline <= 0L || now < deadline
}

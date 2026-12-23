package everyui.render

/** The plain rules of the heads of groups (`NoticeGroups`), apart from Android's classes so that they are checked on
  * the JVM (NoticeGroupSpec): a group has one head, a server's summary before EveryUI's own, and EveryUI's own stands
  * only while one of its group does. */
private[render] object NoticeGroupRules {
  /** The id of EveryUI's own heads, no push's nor notice's (0 where it has a tag). */
  val headId: Int = 0x4748

  /** The tag of EveryUI's own head of `group`. */
  def headTag(group: String): String = "everyui.group:" + group

  /** `group`'s head among `standing`: a server's summary, else EveryUI's own. */
  def headOf(standing: List[NoticeStanding], group: String): Option[NoticeStanding] = {
    val heads = standing.filter(s => s.group == group && s.head.nonEmpty)
    heads.find(_.head.exists(h => !h.own)).orElse(heads.headOption)
  }

  /** The head EveryUI posts for `group` as one of it is posted with the look and channel `child` has; None where the
    * head there is does: a server's summary always, its own where it looks the same and is as loud. A louder channel's
    * is taken, as Android puts the whole group where its head goes (among the silent ones or not), and never let go
    * for a quieter one. */
  def needed(standing: List[NoticeStanding], group: String, child: NoticeHead): Option[NoticeHead] =
    if (group.isEmpty) None
    else headOf(standing, group).flatMap(_.head) match {
      case None => Some(child)
      case Some(had) if !had.own => None
      case Some(had) =>
        val next = if (child.level > had.level) child else child.copy(channel = had.channel, level = had.level)
        if (next == had) None else Some(next)
    }

  /** Where a server's summary of `group` that goes by the tag `named` is posted: where it stands already, else in the
    * place of EveryUI's own head, which it takes (taking that one away would have Android take the whole group), else
    * where it asks to be (`at`). */
  def summaryAt(standing: List[NoticeStanding], group: String, named: String, at: (String, Int)): (String, Int) = {
    val heads = standing.filter(s => s.group == group && s.head.nonEmpty)
    heads.find(_.head.exists(h => !h.own && h.named == named)).orElse(heads.find(_.head.exists(_.own)))
      .map(_.at).getOrElse(at)
  }

  /** The server's summaries among `standing` that go by the tag `named`, wherever they stand. */
  def summaries(standing: List[NoticeStanding], named: String): List[NoticeStanding] =
    if (named.isEmpty) Nil else standing.filter(_.head.exists(h => !h.own && h.named == named))

  /** EveryUI's own heads whose group has none left, to be taken away: one still shown for a reply being typed counts,
    * since a head takes with it whatever its group has. */
  def ended(standing: List[NoticeStanding]): List[NoticeStanding] =
    standing.filter(h => h.head.exists(_.own) && !standing.exists(_.childOf(h.group)))
}

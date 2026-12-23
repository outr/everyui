package everyui.render

/** A notification as it stands in the shade (`NoticeSets`): the tag ("" for none) and id it is shown as, when it was
  * last posted (the wall clock's milliseconds, as Android says it), the set it is one of and the name the app is told
  * it by ("" for none); its group ("" for none) and, where it is the group's head, which one. `over` is one taken away
  * already, which Android shows until the reply the person typed into it is over. */
private[render] final case class NoticeStanding(tag: String, id: Int, posted: Long, set: String = "",
                                                told: String = "", group: String = "",
                                                head: Option[NoticeHead] = None, over: Boolean = false) {
  /** What it is shown as: its tag and id. */
  def at: (String, Int) = (tag, id)

  /** Whether it is one of `group`'s, not its head. */
  def childOf(group: String): Boolean = group.nonEmpty && this.group == group && head.isEmpty
}

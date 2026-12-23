package everyui.render

import everyui.Color
import everyui.font.MaterialIcon
import everyui.push.{NoticeImportance, NoticeVisibility, PushMessage}

/** What a group's head takes from the notification it is posted for (`NoticeGroups`): its channel and that channel's
  * importance, its icon and colour, and what a locked screen shows of it. */
private[render] final case class NoticeGroupLook(channel: String, importance: NoticeImportance,
                                                 icon: Option[MaterialIcon], color: Option[Color],
                                                 visibility: Option[NoticeVisibility]) {
  /** The look as words, the same for two that look the same. */
  def words: String = List(icon.map(_.name).getOrElse(""), color.map(PushMessage.hex).getOrElse(""),
    visibility.map(v => NoticeVisibility.fields(v).toList.sorted.map((k, w) => k + "=" + w).mkString(";"))
      .getOrElse("")).mkString("|")
}

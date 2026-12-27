package everyui.chat

import everyui.component.{Component, Container}
import everyui.list.ListRow
import reactify.*

/** What is at a message's foot where it has more than its time: the time its foot piece drew (`time`), where there is
  * one, and its mark after it. It keeps the room of the widest mark from the first it has, both at its end edge
  * (`ends`: in a bubble at the end edge) or its start, so the bubble it is in stays as it is while the mark moves on. A
  * mark alone is in the middle of a line as tall as a time's (`line`), where it would be beside one. */
private[chat] class MessageFoot(time: Option[Component], gap: Double, line: Double, ends: Boolean) extends Container {
  // the gap between the two, where the time shows anything
  private def between: Double = if (time.exists(_.size.width() > 0.0)) gap else 0.0
  size.width := time.map(_.size.width()).getOrElse(0.0)
  size.height := time.map(_.size.height()).getOrElse(0.0)
  time.foreach { t =>
    t.position.left @= 0.0
    t.position.top @= 0.0
    children += t
  }

  /** `mark` after the time, from now on. */
  def take(mark: MessageMarkView): Unit = {
    size.width := time.map(_.size.width()).getOrElse(0.0) + between + mark.widest
    size.height := math.max(time.map(_.size.height()).getOrElse(line), mark.size.height())
    mark.position.left := ListRow.along(
      if (ends) size.width() - mark.size.width() else time.map(_.size.width()).getOrElse(0.0) + between,
      mark.size.width(), size.width())
    mark.position.top := (size.height() - mark.size.height()) / 2.0
    time.foreach { t =>
      t.position.left := {
        val after = if (mark.size.width() > 0.0) mark.size.width() + between else 0.0
        ListRow.along(if (ends) size.width() - after - t.size.width() else 0.0, t.size.width(), size.width())
      }
      t.position.top := (size.height() - t.size.height()) / 2.0
    }
    children += mark
  }
}

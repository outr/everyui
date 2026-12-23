package everyui.chat

import everyui.component.Component
import everyui.list.ListRow
import reactify.*

/** The header over the box (`MessageLayout.bubbles` and `rows`): `ends` puts the person's own at the end edge, where
  * the look has them there; without, every message is at the start edge. This is the transcript's own placing, as it
  * always was: everybody else's past the face's room (`TranscriptLook.indent`), the person's own at the side margin
  * from the end edge, and on a phone the face small at the start of the header's line. */
private[chat] final class StackedLayout(ends: Boolean) extends MessageLayout {
  // whether the message is laid out from the end edge
  private def atEnd(p: Placing): Boolean = ends && p.edge == Edge.End

  // along the row: the end edge at the side margin for one's own, else the start edge past the face's room
  private def at(p: Placing, length: Double): Double = {
    val rows = p.ctx.look.rows
    if (atEnd(p)) ListRow.along(p.width - rows.side - length, length, p.width)
    else ListRow.along(rows.indent(p.width), length, p.width)
  }

  def place(p: Placing): Unit = {
    val rows = p.ctx.look.rows
    val look = p.ctx.look
    val top = p.top
    // the header's line: as tall as the small face where it is in it
    val lineHeight: Val[Double] = p.own(Val {
      val h = p.header.map(_.size.height()).getOrElse(0.0)
      if (p.faceInLine) math.max(h, rows.smallAvatar) else h
    })
    p.lineHeight = lineHeight
    val headerHeight: Val[Double] =
      if (p.header.isEmpty) Val(0.0) else p.own(Val(lineHeight() + look.headerUnder))
    p.header.foreach { h =>
      h.position.left := (if (!p.faceInLine) at(p, h.size.width())
        else ListRow.along(rows.side + rows.smallAvatar + rows.smallGap, h.size.width(), p.width))
      h.position.top := top + (lineHeight() - h.size.height()) / 2.0
    }
    val box = p.bubble
    box.position.left := at(p, box.size.width())
    box.position.top := top + headerHeight()
  }

  def face(p: Placing, face: Component): Unit = {
    val rows = p.ctx.look.rows
    val top = p.top
    val small = p.faceInLine
    // (at the side margin from the message's edge: everybody else's at the start)
    face.position.left := (if (atEnd(p))
      ListRow.along(p.width - rows.side - face.size.width(), face.size.width(), p.width)
      else ListRow.along(rows.side, face.size.width(), p.width))
    face.position.top := (if (small) top + (p.lineHeight() - face.size.height()) / 2.0 else top)
  }

  def under(p: Placing, length: Double): Double = at(p, length)

  def across(p: Placing): Double = {
    val rows = p.ctx.look.rows
    rows.widest(p.width) - rows.padX * 2.0
  }

  // the face can be taller than the header and a short message's box together: the view as tall as both
  override def height(p: Placing, end: Double): Double = p.face match {
    case Some(f) if !ends => math.max(end, f.position.top() + f.size.height())
    case _ => end
  }
}

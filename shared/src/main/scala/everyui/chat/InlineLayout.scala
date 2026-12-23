package everyui.chat

import everyui.component.Component
import everyui.theme.Theme
import reactify.*

/** The header at the start of the words' first line (`MessageLayout.inline`, compact): every message at the start
  * edge's side margin, a face where a piece draws one, then the header, then the words, whose wrapped lines stay under
  * the words; the header in line with the words' first line. Narrower than `narrowAt` the header goes over the words,
  * and the words take the width from the side margin. */
private[chat] final class InlineLayout(narrowAt: () => Double) extends MessageLayout {
  // whether the header goes over the words rather than before them
  private def stacked(p: Placing): Boolean = p.width < narrowAt()

  // how far in from the side margin the header starts: past the face, where there is one
  private def faceRoom(p: Placing): Double = p.face match {
    case Some(f) => f.size.width() + p.ctx.look.rows.smallGap
    case None => 0.0
  }

  // how far in from the message's edge the box starts: past the face and the header where they are before it
  private def boxStart(p: Placing): Double = {
    val rows = p.ctx.look.rows
    if (stacked(p)) rows.side
    else rows.side + faceRoom(p) + p.header.map(h => h.size.width() + p.ctx.look.headerGap).getOrElse(0.0)
  }

  // a line of the words, about: what the header is centred on
  private def firstLine(p: Placing): Double = math.min(p.words.size.height(), Theme.density().of(InlineLayout.line))

  def place(p: Placing): Unit = {
    val rows = p.ctx.look.rows
    val look = p.ctx.look
    val top = p.top
    val box = p.bubble
    p.header.foreach { h =>
      h.position.left := p.along(rows.side + faceRoom(p), h.size.width())
      h.position.top := (if (stacked(p)) top
        else box.position.top() + rows.padY + math.max(0.0, (firstLine(p) - h.size.height()) / 2.0))
    }
    p.lineHeight = p.own(Val(p.header.map(_.size.height()).getOrElse(0.0)))
    box.position.left := p.along(boxStart(p), box.size.width())
    box.position.top := (if (stacked(p) && p.header.nonEmpty) top + p.header.get.size.height() + look.headerUnder
      else top)
  }

  def face(p: Placing, face: Component): Unit = {
    val rows = p.ctx.look.rows
    face.position.left := p.along(rows.side, face.size.width())
    // (level with the header, where there is one; else with the words' first line)
    face.position.top := (p.header match {
      case Some(h) => h.position.top() + (h.size.height() - face.size.height()) / 2.0
      case None => p.bubble.position.top() + rows.padY + (firstLine(p) - face.size.height()) / 2.0
    })
  }

  def under(p: Placing, length: Double): Double = p.along(boxStart(p), length)

  def across(p: Placing): Double = {
    val rows = p.ctx.look.rows
    math.max(InlineLayout.least, p.width - boxStart(p) - rows.side) - rows.padX * 2.0
  }

  // a face is in the words' first line, with the header
  override def smallFace: Boolean = true

  override def height(p: Placing, end: Double): Double = {
    val header = p.header.map(h => h.position.top() + h.size.height()).getOrElse(0.0)
    val face = p.face.map(f => f.position.top() + f.size.height()).getOrElse(0.0)
    math.max(end, math.max(header, face))
  }
}

object InlineLayout {
  /** About how tall a line of a message's words is, at the default size: what the header is centred on. */
  val line: Double = 20.0
  /** The least room the words keep after the header. */
  val least: Double = 80.0
}

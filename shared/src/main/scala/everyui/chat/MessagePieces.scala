package everyui.chat

import everyui.component.{Component, Container, Row, TextView}
import everyui.component.types.{FontWeight, Semantics, TextDirection}
import everyui.theme.Theme
import reactify.*

/** EveryUI's own pieces of a message (`MessageParts`), public to build an app's own of: each draws what EveryUI's view
  * did, from what it is handed (`PieceCtx`, `WordsCtx`, `BoxCtx`), and takes the pieces it is made of as arguments with
  * EveryUI's as their defaults, so one of them is swapped and the rest kept.
  * {{{
  *   MessageView.parts.header.render @= (c => MessagePieces.header(c, time = MessagePieces.time(c, absolute = true)))
  *   MessageView.parts.face.render @= (c => MessagePieces.face(c, diameter = 24))
  * }}}
  * `none` is no piece at all: given for a face or a foot, nothing is made or placed for it. */
object MessagePieces {
  /** No piece: nothing made, placed or bound for it (the view tells it by `eq`). Never put in a container. */
  lazy val none: Component = new Container

  // a builder's argument left as EveryUI's (`header`'s name and time): told by `eq`, never drawn
  private[everyui] lazy val asOwn: Component = new Container

  /** The face: the author's `Avatar`, pressable (`PieceCtx.press`, under the hand where it answers), where the message
    * leads its group and its author is shown (`PieceCtx.named`); else `none`. `diameter` is its size, by default the
    * look's (`TranscriptLook.avatar`, or `smallAvatar` where the face is in the header's line: on a phone, and in
    * compact, `MessageLayout.smallFace`). */
  def face(c: PieceCtx, diameter: Double = 0.0): Component =
    if (!c.leads || !c.named) none
    else {
      val rows = c.look.rows
      val d = if (diameter > 0.0) diameter
        else if (c.conversation.layout.smallFace || c.narrow()) rows.smallAvatar else rows.avatar
      val made = new Avatar(c.m.author, d)
      MessageView.pressable(made, c.press, c.answers)
      made
    }

  /** The author's name, in the look's points and weight, pressable as the face is. */
  def name(c: PieceCtx): TextView = {
    val n = new TextView {
      content @= c.m.author.name
      direction @= TextDirection.Auto
      font.size @= c.look.namePoints
      font.weight @= FontWeight.SemiBold
      color := Theme.text()
    }
    MessageView.pressable(n, c.press, c.answers)
    n
  }

  /** When it was said, small and muted: as it is said in a transcript ("5m", "Yesterday 3:07 PM", following the clock,
    * dated unless the transcript names the days), or `absolute`, the time of day ("3:07 PM", with its date on another
    * day where the days are not named); its exact time in a tip. Nothing for a message with no time. */
  def time(c: PieceCtx, absolute: Boolean = false): TextView = {
    val t = new TextView {
      content := c.m.time.map { at =>
        if (!absolute) ChatTime.relative(at, c.now(), c.dated)
        else if (c.dated) ChatTime.said(at, c.now())
        else ChatTime.clock(at)
      }.getOrElse("")
      direction @= TextDirection.Auto
      font.size @= c.look.smallPoints
      color := Theme.muted()
    }
    c.m.time.foreach(at => t.tooltip @= everyui.util.Format.time(at))
    t
  }

  /** The header over a group's first message: its author's name (where they are shown, `PieceCtx.named`) and when it
    * was said, on a line, the message's mark after them where it has one (`ChatEntry.Message.mark`); `none` for the rest
    * of the group. Either can be given its own (`none` leaves it out). */
  def header(c: PieceCtx, name: => Component = asOwn, time: => Component = asOwn): Component =
    if (!c.leads) none
    else {
      val n = name
      val t = time
      val shownName: Option[Component] = if (n eq asOwn) (if (c.named) Some(MessagePieces.name(c)) else None)
        else if (n eq none) None else Some(n)
      val shownTime: Option[Component] = if (t eq asOwn) Some(MessagePieces.time(c)) else if (t eq none) None
        else Some(t)
      val row = Row(c.look.headerGap, middle = true)()
      row.children ++= shownName.toList ++ shownTime.toList
      shownTime.orElse(shownName).foreach(t => c.markAfter(row, t))
      row
    }

  /** The time at the foot of a grouped message's bubble (`Transcript.footTimes`): when it was said, as the header's
    * time (`time`). Asked only for a message in a group, not its first, with a time, in a transcript showing them. */
  def foot(c: PieceCtx): Component = time(c)

  /** The bubble: `content` on a rounded fill (the look's `corner`) in the message's tone (`Transcript.bubbleTone`,
    * an edge where it asks something or goes elsewhere), following it. */
  def bubble(b: BoxCtx): Component = {
    b.content.radius @= b.piece.look.corner
    b.paint()
    b.content
  }

  /** `content` as it is, drawn on nothing: plain rows' words. */
  def bare(content: Component): Component = content

  /** The words as the transcript draws them (`WordsCtx.render`: Markdown with its mentions by default), highlights and
    * all. */
  def words(w: WordsCtx): Component = w.render(w.shown, w.across)

  /** `text` drawn plain, with `highlights` marked in it on a wash of each one's tone with a line of it under, as the
    * Markdown words mark them: for a words piece drawn from nothing, handed both (`WordsCtx.shown`, `highlights`). As
    * wide as its longest line, wrapped at `widest`. It says where each is drawn and which is under
    * a point (`MarkedWords.passageBoxes`, `passageAt`). */
  def marked(text: Val[String], highlights: Val[Vector[WordsHighlight]], widest: Val[Double]): MarkedWords =
    new MarkedWords(text, highlights, widest)

  /** `marked`, of what a words piece is handed. */
  def marked(w: WordsCtx): MarkedWords = marked(w.shown, w.highlights, w.across)

  /** `target`, a press target in a face or a header, pressed as the face and the name are (`PieceCtx.press`, under the
    * hand while it answers), and put in the message's focus chain (`PieceCtx.stop`): a stop for the focus while it
    * answers, read out as a button named `said` (the author's name by default), Enter or OK pressing it. EveryUI's own
    * face and name are pressable alone (`MessageView.pressable`): no stops, the author reached from the keys through
    * the message's context menu (About the author). */
  def pressTarget[C <: Component](c: PieceCtx, target: C, said: => String = ""): C = {
    MessageView.pressable(target, c.press, c.answers)
    target.focusable := c.answers
    target.semantics := (if (c.answers) Semantics.button(if (said.isEmpty) c.m.author.name else said)
      else Semantics.Plain)
    c.stop(target)
  }

  // EveryUI's own render of each part: the look's piece (`ConversationLook`), told by `eq`
  val ownFace: PieceCtx => Component = c => c.conversation.face(c)
  val ownHeader: PieceCtx => Component = c => c.conversation.header(c)
  val ownWords: WordsCtx => Component = w => words(w)
  val ownBubble: BoxCtx => Component = b => b.piece.conversation.bubble(b)
  val ownFoot: PieceCtx => Component = c => c.conversation.foot(c)
}

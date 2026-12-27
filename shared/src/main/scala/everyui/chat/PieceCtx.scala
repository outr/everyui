package everyui.chat

import everyui.component.{Component, Container}
import reactify.*

/** A message as its pieces see it (`MessageParts`: its face, header, words, bubble and foot), handed each as it is made:
  * the entry as the transcript's parts have it (`message`, with its transcript and width), the message itself (`m`),
  * whether it is the person's own (`self`) and leads its group (`leads`), the clock "5m" follows (`now`), whether a time
  * is dated (`dated`: the transcript does not name the days), whether it is drawn as on a phone (`narrow`), how its
  * bubble is drawn as it stands (`tone`, following what it asks and where it goes), whether its words are still
  * arriving (`streaming`), the sizes it is drawn at and the room of its transcript (`look`, `look.rows`), what a press
  * on its author does (`press`, heard where it `answers`), and the conversation's look it is drawn in
  * (`conversation`).
  *
  * A piece is made of what it is handed: the app's own data are read from the entry (`m`, or a map by `m.id`), so a
  * new look needs no new field. A press target in a piece is no stop for the focus unless it is put in the message's
  * focus chain (`stop`, or `MessagePieces.pressTarget`, which does it). */
final class PieceCtx(val message: MessageCtx, val m: ChatEntry.Message, val self: Boolean, val leads: Boolean,
                     val now: Val[Long], val dated: Boolean, val narrow: Val[Boolean], toneOf: => Val[BubbleTone],
                     val streaming: Val[Boolean], val look: MessageViewLook, val press: () => Unit,
                     answering: => Boolean, val conversation: ConversationLook) {
  /** How the bubble is drawn as it stands (`Transcript.bubbleTone`), following what the message asks and where it goes:
    * made the first time a piece asks (EveryUI's own bubble paints itself, and asks nothing). */
  lazy val tone: Val[BubbleTone] = toneOf

  /** Whether a press on its author does anything now (`Transcript.onAuthor`, or their picture to show): read in a
    * binding, it follows that. */
  def answers: Boolean = answering

  /** How wide the message may draw: its row's width, less the room kept for the rails. */
  def width: Double = message.width

  /** Whether the person's own messages sit at the end edge in its conversation's look. */
  def ownAtEnd: Boolean = conversation.ownAtEnd

  /** Whether its author is shown (their face and name, where it leads): everybody's but the person's own where those sit
    * at the end edge, as in bubbles. */
  def named: Boolean = !(self && conversation.ownAtEnd)

  // the row in its header the message's mark goes in, and what it goes after there
  private[chat] var markRow: Option[(Container, Component)] = None

  /** The message's mark (`ChatEntry.Message.mark`), where it has one, put in `row` straight after `time`, which is in
    * it: said by a header piece as it makes the row its time is in, as EveryUI's do. A message whose header says
    * nothing of it, or that has no header, has its mark at its foot. */
  def markAfter(row: Container, time: Component): Unit = markRow = Some((row, time))

  // the press targets its pieces put in its focus chain, in order, and what the view does as one is put there
  private[chat] var stops: Vector[Component] = Vector.empty
  private[chat] var stopped: Component => Unit = (_: Component) => ()

  /** `c`, a press target in one of its pieces (in its face or header), put in the message's focus chain: the forward
    * arrow on the message comes to it first, before the places under the bubble (what it asks, its answers, its
    * actions), in the order the pieces put theirs there (the face's before the header's); the arrows along go on from
    * it to the next and back, Up and Down back to the transcript. It is not made focusable here: a piece makes it so
    * (`focusable`) while it does something, with a name to read out (`semantics`), as `MessagePieces.pressTarget`
    * does. */
  def stop[C <: Component](c: C): C = {
    stops = stops :+ c
    stopped(c)
    c
  }
}

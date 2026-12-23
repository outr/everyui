package everyui.chat

import everyui.component.{Component, Container}
import everyui.list.ListRow
import reactify.*

/** What a message's layout (`MessageLayout`) places, and how: the message (`ctx`), how wide its row is (`width`), the
  * room over it (`top`: a group's gap where it leads, else the gap between a group's messages), its face and header
  * where its pieces give them, its words, and the box its bubble piece gave (`bubble`). What goes under the bubble is
  * EveryUI's, each place under the one before (`MessageLayout.under` says where along the row).
  *
  * A layout measures only from the message's edge (`edge`: the end edge for the person's own where they sit there,
  * `ConversationLook.ownAtEnd`, else the start), through `along`, which applies that edge and then the page's
  * direction, so no layout gets right to left wrong. */
final class Placing(val ctx: PieceCtx, across: () => Double, view: Container, val top: Double) {
  /** How wide the message's row is, as it changes. */
  def width: Double = across()

  /** The edge the message is laid out from. */
  val edge: Edge = if (ctx.self && ctx.conversation.ownAtEnd) Edge.End else Edge.Start

  /** Where something `length` long starts along the row (its left), `start` in from the message's edge: mirrored for
    * the end edge, then right to left (`ListRow.along`). */
  def along(start: Double, length: Double): Double =
    if (edge == Edge.End) ListRow.along(width - start - length, length, width) else ListRow.along(start, length, width)

  /** `v`, held by the message's view: taken apart with it. A layout's own values are made with it. */
  def own[T](v: Val[T]): Val[T] = view.own(v)

  // the pieces as they are now: the face is made again as the width crosses a phone's (`PieceCtx.narrow`)
  private[chat] var faceNow: Option[Component] = None
  private[chat] var headerNow: Option[Component] = None
  private[chat] var wordsNow: Option[Component] = None
  private[chat] var boxNow: Option[Component] = None
  private[chat] var faced: Boolean = false
  private[chat] var lineHeight: Val[Double] = Val(0.0)

  /** The face, where the message has one now. */
  def face: Option[Component] = faceNow
  /** The header (the name and time), where the message has one. */
  def header: Option[Component] = headerNow
  /** The words, as the words piece drew them (in `bubble`'s content). */
  def words: Component = wordsNow.get
  /** The box the bubble piece gave: what the actions beside the message sit by. */
  def bubble: Component = boxNow.get
  /** Whether the message has a face (as its face piece first drew it). */
  def hasFace: Boolean = faced
  /** Whether the face is small and in the header's line: on a phone (`PieceCtx.narrow`), where it has one. */
  def faceInLine: Boolean = ctx.narrow() && faced
}

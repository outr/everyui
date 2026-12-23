package everyui.chat

import everyui.component.{Component, Container}

/** What a message's bubble piece (`MessageParts.bubble`) is handed: the message (`piece`), what goes in the bubble
  * (`content`: its words, under the places over them, with the room inside a bubble about them,
  * `TranscriptLook.padX` and `padY`, as wide and tall as they are), and the time at its foot (`foot`). The piece gives
  * the box drawn round `content` (or `content` itself, drawn on); the actions beside a message sit by that box
  * (`MessageActions`), and the places under the bubble go under it.
  *
  * The foot's time sits in `content` at the words' trailing foot (in the room the last line leaves, else beside them,
  * else on a line of its own) unless the piece takes it: asking for `foot` takes it out of `content`, for the piece to
  * put where it likes. */
final class BoxCtx(val piece: PieceCtx, val content: Container, footOf: () => Option[Component]) {
  // whether EveryUI's own bubble paints the content in the message's tone (`paint`)
  private[chat] var painted: Boolean = false
  private[chat] var painter: () => Unit = () => ()

  /** The time at the message's foot, where it has one, taken out of `content` for the piece to place. */
  def foot: Option[Component] = footOf()

  /** `content` drawn in the message's tone as EveryUI's bubble is (`Transcript.bubbleTone`: its fill, and an edge where
    * it asks something or goes elsewhere), following it. */
  def paint(): Unit = if (!painted) {
    painted = true
    painter()
  }
}

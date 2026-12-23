package everyui.chat

import everyui.component.Component

/** How a transcript's messages are drawn and laid out (`Transcript.conversationLook`), beside the room its rows are laid
  * out with (`TranscriptLook`, `Transcript.defaults.look`): which is which is that a `TranscriptLook` holds sizes, this
  * the pieces and their places. It gives:
  *
  *  - `layout`: where a message's face, header and bubble go (`MessageLayout.bubbles`, `rows`, `inline`);
  *  - `ownAtEnd`: whether the person's own messages sit at the end edge (without their face and name), as in bubbles;
  *  - `face`, `header`, `bubble`, `foot`: each piece's drawing (`MessageParts`'s parts draw these until the app gives
  *    them a render of its own, which wins; decorators draw over either);
  *  - `room`: the room messages are laid out with, from the transcript's (`TranscriptLook`: their gaps, the room in a
  *    bubble); the other rows keep theirs;
  *  - `rows`: where every other kind of row sits (`RowPlaces`: tool calls, reasoning, notes, the day's separator,
  *    somebody at work, the app's cards), each keeping its own drawing;
  *  - `estimate`: about how tall an entry draws under this look in a transcript that wide, before it has (None: the
  *    transcript's own guess, `Transcript.estimate`), so a long conversation opens at its newest, and "Jump to latest"
  *    lands there, without the rows moving as they are drawn.
  *
  * `Transcript.looks` has three ready: `bubbles` (EveryUI's own, the transcript as it always was), `plainRows` and
  * `compact`. One is picked in a line and then changed:
  * {{{
  *   Transcript.conversationLook @= Transcript.looks.plainRows
  *   chat.transcript.conversationLook @= Transcript.looks.plainRows.copy(foot = c => MessagePieces.time(c, absolute = true))
  * }}} */
final case class ConversationLook(layout: MessageLayout, ownAtEnd: Boolean,
                                  face: PieceCtx => Component, header: PieceCtx => Component,
                                  bubble: BoxCtx => Component, foot: PieceCtx => Component,
                                  room: TranscriptLook => TranscriptLook = ConversationLook.sameRoom,
                                  estimate: (ChatEntry, Double) => Option[Double] = ConversationLook.noEstimate,
                                  rows: RowPlaces = RowPlaces.asIs)

object ConversationLook {
  /** The transcript's room as it is. */
  val sameRoom: TranscriptLook => TranscriptLook = t => t
  /** No guess of its own: the transcript's (`Transcript.estimate`). */
  val noEstimate: (ChatEntry, Double) => Option[Double] = (_, _) => None
}

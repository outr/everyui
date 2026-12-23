package everyui.chat

import everyui.component.Component
import everyui.seam.Part

/** The pieces a message is drawn of (`MessageView.parts`, every transcript's; a transcript's own, `messageParts`,
  * follows them), each a `Part` of its own: replacing or decorating one makes nothing of another again, and what the
  * message does (its words streaming in, selection, highlights, what it asks, its answers, reactions, actions, keys and
  * focus chain, its tone, the actions beside it) is EveryUI's whatever its pieces are.
  *
  *  - `face`: its author's face (`MessagePieces.face`: an `Avatar`, pressable), `MessagePieces.none` for none;
  *  - `header`: over a group's first (`MessagePieces.header`: the name and when it was said);
  *  - `words`: its words (`WordsCtx`; by default the transcript's `render`, Markdown with its mentions and highlights);
  *  - `bubble`: the box round its words (`BoxCtx`; `MessagePieces.bubble`, a rounded fill in its tone);
  *  - `foot`: the time at a grouped message's foot (`MessagePieces.foot`; `MessagePieces.none` for none).
  *
  * Each part's render is the conversation's look's piece (`ConversationLook`, `Transcript.conversationLook`) until the
  * app gives its own, which wins over the look; decorators draw over either. A part left as EveryUI made it costs
  * nothing over drawing its piece. */
final class MessageParts(val face: Part[PieceCtx] = new Part(MessagePieces.ownFace),
                         val header: Part[PieceCtx] = new Part(MessagePieces.ownHeader),
                         val words: Part[WordsCtx] = new Part(MessagePieces.ownWords),
                         val bubble: Part[BoxCtx] = new Part(MessagePieces.ownBubble),
                         val foot: Part[PieceCtx] = new Part(MessagePieces.ownFoot)) {
  /** `owner`'s parts, following these. */
  def derive(owner: Component): MessageParts =
    new MessageParts(face.derive(owner), header.derive(owner), words.derive(owner), bubble.derive(owner),
      foot.derive(owner))

  /** Every part, in the order a message is made of them. */
  def all: List[Part[?]] = List(face, header, words, bubble, foot)
}

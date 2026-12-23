package everyui.chat

import everyui.component.Component

/** Where a message's pieces sit in its view (`ConversationLook.layout`): its face, its header and the box its bubble
  * piece gave, and how wide its words may be. Each is bound once (`:=`) as the view is made, as positions always were,
  * and follows the width from then on; what goes under the box (what it asks, its answers, reactions, the meta line,
  * its actions, the app's places) stays EveryUI's, each under the one before, starting where `under` says.
  *
  * A layout measures from the message's edge alone (`Placing.along`), so right to left is never its concern.
  * `bubbles` is EveryUI's own (the transcript as it always was), `rows` the same without a side for the person's own
  * (plain rows), and `inline` the header at the start of the words' line (compact). */
trait MessageLayout {
  /** The header and the box bound where they go (`:=`), once. */
  def place(p: Placing): Unit

  /** `face`, made for the message (again, as the width crosses a phone's), bound where it goes. */
  def face(p: Placing, face: Component): Unit

  /** Where something `length` long under the box starts along the row (its left): what it asks, its answers, its
    * reactions, the meta line and the app's places under the bubble. */
  def under(p: Placing, length: Double): Double

  /** How wide the message's words may be. */
  def across(p: Placing): Double

  /** How tall the view is, the last place under the box ending `end` down it: `end`, unless something it placed is
    * lower. */
  def height(p: Placing, end: Double): Double = end

  /** Whether a face it places is in the header's line whatever the width, and so small (`TranscriptLook.smallAvatar`)
    * where the piece drawing it gives no size (`MessagePieces.face`): off, only on a phone. */
  def smallFace: Boolean = false
}

object MessageLayout {
  /** Bubbles: everybody else's at the start edge past their face's room, the header over them, the person's own at the
    * end edge; on a phone the face small at the start of the header's line. The transcript as it always was. */
  val bubbles: MessageLayout = new StackedLayout(ends = true)

  /** Plain rows: every message at the start edge, the face's room before it, its header over its words; on a phone the
    * face small at the start of the header's line, the words under it at the side margin. */
  val rows: MessageLayout = new StackedLayout(ends = false)

  /** Compact: the header at the start of the words' first line, the words after it (wrapped lines under the words, not
    * under the header), at the side margin; a face, where a piece draws one, before the header. Narrower than
    * `inlineNarrow` (a phone's) the header goes over the words, as it does in rows, so the words keep the width. */
  val inline: MessageLayout = new InlineLayout(() => inlineNarrow)

  /** Below this width a compact transcript (`inline`) puts the header over the words: 480, a phone held upright and a
    * little more (390 to 430 across), where a time and a name before the words leave them a few words a line. */
  val inlineNarrow: Double = 480.0
}

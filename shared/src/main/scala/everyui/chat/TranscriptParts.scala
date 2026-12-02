package everyui.chat

import everyui.component.Component
import everyui.seam.Part

/** What a transcript draws for its entries, each a `Part` handed the entry (`MessageCtx`): a message (`message`, with
  * EveryUI's own decorators "rail", the entry's rail down the row's start edge, and "highlights", its highlighted
  * passages marked in its words), a tool call (`activity`), and the turn header over the top edge (`turnHeader`,
  * handed the entry that starts the turn). The app's (`Transcript.parts`) and a transcript's own, which follows the
  * app's (`transcript.parts`). */
final class TranscriptParts(val message: Part[MessageCtx], val activity: Part[MessageCtx],
                            val turnHeader: Part[MessageCtx]) {
  /** `owner`'s parts, following these. */
  def derive(owner: Component): TranscriptParts =
    new TranscriptParts(message.derive(owner), activity.derive(owner), turnHeader.derive(owner))
}

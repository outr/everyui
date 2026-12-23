package everyui.chat

import everyui.component.Component
import everyui.seam.Part

/** What a transcript draws for its entries, each a `Part` handed the entry (`MessageCtx`): a message (`message`, with
  * EveryUI's own decorators "rail", the entry's rail down the row's start edge, and "highlights", its highlighted
  * passages marked in its words), a tool call (`activity`), the turn header over the top edge (`turnHeader`, handed the
  * entry that starts the turn), reasoning (`thinking`: `ThinkingView`), a note between entries (`marker`:
  * `MarkerView`), somebody at work (`working`: `WorkingView`, handed the marker the transcript keeps for them), the
  * app's own component (`custom`: `CustomView` round it), and what is drawn in the room kept before every row
  * (`gutter`: nothing, until the app draws something there, in `Transcript.gutterWidth`'s room), and the separator naming a
  * day (`day`, handed the day, `DayCtx`: a note, `MarkerView`; while it is as EveryUI made it a day's separator goes to
  * `marker` as it always did, so a marker part that tells days by `Grouping.isDay` draws them as before). The app's
  * (`Transcript.parts`) and a transcript's own, which follows the app's (`transcript.parts`). A message's own pieces
  * (its face, header, words, bubble and foot) are `MessageParts`. */
final class TranscriptParts(val message: Part[MessageCtx], val activity: Part[MessageCtx],
                            val turnHeader: Part[MessageCtx],
                            val thinking: Part[MessageCtx] = new Part(Transcript.ownThinking),
                            val marker: Part[MessageCtx] = new Part(Transcript.ownMarker),
                            val working: Part[MessageCtx] = new Part(Transcript.ownWorking),
                            val custom: Part[MessageCtx] = new Part(Transcript.ownCustom),
                            val gutter: Part[MessageCtx] = new Part(Transcript.noGutter),
                            val day: Part[DayCtx] = new Part(Transcript.ownDay)) {
  /** `owner`'s parts, following these. */
  def derive(owner: Component): TranscriptParts =
    new TranscriptParts(message.derive(owner), activity.derive(owner), turnHeader.derive(owner), thinking.derive(owner),
      marker.derive(owner), working.derive(owner), custom.derive(owner), gutter.derive(owner), day.derive(owner))
}

package everyui.chat

/** What the separator naming a day is handed (`TranscriptParts.day`): the day (`day`, as `ChatTime.dayOf` gives it,
  * "2026-12-23"), the separator's entry (`entry`, whose words are `said`), the words naming it as they stand
  * (`said`: "Today", "Yesterday", the date, following the clock), the transcript it is in, and how wide it may draw
  * (`width`: its row's, less the room kept for the rails). */
final class DayCtx(val day: String, val entry: ChatEntry.Marker, val transcript: Transcript, across: () => Double) {
  /** The words naming the day, as they stand: `ChatTime.dayName`, following the clock. */
  def said: reactify.Val[String] = entry.text

  /** How wide it may draw. */
  def width: Double = across()
}

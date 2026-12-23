package everyui.chat

/** Where each kind of row other than a message sits under a conversation's look (`ConversationLook.rows`, each a
  * `RowPlace`): tool calls (`activity`), reasoning (`thinking`), notes between entries (`marker`), the separator naming
  * a day (`day`), somebody at work (`working`) and the app's own components (`custom`, `ChatEntry.Custom`). A message
  * is placed by the look's layout (`ConversationLook.layout`). Each kind keeps its own drawing (its part,
  * `Transcript.parts`); this says where its row puts it. `asIs`, every one as it always was. */
final case class RowPlaces(activity: RowPlace = RowPlace.asIs, thinking: RowPlace = RowPlace.asIs,
                           marker: RowPlace = RowPlace.asIs, day: RowPlace = RowPlace.asIs,
                           working: RowPlace = RowPlace.asIs, custom: RowPlace = RowPlace.asIs) {
  /** Where a row for `entry` sits: a message's row as it is (its layout places it). */
  def of(entry: ChatEntry): RowPlace = entry match {
    case _: ChatEntry.Message => RowPlace.asIs
    case _: ChatEntry.Activity => activity
    case _: ChatEntry.Thinking => thinking
    case m: ChatEntry.Marker if Grouping.isDay(m) => day
    case m: ChatEntry.Marker if Grouping.isWork(m) => working
    case _: ChatEntry.Marker => marker
    case _: ChatEntry.Custom => custom
  }
}

object RowPlaces {
  /** Every row as it always was. */
  val asIs: RowPlaces = RowPlaces()
}

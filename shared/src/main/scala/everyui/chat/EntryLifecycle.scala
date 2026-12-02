package everyui.chat

/** How long what a transcript makes for an entry lives (`Transcript.entryLifecycle`): the app's own component of a
  * `ChatEntry.Custom`, a tool call's details.
  *
  *  - `evictable`: whether it may be let go once it has been out of sight for `Transcript.evictAfter` (made again from
  *    the entry as it next shows). Every entry, by default; an app whose component keeps what the person typed in it
  *    (and not in the app's state) says no for that one, and it is kept until it leaves the transcript.
  *  - `version`: what it was made for. Made once per id by default (`EntryLifecycle.once`: the same for every entry);
  *    where it gives something else than it did when the component was made (a card's content, the entry itself where
  *    the app puts a new one in under the same id), the component is made again in place, the next time the entries
  *    change or the row is drawn, or at once with `Transcript.remake`.
  *
  * {{{
  *   transcript.entryLifecycle @= EntryLifecycle(evictable = e => !typedCards.contains(e.id), version = e => e)
  * }}} */
final case class EntryLifecycle(evictable: ChatEntry => Boolean = EntryLifecycle.always,
                                version: ChatEntry => Any = EntryLifecycle.once)

object EntryLifecycle {
  /** Let go once out of sight long enough, every one. */
  val always: ChatEntry => Boolean = (_: ChatEntry) => true
  /** Made once per id: the same for every entry. */
  val once: ChatEntry => Any = (_: ChatEntry) => ()
  /** As EveryUI keeps an entry's component unless told otherwise. */
  val default: EntryLifecycle = EntryLifecycle()
}

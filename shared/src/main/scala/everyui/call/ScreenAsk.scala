package everyui.call

/** The platform asking which screen or window to share, where EveryUI answers rather than a browser (Qt:
  * `CallPrompts.screen`): `choose` one of `sources`, or `cancel()` (sharing refused, `MediaRefusal.ByPerson`), once;
  * anything after the first is nothing. */
final class ScreenAsk(val sources: Vector[ScreenSource], answer: Option[ScreenSource] => Unit) {
  private var answered = false

  /** Share `source`. */
  def choose(source: ScreenSource): Unit = tell(Some(source))

  /** Share nothing. */
  def cancel(): Unit = tell(None)

  private def tell(chosen: Option[ScreenSource]): Unit = if (!answered) {
    answered = true
    answer(chosen)
  }
}

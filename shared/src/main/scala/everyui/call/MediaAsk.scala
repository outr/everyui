package everyui.call

/** The platform asking whether the app may record from the microphone, film with the camera or both, where EveryUI
  * answers rather than a browser (Qt: `CallPrompts.permission`): `allow()` or `refuse()`, once; anything after the
  * first is nothing. */
final class MediaAsk(val microphone: Boolean, val camera: Boolean, answer: Boolean => Unit) {
  private var answered = false

  /** Let the app use them. */
  def allow(): Unit = tell(true)

  /** Refuse them: what asked hears `MediaRefusal.ByPerson`. */
  def refuse(): Unit = tell(false)

  private def tell(ok: Boolean): Unit = if (!answered) {
    answered = true
    answer(ok)
  }
}

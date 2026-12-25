package everyui.render

/** The field whose keyboard Android refused as the window had not the focus (`InputMethodManager.showSoftInput` shows
  * nothing for a window without it), to be asked for again, once, as the window gains it. Only that refusal is kept:
  * nobody types in a window without the focus or puts its keyboard away, so the next ask brings back no keyboard the
  * person dismissed. Apart from Android's classes (`F`, the field), so it is checked on the JVM (KeyboardAskSpec). */
private[everyui] final class KeyboardAsk[F <: AnyRef] {
  private var refused: Option[F] = None

  /** The keyboard was asked for `field`: whether Android took it (`shown`), and whether the window had the focus. */
  def asked(field: F, shown: Boolean, focused: Boolean): Unit =
    refused = if (shown || focused) None else Some(field)

  /** The window has the focus: the field to ask for again, if one was refused and still wants it. Told once. */
  def again(wants: F => Boolean): Option[F] = {
    val field = refused
    refused = None
    field.filter(wants)
  }
}

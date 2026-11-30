package everyui.event

import everyui.render.Platform

/** A key, pressed or released, the platform's own name for it ("a", "F5", "MediaTrackNext"), and the modifier keys held
  * with it. A remote has no modifiers: on the Roku and tvOS they are always false. */
case class KeyEvent(key: Key, name: String, ctrl: Boolean = false, meta: Boolean = false, alt: Boolean = false,
                    shift: Boolean = false) {
  /** The platform's shortcut modifier held, and not the other of Ctrl and Command: Command on a Mac, Ctrl elsewhere, as
    * `Chord(primary = true)` matches it. Ctrl on a Mac, and the Windows or Super key elsewhere, are not it. */
  def primary: Boolean = if (Platform.commandKey()) meta && !ctrl else ctrl && !meta
}

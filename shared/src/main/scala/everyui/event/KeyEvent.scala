package everyui.event

import everyui.render.Platform

/** A key, pressed or released, the platform's own name for it ("a", "F5", "MediaTrackNext"), and the modifier keys held
  * with it. A remote has no modifiers: on the Roku and tvOS they are always false.
  *
  * `name` is what the key types, so on a Mac Option and T is "†". `plain` is the letter or digit of such a key without
  * Option ("t"), where a chord of Alt and that key may take it, else "". `typed` is the character it types ("†", or
  * "Dead") where that comes before such a chord, else "": the one or the other as `Keymap.optionTyping` says. */
case class KeyEvent(key: Key, name: String, ctrl: Boolean = false, meta: Boolean = false, alt: Boolean = false,
                    shift: Boolean = false, plain: String = "", typed: String = "") {
  /** The platform's shortcut modifier held, and not the other of Ctrl and Command: Command on a Mac, Ctrl elsewhere, as
    * `Chord(primary = true)` matches it. Ctrl on a Mac, and the Windows or Super key elsewhere, are not it. */
  def primary: Boolean = if (Platform.commandKey()) meta && !ctrl else ctrl && !meta
}

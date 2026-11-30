package everyui.keymap

import reactify.*

/** Something an app does from the keyboard: an `id` to find and rebind it by, a `label` for a list of shortcuts, the
  * chords that run it and what it does. The label is read each time it is asked for, so one given as words of the
  * language in use (`Words.larger`, `TabGroups.closeWord`, an app's `Strings`) follows a change of language, in a
  * menu made after it and in anything bound to it. `chords` starts at the defaults and can be rebound (and `reset`);
  * `enabled` turns it off without unbinding it, and can follow whatever it depends on (`enabled := editor.dirty()`). */
class Command(val id: String, labelled: => String, val defaults: List[Chord], action: () => Unit) {
  /** What it is called, in the language in use where it is given as words of it. */
  def label: String = labelled
  val chords: Var[List[Chord]] = Var(defaults)
  val enabled: Var[Boolean] = Var(true)
  /** Whether its chords run it even while the keys are an embed's (an editor in the page): an app's own Ctrl+Shift+N,
    * say. Off, the default, it runs only outside embeds, and inside one only on a chord the embed leaves to the app
    * (`Keymap.embed`). */
  val inEmbeds: Var[Boolean] = Var(false)

  /** Run it, as its chord or a menu entry does. */
  def run(): Unit = action()

  /** Back to the chords it was made with. */
  def reset(): Unit = chords @= defaults

  /** Whether `e` runs it: enabled, and one of its chords. */
  def runsOn(e: everyui.event.KeyEvent): Boolean = enabled() && chords().exists(_.matches(e))

  /** Whether a double-tap of `modifier` ("Control", "Shift", "Alt", "Meta") runs it: enabled, and one of its chords. */
  def tappedBy(modifier: String): Boolean = enabled() && chords().exists(_.tapped == modifier)
}

package everyui.seam

import everyui.keymap.Chord

/** One of a component kind's keys as a command (`Keys`): `id` to rebind or unbind it by ("table.edit"), `label` for a
  * list of shortcuts (asked as it is shown, so it follows the language), the chords it starts with, and what it does
  * on a part `C`: None where it does not apply there (no row under the cursor, the start already reached), and the key
  * passes on as though it were not bound. `when` is where it applies at all, asked as a key comes (by default
  * everywhere): a command only off a remote (`!Platform.remoteNavigation()`), which a list of shortcuts leaves out
  * where it does not apply. */
final class KeyCommand[C](val id: String, val label: () => String, val defaults: List[Chord],
                          val run: C => Option[() => Unit], val when: () => Boolean = KeyCommand.everywhere)

object KeyCommand {
  /** Everywhere: a command's `when` by default. */
  val everywhere: () => Boolean = () => true
}

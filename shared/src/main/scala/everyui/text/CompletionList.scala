package everyui.text

import everyui.i18n.Words
import everyui.keymap.Chord
import everyui.seam.{KeyCommand, Keys}

/** A field's list of completions while it shows, as its key commands (`CompletionList.keys`) act on it, the field
  * keeping the focus and the caret. */
trait CompletionList {
  /** The row after the lit one lit, round from the last to the first; or the one before, round from the first. */
  def lightNext(): Unit
  def lightPrevious(): Unit
  /** The lit row chosen. */
  def chooseLit(): Unit
  /** The list closed, and only the list: nothing else hears the key (a dialog the field is in stays). */
  def close(): Unit
  /** The lit row's action that removes it (`everyui.chat.CompletionAction.removes`), where it has one. */
  def removeLit: Option[() => Unit]
}

object CompletionList {
  private def command(id: String, word: String, chords: String*)(run: CompletionList => Unit): KeyCommand[CompletionList] =
    new KeyCommand[CompletionList](id, () => Words(word), chords.toList.map(Chord.parse), l => Some(() => run(l)))

  /** Every field's list of completions' keys while it shows (`everyui.seam.Keys`), kept from the platform's field and
    * from the focus layer: Down and Up move the lit row ("completion.next", "completion.previous"), Enter and Tab choose
    * it ("completion.choose"), Escape closes the list and nothing else ("completion.close"), and Shift+Delete runs the
    * lit row's action that removes it, where it has one, as a browser's own suggestions are removed (on a Mac's keyboard
    * Shift+Fn+Delete; "completion.remove"). Any other key is the field's (Home and End move its caret, letters type). */
  val keys: Keys[CompletionList] = Keys[CompletionList](
    command("completion.next", "keys.down", "ArrowDown")(_.lightNext()),
    command("completion.previous", "keys.up", "ArrowUp")(_.lightPrevious()),
    command("completion.choose", "keys.choose", "Enter", "Tab")(_.chooseLit()),
    command("completion.close", "keys.close", "Escape")(_.close()),
    new KeyCommand[CompletionList]("completion.remove", () => Words("keys.remove"), List(Chord.parse("Shift+Delete")),
      l => l.removeLit))
}

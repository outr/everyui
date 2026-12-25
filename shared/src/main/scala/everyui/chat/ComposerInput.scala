package everyui.chat

import everyui.component.Component
import reactify.*

/** Where a [[Composer]]'s message is written, as the composer talks to it: a box of plain lines (its `field`), or a rich
  * one that shows formatting as formatting (`ComposerRichField`, with `Composer.rich`). The composer places `view` in its
  * card, keeps `value` and its `text` the same, and asks it where the caret is to look for completions and to put them
  * in, so everything it does (completions, emoji, the suggestion, the queue, sending) is the same whichever it is. */
trait ComposerInput {
  /** What the composer places in its card. */
  def view: Component
  /** What the focus lands on to type: the field, or the editor's surface. */
  def stop: Component
  /** What is written: plain words, or a rich field's Markdown. */
  def value: Var[String]
  /** Whether the focus is on it. */
  def inFocus: Val[Boolean]
  /** How tall its lines ask it to be, its room about them with them. */
  def lines: Val[Double]
  /** Where its words stand in it, where that is not the room a composer's field has (`ComposerGeometry.fieldPad` on every
    * side): what the suggestion is drawn by, in the words' place. */
  def inset: Option[ComposerInset] = None
  /** Whether it is being typed in (the caret in it; where the keyboard is on the screen, that up). */
  def editing: Boolean
  /** It given the focus to type in, the keyboard up where it is on the screen. */
  def edit(): Unit
  /** Whether the caret is at its very start, nothing chosen. */
  def atStart: Boolean
  /** Whether the caret is in a list, a quote or a block of code, where Shift+Enter goes on with it (`goOn`) while Enter
    * sends, and Enter goes on with it where it does not send. */
  def inBlock: Boolean
  /** The list, the quote or the block of code the caret is in gone on with, as Enter does there where it does not send:
    * the next item (numbered or bulleted; an empty one ending the list), the quote going on (an empty line of it ending
    * it), a new line of the code. Where it is in none, a new line, the default. */
  def goOn(): Unit = insert("\n")
  /** The words the caret is in, and where in them. */
  def spot: ComposerSpot
  /** `from` to `to` in the words of `spot` replaced by `words`, the caret then at `caret` in them: as the app's change,
    * never made emoji as typing is (a completion put in a word's place). */
  def replace(from: Int, to: Int, words: String, caret: Int): Unit
  /** `words` put in at the caret, in place of what is chosen, the caret after them. */
  def insert(words: String): Unit
  /** The caret put at the end. */
  def caretToEnd(): Unit
  /** What is written, as it is sent: a face it ends with made its emoji where faces are made. */
  def sent(): String
}

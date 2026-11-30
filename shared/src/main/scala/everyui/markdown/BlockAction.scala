package everyui.markdown

import everyui.font.MaterialIcon
import everyui.i18n.Words
import everyui.render.Platform

/** Something done to a block of a `MarkdownView` from the buttons in its corner (`MarkdownView.blockActions`): a
  * glyph, what it does (its tooltip, and what a screen reader says of it unless `spoken` says otherwise) and the doing.
  * `run` is handed a `finished` to call, at once or later (an action that waits on the clipboard, a server), with
  * whether it worked; where it did and the action says what it has `done` ("Copied"), the glyph is a tick for a moment
  * with those words as its tooltip, and a screen reader reads them out. Its words are read as they are shown, so
  * words given as `Words` follow a change of language.
  *
  * {{{
  *   // "Run" on every Scala block, beside its Copy
  *   MarkdownView.blockActions @= MarkdownView.blockActions.get :+ { (b: MarkdownBlock) =>
  *     b.block match {
  *       case MdBlock.CodeBlock("scala", code, true) =>
  *         List(BlockAction.now(MaterialIcon.PlayArrow, "Run", done = "Started")(() => repl.run(code)))
  *       case _ => Nil
  *     }
  *   }
  * }}} */
final class BlockAction(val icon: MaterialIcon, labelled: => String, val run: (Boolean => Unit) => Unit,
                        doneWords: => String = "", spokenWords: => String = "") {
  /** What it does: its tooltip, and its name to a screen reader unless `spoken` is given. */
  def label: String = labelled
  /** What is said once it has worked ("Copied"); "" for nothing. */
  def done: String = doneWords
  /** Its name to a screen reader, where that is not its label; "" for its label. */
  def spoken: String = spokenWords
}

object BlockAction {
  /** An action: its glyph, what it does, the doing, what it says once done and its name to a screen reader. */
  def apply(icon: MaterialIcon, label: => String, run: (Boolean => Unit) => Unit, done: => String = "",
            spoken: => String = ""): BlockAction = new BlockAction(icon, label, run, done, spoken)

  /** An action done at once, which always works. */
  def now(icon: MaterialIcon, label: => String, done: => String = "", spoken: => String = "")(
    action: () => Unit): BlockAction =
    BlockAction(icon, label, finished => {
      action()
      finished(true)
    }, done, spoken)

  /** `text` on the clipboard, then `finished` told whether it is there (`Clipboard.copyThen`). */
  def copy(text: String, finished: Boolean => Unit): Unit = Platform.copyThen(text, finished)

  /** A code block's Copy, where the platform has a clipboard: its code as it is (a terminal's without its escapes,
    * `CodeBlockView.plain`), "Copied" said once it is on the clipboard. */
  val copyCode: MarkdownBlock => List[BlockAction] = b =>
    if (b.kind != BlockKind.Code || !Platform.clipboard()) Nil
    else List(BlockAction(MaterialIcon.ContentCopy, Words("markdown.copy"), finished => copy(code(b), finished),
      Words("markdown.copied")))

  // a code block's code as it is now, as its Copy puts it
  private def code(b: MarkdownBlock): String = b.block match {
    case MdBlock.CodeBlock(language, code, _) => CodeBlockView.plain(language, code)
    case _ => ""
  }

  /** A quote's Copy quote, where the platform has a clipboard: its words as plain prose (`MarkdownBlock.plain`: no `>`,
    * no marks, its paragraphs a blank line apart, a quote in it its words, a list's items "- ", code its lines),
    * "Copied" said once it is on the clipboard. Only the outermost quote has it; one inside is copied with it. */
  val copyQuote: MarkdownBlock => List[BlockAction] = b =>
    if (b.kind != BlockKind.Quote || b.inside(BlockKind.Quote) || !Platform.clipboard()) Nil
    else List(BlockAction(MaterialIcon.ContentCopy, Words("markdown.copyQuote"), finished => copy(b.plain, finished),
      Words("markdown.copied")))

  /** EveryUI's own: a code block's Copy and a quote's Copy quote. */
  val defaults: List[MarkdownBlock => List[BlockAction]] = List(copyCode, copyQuote)
}

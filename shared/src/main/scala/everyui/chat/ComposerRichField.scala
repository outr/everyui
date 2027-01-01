package everyui.chat

import everyui.Color
import everyui.component.{Component, Container}
import everyui.dialog.Dialogs
import everyui.render.Platform
import everyui.rich.{BlockKind, FormatBar, Mark, RichDoc, RichLook, RichPos, RichRange, RichTextEditor}
import reactify.*

/** A [[Composer]]'s rich field (`Composer.rich`): a [[RichTextEditor]] showing formatting as formatting, whose document
  * is the message, written as Markdown as a person types it (`RichDoc.typed`: a line break a new line, as a box of plain
  * lines sends it), so what the app hears through `onSend`, the queue and a draft is Markdown as it always was, now
  * formatted. Put back (`value`, a draft taken out of the queue to edit), Markdown is read into the document. Where the
  * platform has no editing surface of its own (`Platform.richEditing` off: Android, the desktop and a television, for
  * now) the document is edited as its Markdown in a text area, and `value` is what is written there, as it was written.
  *
  * Its toolbar's commands are the editor's; a link's address is asked for in a small dialog (`askLink`), as Primary+K
  * asks. */
class ComposerRichField(minimum: Double, maximum: Double, points: Double, width: Double = 300.0)
  extends Container with ComposerInput {
  /** The editor. */
  val editor: RichTextEditor = new RichTextEditor(RichDoc.empty, width, minimum, maximum, grow = true)
  /** What is written, both ways: Markdown as typed (`RichDoc.typed`). */
  val value: Var[String] = own(Var(""))
  /** What the empty field says. */
  val hint: Var[String] = own(Var(""))
  // out of use (`disabled`): what it holds shows, and it takes no typing

  // a change of the document being written into `value`, not to be read back in
  private var writing = false

  // its words with room about them to a line's box (`RichLook.lineBox`), as the plain field's have: the last line kept
  // level with the controls as it grows
  editor.look := RichLook.themed(points).copy(lineBox = minimum)
  editor.placeholder := hint()
  editor.readOnly := disabled()
  editor.size.width := size.width()
  size.width @= width
  size.height := editor.size.height()
  editor.area match {
    // edited as its Markdown: what is written there is the message, as it was written, both ways; drawn on the
    // composer's card as its plain field is, with no box of its own
    case Some(a) =>
      a.borderWidth @= 0.0
      a.backgroundColor @= Color.Clear
      a.hint := hint()
      a.disabled := disabled()
      a.field.foreach(_.disabled := disabled())
      value @= a.value()
      a.value.attach(v => if (value() != v) value @= v)
      value.attach(v => if (a.value() != v) a.value @= v)
    // on the platform's surface: the document as Markdown, and Markdown put back read into it, the caret at its end
    case None =>
      value @= editor.document().typed
      editor.document.attach { d =>
        val t = d.typed
        if (value() != t) {
          writing = true
          try value @= t finally writing = false
        }
      }
      value.attach(v => if (!writing && editor.document().typed != v) editor.setTyped(v, atEnd = true))
  }
  children += editor
  // Primary+K, from the editor's own keys, asks as the toolbar's Link does
  editor.linkAsked.attach(r => askLink(r))

  /** An address asked for in a small dialog (`Dialogs.prompt`), the link there already its start: made a link of `range`
    * where something is chosen, an empty one taking the link off; with nothing chosen, put in at the caret as words of
    * its own, linked. The editor has the focus again once it is answered. */
  def askLink(range: RichRange = editor.selection()): Unit = {
    val was = Mark.link(editor.document().marksIn(range)).getOrElse("")
    Dialogs.prompt(FormatBar.addLink, was, "https://").map { answer =>
      answer.foreach(href => link(range, href.trim))
      editor.focus()
    }.start()
  }

  /** `href` made a link of `range`, or taken off where it is empty; at a caret, put in as words of its own, linked to
    * itself (as an autolink, `<https://…>`, where the document is edited as its Markdown). */
  def link(range: RichRange, href: String): Unit =
    if (!range.collapsed) editor.setLink(if (href.isEmpty) None else Some(href), range)
    else if (href.nonEmpty) editor.area match {
      case Some(a) => a.field.foreach { f =>
        val at = f.caret
        f.replace(at, at, "<" + href + ">")
      }
      case None => editor.insertLink(range, href)
    }

  // ---- as the composer asks it (`ComposerInput`) ----

  def view: Component = this
  def stop: Component = editor.typedIn
  def inFocus: Val[Boolean] = editor.typing
  def lines: Val[Double] = editor.size.height
  // the platform's surface has no room at its sides, and a line of words at the middle of a line's box (WebRichEditor:
  // `look`, and WritingBox on an iPhone); a text area has a field's room, as the plain one
  override def inset: Option[ComposerInset] =
    if (editor.area.nonEmpty) None
    else Some(ComposerInset(0.0, math.max(0.0, (minimum - points * RichLook.lineSpan) / 2.0), RichLook.lineSpan))
  def editing: Boolean = editor.area match {
    case Some(a) => a.editing()
    case None => editor.typing()
  }
  def edit(): Unit = {
    editor.focus()
    editor.area.foreach(_.editing @= true)
  }
  def atStart: Boolean = editor.area match {
    case Some(a) => a.field.exists(f => f.selection.start == 0 && f.selection.end == 0)
    case None => editor.selection() == RichRange.at(RichPos(0, 0))
  }
  // read from the Markdown where it is edited as Markdown: a list item's or a quote's marker on the caret's line, or a
  // fence still open above it, as the document's place for a caret on a blank line after a list is still the list's end
  def inBlock: Boolean = editor.area match {
    case Some(a) =>
      val words = a.value()
      val caret = math.max(0, math.min(a.field.map(_.caret).getOrElse(words.length), words.length))
      val lineStart = if (caret <= 0) 0 else words.lastIndexOf("\n", caret - 1) + 1
      val listed = RichTextEditor.marker(words.substring(lineStart, caret)).nonEmpty
      var fences = 0
      var from = 0
      while (from < lineStart) {
        val end = words.indexOf("\n", from)
        val stop = if (end < 0 || end > lineStart) lineStart else end
        if (words.substring(from, stop).trim.startsWith("```")) fences += 1
        from = stop + 1
      }
      listed || fences % 2 == 1
    case None => editor.blockKind() match {
      case BlockKind.Bullet(_) | BlockKind.Numbered(_) | BlockKind.Quote | BlockKind.Code(_) => true
      case _ => false
    }
  }
  // Shift+Enter there, where Enter sends: what the editor's own Enter does (`RichTextEditor.enter`)
  override def goOn(): Unit = editor.enter()
  def spot: ComposerSpot = editor.area match {
    case Some(a) => ComposerSpot(a.value(), a.field.map(_.caret).getOrElse(a.value().length), first = true)
    case None =>
      val d = editor.document()
      val at = d.clamp(editor.selection().end)
      ComposerSpot(d.block(at.block).text, at.offset, at.block == 0)
  }
  def replace(from: Int, to: Int, words: String, caret: Int): Unit = editor.area match {
    case Some(a) =>
      val now = a.value()
      val start = math.max(0, math.min(from, now.length))
      val end = math.max(start, math.min(to, now.length))
      a.value @= now.substring(0, start) + words + now.substring(end)
      a.field.foreach(f => Platform.later(() => f.moveCaret(caret)))
    case None =>
      val block = editor.document().clamp(editor.selection().end).block
      editor.replace(RichRange(RichPos(block, from), RichPos(block, to)), words)
      if (caret != from + words.length) editor.select(RichRange.at(editor.document().clamp(RichPos(block, caret))))
  }
  def insert(words: String): Unit = editor.area match {
    case Some(a) =>
      val chosen = a.field.map(_.selection)
      val start = chosen.map(_.start).getOrElse(a.value().length)
      val end = chosen.map(_.end).getOrElse(a.value().length)
      replace(start, end, words, start + words.length)
    case None => editor.replace(editor.selection(), words)
  }
  def caretToEnd(): Unit = editor.area match {
    case Some(a) => a.field.foreach(f => Platform.later(() => f.moveCaret(a.value().length)))
    case None => editor.select(RichRange.at(editor.document().end))
  }
  def sent(): String = {
    editor.convertForSend()
    value()
  }

  override def focus(): Unit = editor.focus()

  override def kind: String = "ComposerRichField"
}

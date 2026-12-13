package everyui.rich

import everyui.chat.{Completion, CompletionPopup, TriggerWord}
import everyui.event.KeyEvent
import everyui.render.Platform
import everyui.text.{CompletionList, EmojiTyping}
import everyui.theme.Theme
import reactify.*

/** The rich editor's list of emoji for a name being typed on its own surface (`RichTextEditor.emojiShortcodes`), as a
  * field's is (`everyui.text.FieldCompletion`'s `named`): a colon and two letters of a name at the caret, in plain words
  * (`RichEmojiTyping.plainIn`), list the emoji whose names start with them (`EmojiTyping.completions`) under the editor
  * (over it where there is no room under it), and the one chosen goes in the name's place with a space after it
  * (`put`: the range, the words, and where in its block the caret goes). Its keys are every field's list's
  * (`CompletionList.keys`), taken before the editor's own while it shows. It closes as the surface loses the focus, on
  * Escape, and once no name is being typed. */
private[rich] class RichEmojiCompletion(editor: RichTextEditor, surface: RichSurface,
                                        put: (RichRange, String, Int) => Unit) extends CompletionList {
  private val lit: Var[Int] = Var(0)
  private var shown: Vector[Completion] = Vector.empty
  private var popup: Option[CompletionPopup] = None
  // the name the list is for: its block, and the word in that block's words
  private var block = 0
  private var word: Option[TriggerWord] = None
  // the room it keeps from the window's edges and its gap from the editor (`Theme.density`), read as it is made
  private val margin: Double = Theme.density().of(8.0)
  private val gap: Double = Theme.density().of(4.0)

  editor.document.attach(_ => Platform.later(() => lookup()))
  editor.selection.attach(_ => Platform.later(() => lookup()))
  surface.focused.attach(f => if (!f) close())

  // the name being typed at the caret listed, where names are made and the surface is being typed in
  private def lookup(): Unit = {
    val range = editor.selection()
    val d = editor.document()
    val at = d.clamp(range.end)
    val b = d.blocks(at.block)
    val found = if (!editor.emojiShortcodes() || editor.readOnly() || !surface.focused() || !range.collapsed) None
      else EmojiTyping.nameAt(b.text, at.offset).filter(w =>
        RichEmojiTyping.plainIn(d, RichEmojiTyping.flatAt(d, RichPos(at.block, w.start)), w.end - w.start))
    found match {
      case Some(w) =>
        if (!(word.contains(w) && block == at.block && popup.nonEmpty)) {
          block = at.block
          word = Some(w)
          show(EmojiTyping.completions(w.prefix))
        }
      case None => if (popup.nonEmpty || word.nonEmpty) close()
    }
  }

  // `found` listed under the editor, the first lit
  private def show(found: Vector[Completion]): Unit = {
    drop()
    if (found.isEmpty) close()
    else {
      shown = found
      lit @= 0
      val p = new CompletionPopup(found, lit, editor.size.width())
      val root = editor.window.root
      root.children += p
      p.position.left := math.max(0.0, math.min(editor.absoluteLeft, root.size.width() - p.size.width()))
      p.position.top := {
        val top = editor.absoluteTop
        val under = top + editor.size.height() + gap
        val over = top - p.size.height() - gap
        // under it where it fits there, else over it where it fits, else on the side with more room
        val below = root.size.height() - margin - under
        if (p.size.height() <= below || (over < margin && below >= top)) under else math.max(margin, over)
      }
      p.chosen.attach(i => choose(i))
      popup = Some(p)
    }
  }

  /** Whether `e` was a key the list takes while it shows (`CompletionList.keys`), done: the editor's own keys and the
    * surface's typing never see it. */
  def key(e: KeyEvent): Boolean =
    if (popup.isEmpty || Platform.keyComposing()) false
    else CompletionList.keys.find(e, this) match {
      case Some(f) =>
        f()
        true
      case None => false
    }

  def lightNext(): Unit = lit @= everyui.text.CompletionKey.step(lit(), shown.length, forward = true)
  def lightPrevious(): Unit = lit @= everyui.text.CompletionKey.step(lit(), shown.length, forward = false)
  def chooseLit(): Unit = choose(lit())
  def removeLit: Option[() => Unit] = None

  // the emoji at `i` in the name's place, a space after it unless one follows, the caret past that space
  private def choose(i: Int): Unit = {
    val chosen = if (i >= 0 && i < shown.length) Some(shown(i)) else None
    val w = word
    val at = block
    close()
    chosen.foreach { c =>
      w.foreach { t =>
        val words = editor.document().block(at).text
        val spaced = t.end < words.length && (words.charAt(t.end) == ' ' || words.charAt(t.end) == '\n')
        put(RichRange(RichPos(at, t.start), RichPos(at, t.end)), if (spaced) c.insert else c.insert + " ",
          t.start + c.insert.length + 1)
        surface.focus()
      }
    }
  }

  /** The list closed. */
  def close(): Unit = {
    word = None
    shown = Vector.empty
    drop()
  }

  private def drop(): Unit = {
    popup.foreach { p =>
      editor.window.root.children -= p
      p.dispose()
    }
    popup = None
  }
}

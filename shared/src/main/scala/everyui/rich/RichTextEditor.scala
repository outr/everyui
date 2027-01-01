package everyui.rich

import everyui.async.Task
import everyui.component.{Component, Container, InputView, TextView}
import everyui.component.types.{PasteAction, Semantics}
import everyui.event.{Key, KeyEvent}
import everyui.file.PickedFile
import everyui.i18n.Words
import everyui.theme.Theme
import everyui.focus.Focus
import everyui.keymap.Chord
import everyui.render.Platform
import everyui.seam.KeyCommand
import everyui.text.TextArea
import reactify.*

/** A rich document edited in place (`RichDoc`): words with their marks, headings, lists, quotes, code, rules and
  * pictures, on the platform's own editing surface (`Platform.richEditing`: the web's, an
  * iPhone's and an iPad's), so its caret, its selection, its input methods, its spell check and its dictation are the
  * platform's. Every change it says (`RichInput`) is made to the document here, the same on every platform, and drawn again; the platform never edits the document itself.
  * The app draws its own toolbar: the commands (`toggleMark`, `setLink`, `setKind`, `indent`, `insertImage`, `undo`,
  * `redo`) and what is on where the caret is (`marks`, `blockKind`) are for it.
  *
  * Its keys: Primary+B, I and U a mark, Primary+Shift+X strikes words through and Primary+E makes them code, Primary+K
  * asks the app for a link (`linkAsked`), Primary+Z and Primary+Shift+Z (or Y) undo and redo, Tab and Shift+Tab nest a
  * list item further in and out (elsewhere they move the focus on), Enter splits a block (an empty list item or quote
  * ends it; in code it is a new line, and on an empty last line ends the code) and Shift+Enter breaks a line. Typed at
  * a paragraph's start, "- " makes a bulleted item, "1. " a numbered one, "> " a quote, "```" code and "# " to "### " a
  * heading. What holds it can take keys before it (`firstKeys`: a composer's Enter that sends), and have what Enter does
  * done by another key (`enter`: a composer's Shift+Enter going on with a list).
  *
  * A paste of HTML is read as the document's blocks and marks (`RichDoc.fromHtml`), else as plain lines, through
  * `pasting` where the app gives one; a picture pasted or dropped is handed to `pictures` for an address to show it
  * from (by default its bytes as a source of their own: `Files.source`). It is as tall as what it holds between
  * `minHeight` and `maxHeight` with `grow`, scrolling beyond; `minHeight` without. The height follows its words both
  * ways: lines, a suggestion or a document set grow it, and it is shorter again as they go. A single line in a box about
  * a line tall sits at the box's middle, as a field's line does; more, or a taller box, from the top. Given a line's box
  * (`RichLook.lineBox`, a composer's), its words have room above and below as a field's do: one line is the box's
  * height at its middle, and grown, the last line stays as far from the bottom, level with what is beside it.
  *
  * Where the platform has no editing surface of its own yet (`Platform.richEditing` false: Android, the desktop
  * and a television, for now), the document is edited as its Markdown in a text area, read back as it changes. What the
  * person chooses in it is followed as the document's places (`selection`), so a toolbar's state and commands are the same there: a mark
  * toggled with nothing chosen puts its delimiters in at the caret (`**|**`), and Enter on a list item or a quote
  * begins the next (an empty one ends it), as on the surface.
  *
  * {{{
  *   val editor = new RichTextEditor(RichDoc.fromMarkdown(draft), width = 560.0)
  *   bold.selected := editor.marks().contains(Mark.Bold)
  *   bold.event.click.attach(_ => editor.toggleMark(Mark.Bold))
  *   send(editor.document().markdown, editor.document().html)
  * }}} */
class RichTextEditor(initial: RichDoc = RichDoc.empty, width: Double = 480.0, val minHeight: Double = 96.0,
                     val maxHeight: Double = 360.0, grow: Boolean = true) extends Container {
  private val start: RichDoc = initial
  /** The document, both ways: what is edited, and what the app sets. */
  val document: Var[RichDoc] = own(Var(start))
  /** What is chosen, or the caret, in the document's places. */
  val selection: Var[RichRange] = own(Var(RichRange.at(RichPos(0, 0))))
  /** Shows the document, to be chosen and copied, but not changed. */
  val readOnly: Var[Boolean] = own(Var(false))
  /** What shows while it is empty. */
  val placeholder: Var[String] = own(Var(""))
  /** How it is drawn: the theme's, followed as it changes, until the app sets its own. */
  val look: Var[RichLook] = own(Var(RichLook.themed()))
  /** A pasted document made what the app wants it to be (marks taken off, pictures left out) before it lands; None
    * lets it land as it is. */
  val pasting: Var[Option[RichDoc => RichDoc]] = own(Var(None))
  /** A picture pasted or dropped (its type and bytes), made a picture to show: stored by the app, and the address it
    * gives back; None leaves it out. By default the bytes as a source of their own (`Files.source`). */
  val pictures: Var[(String, Array[Byte]) => Task[Option[RichImage]]] =
    own(Var((mime: String, bytes: Array[Byte]) => Task.pure(Some(RichImage(everyui.file.Files.source(bytes, mime))))))
  /** What a paste of words becomes before it lands, asked with its plain words (as a field's `InputView.pasted`): they
    * land (read as HTML where the clipboard has it), other words land in their place as plain words, or nothing does (a
    * composer taking a long paste as a file). None, the default, lets every paste land. */
  val pastedText: Var[Option[String => PasteAction]] = own(Var(None))
  /** Where a paste's pictures and files go in place of the document (as a field's `InputView.pastedFiles`: a composer's
    * attachments), each as a file, a picture with no name of its own named as `InputView.defaults.pasteName` says. None,
    * the default, puts pictures in the document (`pictures`). */
  val pastedFiles: Var[Option[PickedFile => Unit]] = own(Var(None))
  /** Primary+K, with what is chosen: for the app to ask for an address and `setLink` it. */
  val linkAsked: Channel[RichRange] = Channel[RichRange]
  /** A link pressed: with Primary held while editing, or any press while read-only. */
  val linkPressed: Channel[String] = Channel[String]
  /** A suggestion of what comes next, as Markdown: a reply drafted for an empty message, the end of a sentence being
    * written. It is drawn dimmed after the caret and is never the document's, the caret and the focus left where they
    * are, and a screen reader is told of it. Tab, `acceptSuggestion()`, or the Accept chip where there is no Tab to
    * press (a phone) makes it the document's, one undo taking it back. Anything else typed, deleted or pasted, the
    * caret moved, Escape, or the app setting None, puts it away. Where the platform edits the document as its Markdown
    * (`Platform.richEditing` off), the chip alone offers it, and takes it at the end. */
  val suggestion: Var[Option[String]] = own(Var(None))
  /** Each suggestion taken, its Markdown. */
  val suggestionAccepted: Channel[String] = Channel[String]
  /** Whether an emoji's name typed between colons (`:tada:`) becomes the emoji as its closing colon is typed, with a
    * list of the emoji whose names start with what follows a colon, after two letters; and a Backspace straight after
    * one puts the name back. As a [[everyui.text.TextArea]]'s `emojiShortcodes` does, by the same rules: only what is
    * typed (never the document the app sets, a suggestion taken, a picture put in or a paste), never while an input
    * method is still composing, and never in code (a code span or block), a link's words or address, an address or
    * beside a picture. The emoji keeps the marks of the name it replaces. Off, the default. */
  val emojiShortcodes: Var[Boolean] = own(Var(false))
  /** Whether a face typed in letters (`:)`, `;)`, `:D`, `<3`: `everyui.emoji.Emoji.faces`) becomes its emoji as a space
    * or a new line is typed after it, where it stands alone as a word; a Backspace straight after puts back what was
    * typed, and that spot is left as it is from then on. By the rules `emojiShortcodes` follows; and a face the
    * document ends with is made its emoji as it is sent (`convertForSend`), but for one pasted. Off, the default. */
  val emoticons: Var[Boolean] = own(Var(false))
  /** Whether its own list of emoji shows for a name being typed (`emojiShortcodes`): on, the default; off where what
    * holds it lists them itself among its own completions (a composer's). Set before names are turned on. */
  val listsEmoji: Var[Boolean] = own(Var(true))
  /** Keys asked before its own, as each comes while it is typed in: what the function gives is run and the key goes no
    * further (a composer's Enter that sends, its list of completions' arrows). None, the default, asks nothing. */
  val firstKeys: Var[Option[KeyEvent => Option[() => Unit]]] = own(Var(None))

  // the marks the next words typed are given, toggled at a caret before they are typed; gone as the caret moves
  private val pendingMarks: Var[Option[Set[Mark]]] = own(Var(None))
  /** The marks where the caret is, or every chosen character has: what a toolbar shows as on. */
  val marks: Val[Set[Mark]] = own(Val(pendingMarks().getOrElse(document().marksIn(selection()))))
  /** The kind of block the caret is in: what a toolbar shows as chosen. */
  val blockKind: Val[BlockKind] = own(Val(document().block(document().clamp(selection().start).block).kind))

  // undo's steps: each document and its selection, `at` the one showing
  private var steps: Vector[(RichDoc, RichRange)] = Vector(start -> RichRange.at(RichPos(0, 0)))
  private var at = 0
  private var lastTyped = 0.0
  private val undoable: Var[Boolean] = own(Var(false))
  private val redoable: Var[Boolean] = own(Var(false))
  /** Whether there is a change to undo, or one undone to redo. */
  val canUndo: Val[Boolean] = undoable
  val canRedo: Val[Boolean] = redoable

  private val rich = Platform.richEditing()
  private val surface: Option[RichSurface] = if (rich) Some(new RichSurface(() => selection())) else None
  private val markdownArea: Option[TextArea] =
    if (rich) None else Some(new TextArea(width = width, grow = grow, minHeight = minHeight, maxHeight = maxHeight) {
      // the keys asked first (`firstKeys`), then the marks' and a link's of its own, and Enter going on with a list
      override def keysFor(e: KeyEvent): Option[() => Unit] = areaKeys(e)
    })
  // (a press given straight to the text area: through the focus layer, a command runs where `keysFor` finds it)
  markdownArea.foreach(a => a.event.key.down.attach(e => areaKeys(e).foreach(f => f())))

  /** The text area its Markdown is edited in, where the platform has no editing surface of its own. */
  private[everyui] def area: Option[TextArea] = markdownArea
  /** What is typed in and given the focus: the platform's editing surface, or the text area its Markdown is edited in. */
  private[everyui] def typedIn: Component = surface.getOrElse(markdownArea.get)
  /** Whether it is being typed in: the focus on its surface, or its text area. */
  val typing: Val[Boolean] = own(Val(surface.exists(_.focused()) || markdownArea.exists(_.focused())))
  // in the text area: whether `selection` is what the person chose there (else what the app chose, `select`), and
  // whether a command on it is being written in, to choose the same words again in what it writes
  private var chosenInArea = false
  private var remap = false
  // while the app sets the whole document with the caret at its end (`setMarkdown` or `setTyped` atEnd)
  private var settingAtEnd = false

  // emoji made as the document is typed on the surface (`emojiShortcodes`, `emoticons`: `RichEmojiTyping`), and its
  // list of emoji for a name being typed, made the first time names are turned on. Where the document is edited as its
  // Markdown, the text area makes them, and lists them, itself
  private val emoji: Option[RichEmojiTyping] = if (rich) Some(new RichEmojiTyping(start)) else None
  private var emojiList: Option[RichEmojiCompletion] = None

  size.width @= width
  surface.foreach { s =>
    s.size.width := size.width()
    s.size.height := size.height()
    size.height @= minHeight
    s.node.onRichInput(heard)
    // its keys as commands (`RichTextEditor.keys`), which the surface asks before it types a press; while its list of
    // emoji shows, the list's keys first
    s.node.onRichKeys(e => if (emojiList.exists(_.key(e))) true
      else firstKeys().flatMap(f => f(e)).orElse(keys.find(e, this)) match {
      case Some(run) =>
        run()
        true
      case None => false
    })
    s.node.onRichHeight(h => {
      size.height @= (if (grow) math.max(minHeight, math.min(maxHeight, h)) else minHeight)
    })
    s.node.setRichLook(look(), placeholder(), readOnly())
    look.attach(_ => s.node.setRichLook(look(), placeholder(), readOnly()))
    placeholder.attach(_ => s.node.setRichLook(look(), placeholder(), readOnly()))
    readOnly.attach(_ => s.node.setRichLook(look(), placeholder(), readOnly()))
    s.node.setRichDoc(document(), selection())
    document.attach(d => s.node.setRichDoc(d, selection()))
    children += s
  }
  markdownArea.foreach { area =>
    // as wide as the editor, whatever it is made with, as the surface is (a draft restored while its tab was still laid
    // out kept the width it was made with, 228 in a column of 790)
    area.size.width := size.width()
    area.value @= document().typed
    // what is typed is read into the document and never written back: the field keeps its words as typed (a line's
    // break with nothing yet after it) and its caret where it is. Read as typed (`RichDoc.fromTyped`): each new line a
    // line break, which Markdown would read as a space, so "one", Enter, "two" is two lines in `markdown` and `html`
    // too, not "one two" (the drafts and the mail Voidcraft sent had their lines joined); and a change from outside
    // written in with its line breaks as new lines (`RichDoc.typed`), as they were typed
    var typing = false
    area.value.attach { v =>
      if (document().typed != v) {
        // typed: a suggestion offered is put away, as it is on the editor's own surface
        if (suggestion().nonEmpty) suggestion @= None
        typing = true
        try document @= RichDoc.fromTyped(v)
        finally typing = false
      }
    }
    // a document changed from outside (a command, undo, `setMarkdown`, the app's own) written in as its Markdown, the
    // caret and what is chosen kept where they were, within the new words
    document.attach(d => if (!typing && area.value() != d.typed) {
      val chosen = area.field.map(_.selection)
      area.value @= d.typed
      // a command on what the person chose in it (a toolbar's): the same words chosen in what is written now
      // and the whole document set with a caret of its own (`setMarkdown`, a draft put back): that caret
      if (remap || settingAtEnd) {
        val s = selection()
        area.field.foreach(_.select(d.typedOffset(s.start), d.typedOffset(s.end)))
      }
      else chosen.foreach(c => area.field.foreach(_.select(c.start, c.end)))
    })
    // what the person chooses in it followed as the document's places, for a toolbar's state and its commands; and
    // again as what is typed is read in, since the platform may say where the caret went before it says the words
    area.field.foreach { input =>
      input.selected.attach(_ => follow(input))
      area.value.attach(_ => if (chosenInArea) follow(input))
    }
    // emoji made as it is typed, and listed, by the text area itself, by the same rules as on the surface (listed by
    // what holds the editor where it lists them itself, `listsEmoji`)
    area.emojiShortcodes := emojiShortcodes() && !readOnly()
    area.emoticons := emoticons() && !readOnly()
    area.emojiListed := listsEmoji()
    area.pasted := pastedText()
    area.pastedFiles := pastedFiles()
    size.height := area.size.height()
    children += area
  }
  selection.attach(_ => pendingMarks @= None)
  // every change to the document followed (the spots taken back, the stretches pasted)
  document.attach(d => emoji.foreach(_.follow(d)))
  emojiShortcodes.attach(on => if (on && emojiList.isEmpty && listsEmoji()) surface.foreach { s =>
    emojiList = Some(new RichEmojiCompletion(this, s, (range, words, offset) => completedName(range, words, offset)))
  })

  // ---- a suggestion ----

  // what is drawn of it after the caret: its blocks' words, a line each, while the caret is one
  private def ghostLines: List[String] = suggestion() match {
    case Some(md) if !readOnly() && selection().collapsed => RichDoc.fromMarkdown(md).blocks.map(_.text).toList
    case _ => Nil
  }
  private def drawSuggestion(): Unit = surface.foreach(_.node.setRichGhost(selection().end, ghostLines))
  private def suggested: String = suggestion().map(md => RichDoc.fromMarkdown(md).blocks.map(_.text).mkString(" "))
    .getOrElse("")
  suggestion.attach { s =>
    drawSuggestion()
    // (its own last stop left to the words around it)
    if (s.nonEmpty) {
      val words = suggested.take(240).trim
      Platform.announce(Words.suggestion(words.reverse.dropWhile(".!?。！？".contains(_)).reverse))
    }
  }
  selection.attach(_ => if (suggestion().nonEmpty) drawSuggestion())

  // the Accept chip, where there is no Tab to press (a phone, a tablet) or no suggestion drawn (the document edited as
  // Markdown, where it says what it would put in)
  private val accepting: Boolean = !rich || (Platform.touchSupport() && !Platform.keyboardSupport())
  private val chipShown: Val[Boolean] = own(Val(accepting && suggestion().nonEmpty && !readOnly()))
  // its room about its words and from the editor's corner (`Theme.density`), read as it is made
  private val chipX = Theme.density().of(12.0)
  private val chipY = Theme.density().of(5.0)
  private val chipOff = Theme.density().of(6.0)
  private val chipWords = new TextView {
    content := (if (rich) Words.acceptSuggestion else Words.acceptSuggestion + ": " +
      (if (suggested.length > 40) suggested.take(40).trim + "…" else suggested))
    font.size @= Theme.typeScale().size(Theme.typeScale().small, 13.0)
    color := Theme.onAccent()
    position.left @= chipX
    position.top @= chipY
  }
  private val chip = new Container {
    focusable := chipShown()
    visible := chipShown()
    semantics := Semantics.button(Words.acceptSuggestion + ": " + suggested.take(240))
    size.width := chipWords.size.width() + chipX * 2.0
    size.height := chipWords.size.height() + chipY * 2.0
    radius @= Theme.shape().corner(Theme.shape().chip, 12.0)
    backgroundColor := Theme.accent()
    children += chipWords
    event.click.attach { e =>
      e.consume()
      acceptSuggestion()
      RichTextEditor.this.focus()
    }
  }
  chip.position.left := size.width() - chip.size.width() - chipOff
  chip.position.top := size.height() - chip.size.height() - chipOff
  children += chip

  // ---- what the app does ----

  /** The document's Markdown (`RichDoc.markdown`). */
  def markdown: String = document().markdown
  /** The document's HTML (`RichDoc.html`). */
  def html: String = document().html
  /** The document read from Markdown, as a change undo takes back. */
  def setMarkdown(source: String, atEnd: Boolean = false): Unit = {
    val d = RichDoc.fromMarkdown(source)
    if (atEnd) placed(() => change(d, RichRange.at(d.end), "set")) else change(d, RichRange.at(RichPos(0, 0)), "set")
  }

  /** The document read from Markdown as a person types it, each new line a new line (`RichDoc.fromTyped`, what `typed`
    * writes), as a change undo takes back: a composer's draft put back. */
  def setTyped(source: String, atEnd: Boolean = false): Unit = {
    val d = RichDoc.fromTyped(source)
    if (atEnd) placed(() => change(d, RichRange.at(d.end), "set")) else change(d, RichRange.at(RichPos(0, 0)), "set")
  }

  private def placed(set: () => Unit): Unit = {
    settingAtEnd = true
    try set() finally settingAtEnd = false
  }

  /** The face the document ends with made its emoji, as the app sends what the editor holds: call it before reading
    * `markdown` or `html` to send them, as a message is sent from a [[everyui.text.TextArea]] (its submit). As typing
    * would have made it (`emoticons`), where it stands alone as a word in plain words, but not where a Backspace took
    * it back, nor where it was pasted (a pasted log ending in `:)` stays as it was written). One change undo takes
    * back; nothing where `emoticons` is off or the editor is read-only. */
  def convertForSend(): Unit = if (emoticons() && !readOnly()) {
    markdownArea.foreach(_.sendEmoji())
    emoji.foreach { e =>
      val now = document()
      e.sent(now).foreach { next =>
        val atEnd = selection().end == now.end
        change(next, if (atEnd) RichRange.at(next.end) else selection(), "emoji")
      }
    }
  }

  /** The suggestion made the document's, after the caret (or at the end, where the document is edited as Markdown), as
    * one change undo takes back. Whether there was one to take. */
  def acceptSuggestion(): Boolean = suggestion() match {
    case Some(md) if !readOnly() =>
      val at = if (rich) selection().end else document().end
      val (d, caret) = document().insert(RichRange.at(at), RichDoc.fromMarkdown(md))
      suggestion @= None
      change(d, RichRange.at(caret), "suggestion")
      suggestionAccepted @= md
      true
    case _ => false
  }

  /** `mark` toggled on what is chosen; at a caret, on the words typed next (where the document is edited as its
    * Markdown, its delimiters put in at the caret, the caret between them). */
  def toggleMark(mark: Mark): Unit = {
    val range = selection()
    if (range.collapsed && markdownArea.nonEmpty) RichTextEditor.delimiters(mark).foreach { d =>
      // written as its Markdown, the delimiters put in at the caret, to type between
      markdownArea.flatMap(_.field).foreach { input =>
        val at = input.caret
        input.replace(at, at, d._1 + d._2)
        input.moveCaret(at + d._1.length)
      }
    }
    else if (range.collapsed) {
      val now = marks()
      pendingMarks @= Some(
        if (now.contains(mark)) now - mark else if (mark == Mark.Code) Set(Mark.Code) else now + mark)
    }
    else commanded(() => change(document().toggleMark(range, mark), range, "mark"))
  }

  /** What is chosen linked to `href`, or not linked where None. */
  def setLink(href: Option[String], range: RichRange = selection()): Unit =
    if (!range.collapsed) commanded(() => change(document().setLink(range, href), range, "link"))

  /** The blocks the selection touches made `kind`. */
  def setKind(kind: BlockKind): Unit = commanded(() => change(document().setKind(selection(), kind), selection(), "kind"))

  /** The blocks the selection touches made `kind`, or paragraphs again where every one of them is that kind already
    * (`allKinds`): a toolbar's quote, code block and lists. */
  def toggleKind(kind: BlockKind): Unit = setKind(if (allKinds(kind)) BlockKind.Paragraph else kind)

  /** Whether every block the selection touches is `kind` (a list at any depth, code in any language): what a toolbar
    * shows as on. */
  def allKinds(kind: BlockKind): Boolean = document().allKinds(selection(), kind)

  /** `range` replaced by `words`, with the marks the words there had, the caret after them, as one change undo takes
    * back: a completion put in a word's place. Never made emoji, as the app's own words are not. */
  def replace(range: RichRange, words: String): Unit = if (!readOnly()) {
    val placed = document().typed(range, words, document().marksIn(range))
    change(placed._1, RichRange.at(placed._2), "spaced")
  }

  /** `href` put in at `range` as words of its own, linked to itself, the caret after them: a link asked for with nothing
    * chosen to make it of. */
  def insertLink(range: RichRange, href: String): Unit = if (!readOnly() && href.nonEmpty) {
    val around = document().marksIn(RichRange.at(range.start)).filterNot(_.isInstanceOf[Mark.Link])
    val placed = document().typed(range, href, around + Mark.Link(href))
    change(placed._1, RichRange.at(placed._2), "link")
  }

  /** The list items the selection touches nested `by` further in, or out. */
  def indent(by: Int): Unit = change(document().indent(selection(), by), selection(), "indent")

  /** A picture put in at the caret: among the words, or as a block of its own. */
  def insertImage(image: RichImage, block: Boolean = false): Unit = {
    val (d, caret) = document().insertImage(selection(), image, block)
    change(d, RichRange.at(caret), "picture")
  }

  /** The last change taken back, or the last undone made again. */
  def undo(): Unit = if (at > 0) {
    at -= 1
    restore()
  }
  def redo(): Unit = if (at < steps.length - 1) {
    at += 1
    restore()
  }

  /** `range` chosen. */
  def select(range: RichRange): Unit = {
    chosenInArea = false
    selection @= range
    surface.foreach(_.node.setRichDoc(document(), range))
  }

  // a command run on the selection: where the document is edited as its Markdown and the person chose the words there,
  // the same words chosen again in what is written
  private def commanded(run: () => Unit): Unit = {
    remap = markdownArea.nonEmpty && chosenInArea
    try run() finally remap = false
  }

  // what is chosen in the text area, as the document's places
  private def follow(input: InputView): Unit = {
    val r = input.selection
    val d = document()
    val now = RichRange(d.typedPlace(r.start), d.typedPlace(r.end, after = r.end > r.start))
    chosenInArea = true
    if (selection() != now) selection @= now
  }

  // a key in the text area its Markdown is edited in: those asked first (`firstKeys`), then the marks' and a link's of
  // its own keys (its undo is the text area's, which has the typing), and Enter going on with a list or a quote
  private def areaKeys(e: KeyEvent): Option[() => Unit] =
    if (readOnly()) None
    else firstKeys().flatMap(f => f(e))
      .orElse(keys.findAmong(e, this, c => RichTextEditor.marking.contains(c.id)))
      .orElse(markdownArea.flatMap(_.field).flatMap(input => listGoesOn(e, input)))

  // Enter in a list item or a quote, in the text area: the next item begun, its marker after a new line ("- ", "2. ",
  // "> "), or on one that holds nothing yet, the list or the quote ended, its marker taken off
  private def listGoesOn(e: KeyEvent, input: InputView): Option[() => Unit] =
    if (e.key != Key.Enter || e.shift || e.ctrl || e.meta || e.alt || !markdownArea.exists(_.editing())) None
    else goesOn(input)

  // the list or the quote the caret is on gone on with, in the text area, where it is on one
  private def goesOn(input: InputView): Option[() => Unit] = {
    val words = input.text()
    val chosen = input.selection
    val caret = chosen.end
    val lineStart = if (caret <= 0) 0 else words.lastIndexOf("\n", caret - 1) + 1
    val lineEnd = {
      val n = words.indexOf("\n", caret)
      if (n < 0) words.length else n
    }
    RichTextEditor.marker(words.substring(lineStart, caret)) match {
      case Some(m) if chosen.start == chosen.end && caret >= lineStart + m.length =>
        // (a blank line in its place, so what is written next is a paragraph of its own rather than more of the item)
        if (words.substring(lineStart, lineEnd).trim == m.trim)
          Some(() => input.replace(lineStart, lineEnd, if (lineStart > 0) "\n" else ""))
        else Some(() => input.replace(caret, caret, "\n" + RichTextEditor.nextMarker(m)))
      case _ => None
    }
  }

  // ---- what the person does ----

  /** Its keys (`RichTextEditor.keys`), to rebind, unbind or add to here alone. */
  val keys: everyui.seam.Keys[RichTextEditor] = RichTextEditor.keys.derive()
  // a command as the platform's own keys and menus send it
  private[rich] def command(name: String): Unit = heard(RichInput.Command(name))

  /** What Enter does where the caret is, done as though it were pressed, for what holds it and gives Enter a meaning of
    * its own (a composer whose Enter sends, its Shift+Enter going on with a list): the block split on its surface (the
    * next list item, an empty one ending the list; the quote going on; a new line of code), and in the text area its
    * Markdown is edited in, the list or the quote going on as its Enter does there (a new line elsewhere, in code too).
    * Its own keys are as they are: Enter splits and Shift+Enter breaks a line. */
  def enter(): Unit = if (!readOnly()) surface match {
    case Some(_) => heard(RichInput.Split(selection()))
    case None => markdownArea.flatMap(_.field).foreach { input =>
      goesOn(input) match {
        case Some(run) => run()
        case None => input.replace(input.selection.start, input.selection.end, "\n")
      }
    }
  }

  private def heard(input: RichInput): Unit = if (!readOnly() || input.isInstanceOf[RichInput.Selected] ||
    input.isInstanceOf[RichInput.LinkPressed]) {
    // a suggestion showing is taken by Tab and put away by Escape; anything else done, but a caret left where it is,
    // puts it away first
    input match {
      case RichInput.Command("indent" | "dismiss") | RichInput.LinkPressed(_) => ()
      case RichInput.Selected(range) if range == selection() => ()
      case _ => if (suggestion().nonEmpty) suggestion @= None
    }
    respond(input)
  }

  private def respond(input: RichInput): Unit = input match {
    case RichInput.Command("indent") if suggestion().nonEmpty => acceptSuggestion()
    case RichInput.Command("dismiss") => suggestion @= None
    case RichInput.Typed(range, words) =>
      val (d, caret) = document().typed(range, words, marks())
      val shortcut = if ((words == " " || words == "`") && range.collapsed) shortcutAt(d, caret) else None
      shortcut match {
        case Some((next, place)) => change(next, RichRange.at(place), "kind")
        // a space ends a run of typing, so undo takes back a word at a time
        case None => typedChange(d, caret, if (words.exists(_.isWhitespace)) "spaced" else "type")
      }
    case RichInput.Deleted(range, backward, byWord) =>
      val doc = document()
      // a Backspace straight after an emoji typing made: what was typed, put back. The surface says the character it
      // takes (an emoji's two halves, as a browser targets them) or the caret alone; where nothing was chosen, the caret
      // is where that character ends
      val caretAt = if (range.collapsed) Some(range.start) else if (selection().collapsed) Some(range.end) else None
      val undoing = if (backward && !byWord) caretAt.flatMap(at => emoji.flatMap(_.backspace(doc, at))) else None
      undoing match {
        case Some(back) =>
          change(back._1, RichRange.at(back._2), "delete")
          emoji.foreach(_.undone(back._3))
        case None =>
          val (d, caret) =
            if (!range.collapsed) doc.delete(range)
            else if (backward) doc.backspace(range.start)
            else {
              val p = doc.clamp(range.start)
              val b = doc.blocks(p.block)
              if (p.offset < b.length) doc.delete(RichRange(p, RichPos(p.block, p.offset + 1)))
              else if (p.block < doc.blocks.length - 1) doc.delete(RichRange(p, RichPos(p.block + 1, 0)))
              else (doc, p)
            }
          change(d, RichRange.at(caret), "delete")
      }
    case RichInput.Split(range) =>
      val before = document()
      val (d, caret) = before.split(range)
      // (Enter in an empty list item, which ends the list, makes no new line, and closes no face)
      if (d.blocks.length > before.blocks.length) typedChange(d, caret, "split")
      else change(d, RichRange.at(caret), "split")
    case RichInput.LineBreak(range) =>
      val (d, caret) = document().typed(range, "\n", marks())
      typedChange(d, caret, "type")
    case RichInput.Pasted(range, html, text) =>
      // what the app makes of the words first (`pastedText`): as they are, others in their place, or none
      val asked = pastedText().map(f => f(text)).getOrElse(PasteAction.Insert)
      val read = asked match {
        case PasteAction.InsertText(other) => Some(RichDoc.plain(other))
        case PasteAction.Ignore => None
        case _ => Some(if (html.trim.nonEmpty) RichDoc.fromHtml(html) else RichDoc.plain(text))
      }
      read.foreach { r =>
        val landed = pasting().map(f => f(r)).getOrElse(r)
        val (d, caret) = document().insert(range, landed)
        // what it puts in is pasted, and never made emoji
        emoji match {
          case Some(e) => e.pasted(() => change(d, RichRange.at(caret), "paste"))
          case None => change(d, RichRange.at(caret), "paste")
        }
      }
    case RichInput.Pictures(range, found) => pastedFiles() match {
      // the app's, as files (a composer's attachments), each named as a picture pasted is
      case Some(take) => found.foreach { p =>
        val mime = p._1
        val bytes = p._2
        val name = PickedFile.unique(InputView.defaults.pasteName()(mime, System.currentTimeMillis()))
        val preview = if (mime.startsWith("image/")) Some(everyui.file.Files.source(bytes, mime, inMemory = true)) else None
        take(PickedFile(name, bytes.length.toLong, mime, Task.pure(bytes), preview))
      }
      case None =>
        select(range)
        found.foreach { case (mime, bytes) =>
          pictures()(mime, bytes).map(_.foreach(image => insertImage(image))).start()
        }
    }
    case RichInput.Selected(range) => if (range != selection()) selection @= range
    case RichInput.Command("bold") => toggleMark(Mark.Bold)
    case RichInput.Command("italic") => toggleMark(Mark.Italic)
    case RichInput.Command("underline") => toggleMark(Mark.Underline)
    case RichInput.Command("strike") => toggleMark(Mark.Strike)
    case RichInput.Command("code") => toggleMark(Mark.Code)
    case RichInput.Command("link") => linkAsked @= selection()
    case RichInput.Command("undo") => undo()
    case RichInput.Command("redo") => redo()
    case RichInput.Command("indent") =>
      if (BlockKind.depth(blockKind()).nonEmpty) indent(1) else Focus.handBack("Tab")
    case RichInput.Command("outdent") =>
      if (BlockKind.depth(blockKind()).nonEmpty) indent(-1) else Focus.handBack("Tab", shift = true)
    case RichInput.Command(_) => ()
    case RichInput.LinkPressed(href) => linkPressed @= href
  }

  // Markdown typed at a paragraph's start, a space after it (or a third backtick, for code): the block made what it says,
  // the marks typed taken off
  private def shortcutAt(d: RichDoc, caret: RichPos): Option[(RichDoc, RichPos)] = {
    val b = d.blocks(caret.block)
    if (b.kind != BlockKind.Paragraph) None
    else {
      val typed = b.text.substring(0, caret.offset)
      val made: Option[BlockKind] = typed match {
        case "- " | "* " | "+ " => Some(BlockKind.Bullet())
        case "1. " | "1) " => Some(BlockKind.Numbered())
        case "> " => Some(BlockKind.Quote)
        case "```" => Some(BlockKind.Code())
        case "# " => Some(BlockKind.Heading(1))
        case "## " => Some(BlockKind.Heading(2))
        case "### " => Some(BlockKind.Heading(3))
        case _ => None
      }
      made.map { k =>
        val (cut, at) = d.delete(RichRange(RichPos(caret.block, 0), caret))
        (cut.setKind(RichRange.at(at), k), at)
      }
    }
  }

  // `d`, as typing made it with the caret at `caret`, shown as a change (`what`), with the face or the name it closes
  // made its emoji where the surface makes them and no input method is still composing there (the surface says what
  // one composed only once it is done, as typing)
  private def typedChange(d: RichDoc, caret: RichPos, what: String): Unit = {
    val made = if (readOnly() || (!emojiShortcodes() && !emoticons()) || surface.exists(_.node.inputComposing())) None
      else emoji.flatMap(_.typed(d, caret, emojiShortcodes(), emoticons()))
    made match {
      case Some(m) =>
        change(m._1, RichRange.at(m._2), what)
        emoji.foreach(_.made(m._3))
      case None => change(d, RichRange.at(caret), what)
    }
  }

  // an emoji chosen from its list in the name's place (`range`), with the marks the name had, the caret at `offset` in
  // its block, as one change undo takes back
  private def completedName(range: RichRange, words: String, offset: Int): Unit = if (!readOnly()) {
    val placed = document().typed(range, words, document().marksIn(range))
    change(placed._1, RichRange.at(RichPos(range.start.block, offset)), "spaced")
  }

  // a change made: the document and the caret, and a step for undo (typing run together while it goes on)
  private def change(next: RichDoc, caret: RichRange, what: String): Unit = {
    val now = Platform.ticks()
    val joins = what == "type" && lastStep == "type" && now - lastTyped < 1500.0 && at == steps.length - 1 && at > 0
    lastTyped = now
    lastStep = what
    if (joins) steps = steps.updated(at, next -> caret)
    else {
      // the last `RichTextEditor.steps` (drop, not takeRight, which the Roku compiler has not)
      val all = steps.take(at + 1) :+ (next -> caret)
      steps = all.drop(all.length - RichTextEditor.steps)
      at = steps.length - 1
    }
    show(next, caret)
  }
  private var lastStep = ""

  private def restore(): Unit = {
    lastStep = ""
    val (d, s) = steps(at)
    show(d, s)
  }

  private def show(d: RichDoc, caret: RichRange): Unit = {
    selection @= caret
    if (document() != d) document @= d
    else surface.foreach(_.node.setRichDoc(d, caret))
    undoable @= at > 0
    redoable @= at < steps.length - 1
  }

  /** The editor's surface, focused with the caret where it was. */
  override def focus(): Unit = surface.map(_.focus()).getOrElse(markdownArea.foreach(_.focus()))

  override def dispose(): Unit = {
    // (its list of emoji is the window's, not its own)
    emojiList.foreach(_.close())
    super.dispose()
  }

  override def kind: String = "RichTextEditor"
}

object RichTextEditor {
  private def command(id: String, word: String, name: String, chords: String*): KeyCommand[RichTextEditor] =
    new KeyCommand[RichTextEditor](id, () => Words(word), chords.toList.map(Chord.parse), e => Some(() => e.command(name)))

  /** Every rich editor's keys (`everyui.seam.Keys`): the primary modifier with B, I and U a mark ("rich.bold",
    * "rich.italic", "rich.underline"), with Shift+X struck through ("rich.strike") and with E code ("rich.code"), with K a
    * link asked of the app ("rich.link"), with Z undo ("rich.undo") and with Shift+Z or Y redo ("rich.redo"); Tab and
    * Shift+Tab nest a list item further in and out ("rich.indent", "rich.outdent"), handing the key back elsewhere.
    * Where the document is edited as its Markdown in a text area, only the marks' and the link's (`marking`): the text
    * area's own undo has the typing, and Tab moves the focus on. */
  val keys: everyui.seam.Keys[RichTextEditor] = everyui.seam.Keys[RichTextEditor](
    command("rich.bold", "keys.bold", "bold", "Primary+B", "Primary+Shift+B"),
    command("rich.italic", "keys.italic", "italic", "Primary+I", "Primary+Shift+I"),
    command("rich.underline", "keys.underline", "underline", "Primary+U", "Primary+Shift+U"),
    command("rich.strike", "rich.strike", "strike", "Primary+Shift+X"),
    command("rich.code", "rich.code", "code", "Primary+E"),
    command("rich.link", "keys.link", "link", "Primary+K", "Primary+Shift+K"),
    command("rich.undo", "keys.undo", "undo", "Primary+Z"),
    command("rich.redo", "keys.redo", "redo", "Primary+Shift+Z", "Primary+Y", "Primary+Shift+Y"),
    command("rich.indent", "keys.indent", "indent", "Tab"),
    command("rich.outdent", "keys.outdent", "outdent", "Shift+Tab"))

  /** The keys of `keys` that work where the document is edited as its Markdown in a text area: the marks' and the
    * link's. */
  val marking: Set[String] = Set("rich.bold", "rich.italic", "rich.underline", "rich.strike", "rich.code", "rich.link")

  /** What `mark` is written as round words in Markdown, to put in at a caret: None for a link, which has an address. */
  def delimiters(mark: Mark): Option[(String, String)] = mark match {
    case Mark.Bold => Some(("**", "**"))
    case Mark.Italic => Some(("*", "*"))
    case Mark.Underline => Some(("<u>", "</u>"))
    case Mark.Strike => Some(("~~", "~~"))
    case Mark.Code => Some(("`", "`"))
    case Mark.Link(_) => None
  }

  /** The marker `line` starts with as a list item or a quote in Markdown, its indent with it ("  - ", "3. ", "> "), or
    * None. */
  def marker(line: String): Option[String] = {
    var i = 0
    while (i < line.length && line.charAt(i) == ' ') i += 1
    val rest = line.substring(i)
    val indent = line.substring(0, i)
    if (rest.startsWith("- ") || rest.startsWith("* ") || rest.startsWith("+ ") || rest.startsWith("> "))
      Some(indent + rest.substring(0, 2))
    else {
      var j = 0
      while (j < rest.length && rest.charAt(j).isDigit) j += 1
      if (j > 0 && j < 10 && rest.length > j + 1 && (rest.charAt(j) == '.' || rest.charAt(j) == ')') &&
        rest.charAt(j + 1) == ' ') Some(indent + rest.substring(0, j + 2))
      else None
    }
  }

  /** The marker of the item after one marked `m`: the same, a number one more. */
  def nextMarker(m: String): String = {
    var i = 0
    while (i < m.length && m.charAt(i) == ' ') i += 1
    var j = i
    while (j < m.length && m.charAt(j).isDigit) j += 1
    if (j == i) m else m.substring(0, i) + (m.substring(i, j).toInt + 1).toString + m.substring(j)
  }

  /** How many changes undo goes back through. */
  val steps: Int = 200
}

package everyui.rich

import everyui.chat.CompletionPopup
import everyui.focus.Focus
import everyui.rich.BlockKind.Paragraph
import everyui.rich.RichInline.{Image, Text}
import everyui.text.TextArea
import everyui.{FxSpec, ui}
import javafx.scene.control.TextInputControl
import javafx.scene.input.{ClipboardContent, DataFormat}

/** Emoji made as a rich document is typed (`RichTextEditor.emojiShortcodes`, `emoticons`). On the editor's own surface
  * (`RichEmojiTyping`, driven here as the editor drives it from what the surface says): a face becomes its emoji as a
  * space or a new line is typed after it and a name as its closing colon is, keeping the marks of what it replaces;
  * never in a code span or block, a link's words, an address or beside a picture; a Backspace straight after puts back
  * what was typed, and that spot is not made again; the document the app sets, what it puts in and a paste convert
  * nothing, nor does what a paste put in, by typing after it or as it is sent; and a face the document ends with is
  * made as it is sent. Where the document is edited as its Markdown (the desktop), the same, typed into the real field. */
class RichEmojiSpec extends FxSpec {
  // the editor's surface as the editor hears it (`RichTextEditor.respond`): words typed at the caret (a new line an
  // Enter), a line break, a Backspace, a paste, and the app's own changes, each shown and followed
  private class Surface(start: RichDoc, at: RichPos, names: Boolean = true, faces: Boolean = true) {
    val emoji = new RichEmojiTyping(start)
    var doc: RichDoc = start
    var caret: RichPos = at

    private def show(d: RichDoc, c: RichPos): Unit = {
      doc = d
      caret = c
      emoji.follow(d)
    }

    private def typedAs(d: RichDoc, c: RichPos): Unit = emoji.typed(d, c, names, faces) match {
      case Some(m) =>
        show(m._1, m._2)
        emoji.made(m._3)
      case None => show(d, c)
    }

    def typed(words: String): Unit = words.foreach { ch =>
      if (ch == '\n') {
        // (as the editor has it: Enter in an empty list item, which ends the list, makes no new line and closes nothing)
        val t = doc.split(RichRange.at(caret))
        if (t._1.blocks.length > doc.blocks.length) typedAs(t._1, t._2) else show(t._1, t._2)
      }
      else {
        val t = doc.typed(RichRange.at(caret), ch.toString, doc.marksIn(RichRange.at(caret)))
        typedAs(t._1, t._2)
      }
    }

    def lineBreak(): Unit = {
      val t = doc.typed(RichRange.at(caret), "\n", doc.marksIn(RichRange.at(caret)))
      typedAs(t._1, t._2)
    }

    def backspace(): Unit = emoji.backspace(doc, caret) match {
      case Some(b) =>
        show(b._1, b._2)
        emoji.undone(b._3)
      case None =>
        // (both halves of a character past the first plane)
        val text = doc.blocks(caret.block).text
        val n = if (caret.offset >= 2 && Character.isLowSurrogate(text.charAt(caret.offset - 1))) 2 else 1
        val b = if (caret.offset == 0) doc.backspace(caret)
          else doc.delete(RichRange(RichPos(caret.block, caret.offset - n), caret))
        show(b._1, b._2)
    }

    def paste(words: String): Unit = {
      val p = doc.insert(RichRange.at(caret), RichDoc.plain(words))
      emoji.pasted(() => show(p._1, p._2))
    }

    // the app's: what it puts in at the caret (a suggestion taken), and a document in place of this one
    def insert(md: String): Unit = {
      val p = doc.insert(RichRange.at(caret), RichDoc.fromMarkdown(md))
      show(p._1, p._2)
    }
    def set(d: RichDoc): Unit = show(d, d.end)

    def sent: RichDoc = emoji.sent(doc).getOrElse(doc)
    def words: String = RichEmojiTyping.flat(doc)
  }

  private def fresh: Surface = new Surface(RichDoc.empty, RichPos(0, 0))
  private def holding(inlines: RichInline*): Surface = {
    val d = RichDoc(Vector(RichBlock(Paragraph, inlines.toVector)))
    new Surface(d, d.end)
  }

  "Typing on the editor's surface" should {
    "make a face its emoji as a space is typed after it, and a name as its closing colon is" in {
      val s = fresh
      s.typed("hi :) ")
      s.words shouldBe "hi 🙂 "
      s.caret shouldBe RichPos(0, 6)
      val n = fresh
      n.typed("Shipped :tada:")
      n.words shouldBe "Shipped 🎉"
      n.caret shouldBe RichPos(0, 10)
      val nothing = fresh
      nothing.typed("B) :nosuchname: 12:30:45 ")
      nothing.words shouldBe "B) :nosuchname: 12:30:45 "
    }
    "make one as Enter or a line break is typed after it" in {
      val s = fresh
      s.typed(":D\nok")
      s.words shouldBe "😃\nok"
      s.doc.blocks.length shouldBe 2
      val b = fresh
      b.typed("<3")
      b.lineBreak()
      b.words shouldBe "❤️\n"
      // (Enter in an empty item, ending its list, closes nothing)
      val list = new Surface(RichDoc(Vector(RichBlock(Paragraph, Vector(Text(":)"))), RichBlock(BlockKind.Bullet()))),
        RichPos(1, 0))
      list.typed("\n")
      list.words shouldBe ":)\n"
    }
    "make nothing where names or faces are off" in {
      val s = new Surface(RichDoc.empty, RichPos(0, 0), names = false)
      s.typed(":tada: :) ")
      s.words shouldBe ":tada: 🙂 "
      val f = new Surface(RichDoc.empty, RichPos(0, 0), faces = false)
      f.typed(":) :tada:")
      f.words shouldBe ":) 🎉"
    }
    "keep the marks of what it replaces" in {
      val s = holding(Text("hi", Set(Mark.Bold, Mark.Italic)))
      s.typed(" :) :tada:")
      s.doc.blocks(0).inlines shouldBe Vector(Text("hi 🙂 🎉", Set(Mark.Bold, Mark.Italic)))
      // and a Backspace puts back what was typed with them
      s.backspace()
      s.doc.blocks(0).inlines shouldBe Vector(Text("hi 🙂 :tada:", Set(Mark.Bold, Mark.Italic)))
    }
    "never make one in code, a code block, a link's words or an address" in {
      val span = holding(Text("x", Set(Mark.Code)))
      span.typed(" :) :tada:")
      span.words shouldBe "x :) :tada:"
      val block = new Surface(RichDoc(Vector(RichBlock(BlockKind.Code(), Vector(Text("val x"))))), RichPos(0, 5))
      block.typed(" :) :tada:")
      block.words shouldBe "val x :) :tada:"
      val link = holding(Text("see more", Set(Mark.Link("https://x.com"))))
      link.caret = RichPos(0, 4)
      link.typed(":) ")
      link.words shouldBe "see :) more"
      val address = fresh
      address.typed("www.x.com/:tada: ")
      address.words shouldBe "www.x.com/:tada: "
      // after them, plain words again
      val after = fresh
      after.typed("see https://x.com/ :) ")
      after.words shouldBe "see https://x.com/ 🙂 "
      val past = holding(Text("x", Set(Mark.Code)), Text(" "))
      past.typed(":) ")
      past.words shouldBe "x 🙂 "
    }
    "never make one beside a picture among the words" in {
      val picture = Image(RichImage("a.png"))
      val beside = holding(picture)
      beside.typed(":) ")
      beside.words shouldBe RichInline.imageChar.toString + ":) "
      beside.doc.blocks(0).inlines.head shouldBe picture
      val apart = holding(picture)
      apart.typed(" :) ")
      apart.words shouldBe RichInline.imageChar.toString + " 🙂 "
    }
  }

  "A Backspace straight after one" should {
    "put back the face as it was typed, with its space, and leave that spot be" in {
      val s = fresh
      s.typed("hi :) ")
      s.backspace()
      s.words shouldBe "hi :) "
      s.caret shouldBe RichPos(0, 6)
      // its space taken away and typed again: not made again
      s.backspace()
      s.words shouldBe "hi :)"
      s.typed(" ")
      s.words shouldBe "hi :) "
      // nor as it is sent
      s.backspace()
      s.sent.blocks(0).text shouldBe "hi :)"
      // others still are
      s.typed(" ;) ")
      s.words shouldBe "hi :) 😉 "
    }
    "put back the name, colons and all" in {
      val s = fresh
      s.typed("Shipped :tada:")
      s.backspace()
      s.words shouldBe "Shipped :tada:"
      s.caret shouldBe RichPos(0, 14)
    }
    "put back the face before an Enter" in {
      val s = fresh
      s.typed(":D\n")
      s.backspace()
      s.words shouldBe ":D\n"
      s.caret shouldBe RichPos(1, 0)
    }
    "put back nothing once something else was typed first" in {
      val s = fresh
      s.typed("hi :) x")
      s.backspace()
      s.words shouldBe "hi 🙂 "
      s.backspace()
      s.words shouldBe "hi 🙂"
    }
  }

  "Words not typed" should {
    "convert nothing: the document set, or what the app puts in" in {
      val s = fresh
      s.set(RichDoc.plain("hi :) and :tada: "))
      s.words shouldBe "hi :) and :tada: "
      val t = fresh
      t.insert("ok :) :tada:")
      t.words shouldBe "ok :) :tada:"
    }
    "never convert a paste, nor what it put in, by typing after it or as it is sent" in {
      val s = fresh
      s.paste("log :)")
      s.words shouldBe "log :)"
      s.sent.blocks(0).text shouldBe "log :)"
      s.typed(" ")
      s.words shouldBe "log :) "
      // a face typed after it converts, and is sent as an emoji
      s.typed("ok :)")
      s.sent.blocks(0).text shouldBe "log :) ok 🙂"
      val name = fresh
      name.paste("see :tada")
      name.typed(":")
      name.words shouldBe "see :tada:"
      // over lines of its own
      val lines = fresh
      lines.paste("a\n:)")
      lines.typed(" ")
      lines.words shouldBe "a\n:) "
    }
  }

  "Sending" should {
    "make a face the document ends with its emoji, its marks kept, and nothing else" in {
      val s = fresh
      s.typed("hi :)")
      s.sent.blocks(0).text shouldBe "hi 🙂"
      val bold = holding(Text("hi", Set(Mark.Bold)))
      bold.typed(" :)")
      bold.sent.blocks(0).inlines shouldBe Vector(Text("hi 🙂", Set(Mark.Bold)))
      val spaced = fresh
      spaced.set(RichDoc.plain("hi :) "))
      spaced.sent.blocks(0).text shouldBe "hi :) "
      val code = holding(Text("x :)", Set(Mark.Code)))
      code.sent.blocks(0).text shouldBe "x :)"
      fresh.sent shouldBe RichDoc.empty
    }
  }

  // ---- where the document is edited as its Markdown: the desktop's real field ----

  private var before: Option[java.util.Map[DataFormat, AnyRef]] = None

  override def beforeAll(): Unit = {
    super.beforeAll()
    before = Some(fx {
      val clipboard = javafx.scene.input.Clipboard.getSystemClipboard
      val kept = new java.util.HashMap[DataFormat, AnyRef]()
      clipboard.getContentTypes.forEach(t => Option(clipboard.getContent(t)).foreach(c => kept.put(t, c)))
      kept
    })
  }

  override def afterAll(): Unit = {
    before.foreach(kept => fx(javafx.scene.input.Clipboard.getSystemClipboard.setContent(kept)))
    super.afterAll()
  }

  // an editor on screen holding `md`, names and faces on, its field focused with the caret at `caret` (its end where
  // -1)
  private def editor(md: String = "", caret: Int = -1): (RichTextEditor, TextArea, TextInputControl) = fx {
    ui.children.clear()
    Focus.focused @= None
    val e = new RichTextEditor(RichDoc.fromMarkdown(md))
    e.emojiShortcodes @= true
    e.emoticons @= true
    ui.children += e
    e.focus()
    val area = e.children().collectFirst { case a: TextArea => a }.get
    val control = area.field.get.node.fx.asInstanceOf[TextInputControl]
    control.positionCaret(if (caret < 0) control.getLength else caret)
    (e, area, control)
  }
  private def typed(c: TextInputControl, words: String): Unit = words.foreach(ch => fx(c.replaceSelection(ch.toString)))
  private def settle(): Unit = (1 to 4).foreach(_ => fx(()))
  private def copy(words: String): Unit = fx {
    val content = new ClipboardContent()
    content.putString(words)
    javafx.scene.input.Clipboard.getSystemClipboard.setContent(content)
  }

  "The editor edited as its Markdown" should {
    "make a face and a name emoji as they are typed, a Backspace putting them back" in {
      val (e, area, control) = editor()
      try {
        typed(control, "hi :) ")
        settle()
        fx(area.value()) shouldBe "hi 🙂 "
        fx(e.document().plain.trim) shouldBe "hi 🙂"
        fx(control.deletePreviousChar())
        settle()
        fx(area.value()) shouldBe "hi :) "
        typed(control, ":tada:")
        settle()
        fx(area.value()) shouldBe "hi :) 🎉"
      } finally fx(ui.children.clear())
    }
    "keep the marks round a name" in {
      val (e, area, control) = editor("**hi**", 4)
      try {
        typed(control, " :tada:")
        settle()
        fx(area.value()) shouldBe "**hi 🎉**"
        fx(e.document().blocks(0).inlines) shouldBe Vector(Text("hi 🎉", Set(Mark.Bold)))
      } finally fx(ui.children.clear())
    }
    "make none in code" in {
      val (_, area, control) = editor()
      try {
        typed(control, "`x :) :tada:")
        settle()
        fx(area.value()) shouldBe "`x :) :tada:"
      } finally fx(ui.children.clear())
    }
    "convert nothing the app sets" in {
      val (e, area, _) = editor()
      try {
        fx(e.setMarkdown("hi :) and :tada: "))
        settle()
        fx(e.document().plain) should (include(":)") and include(":tada:"))
        fx(area.value()) should not include "🎉"
      } finally fx(ui.children.clear())
    }
    "never convert a paste, nor send it as an emoji, where a face typed after it is" in {
      val (e, area, control) = editor()
      try {
        copy("log :)")
        fx(control.paste())
        settle()
        fx(area.value()) shouldBe "log :)"
        fx(e.convertForSend())
        fx(area.value()) shouldBe "log :)"
        typed(control, " ")
        settle()
        fx(area.value()) shouldBe "log :) "
        typed(control, "ok :)")
        fx(e.convertForSend())
        fx(area.value()) shouldBe "log :) ok 🙂"
        fx(e.document().plain) shouldBe "log :) ok 🙂"
      } finally fx(ui.children.clear())
    }
    "make a face it ends with its emoji as it is sent, and nothing where faces are off" in {
      val (e, area, control) = editor()
      try {
        typed(control, "hi :)")
        settle()
        fx(e.convertForSend())
        fx(e.document().plain) shouldBe "hi 🙂"
        fx(area.value()) shouldBe "hi 🙂"
        fx(e.emoticons @= false)
        typed(control, " :)")
        fx(e.convertForSend())
        fx(area.value()) shouldBe "hi 🙂 :)"
      } finally fx(ui.children.clear())
    }
    "list the emoji a name starts as after two letters" in {
      val (_, _, control) = editor()
      try {
        typed(control, "go :ta")
        settle()
        eventually(ui.children().exists(_.isInstanceOf[CompletionPopup])) shouldBe true
      } finally fx(ui.children.clear())
    }
  }
}

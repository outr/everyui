package everyui.markdown

import everyui.chat.MessageMarkdown
import everyui.component.{Component, Container, ScrollContainer}
import everyui.component.types.TextDirection
import everyui.event.{Pointer, PointerKind}
import everyui.focus.Focus
import everyui.font.MaterialIcon
import everyui.render.Host
import everyui.{FxSpec, ui}
import javafx.scene.input.{KeyCode, KeyEvent}
import reactify.*

/** The buttons in a Markdown block's corner (`MarkdownView.blockActions`), on the desktop's real nodes: a code block's
  * Copy where it always was, copying the code and saying "Copied"; a quote's Copy quote, shown as the pointer comes
  * onto the quote or the keys bring the focus to it, always without a fine pointer and then 44 points square, beside
  * the quote's words and never over them, copying its words as plain prose (no `>`, no marks, paragraphs apart, a quote
  * in it as its words, a list's items and code as Copy message gives them); taken away for one view or every view; an
  * app's own action for a code block and a table, run with its feedback where it worked and none where it did not; and
  * nothing kept for a block no provider gives any. What the machine's clipboard held before is put back after. */
class BlockActionsSpec extends FxSpec {
  private def press(code: KeyCode, shift: Boolean = false): Unit = fx {
    javafx.event.Event.fireEvent(window, new KeyEvent(KeyEvent.KEY_PRESSED, "", "", code, shift, false, false, false))
    javafx.event.Event.fireEvent(window, new KeyEvent(KeyEvent.KEY_RELEASED, "", "", code, shift, false, false, false))
  }

  // `f` on the FX thread, where it is not on it already (a helper used inside `fx` and outside it)
  private def onFx[T](f: => T): T = if (javafx.application.Platform.isFxApplicationThread) f else fx(f)

  // (on the FX thread)
  private def clipboard: String = Option(javafx.scene.input.Clipboard.getSystemClipboard.getString).getOrElse("")

  private def onScreen[T](c: Component)(test: => T): T = {
    val kept = fx {
      val board = javafx.scene.input.Clipboard.getSystemClipboard
      val content = new javafx.scene.input.ClipboardContent
      board.getContentTypes.forEach(t => Option(board.getContent(t)).foreach(v => content.put(t, v)))
      board.setContent(java.util.Map.of(javafx.scene.input.DataFormat.PLAIN_TEXT, "before"))
      ui.children.clear()
      ui.children += c
      content
    }
    try test finally fx {
      ui.children.clear()
      c.dispose()
      Focus.focused @= None
      javafx.scene.input.Clipboard.getSystemClipboard.setContent(kept)
    }
  }

  private def withArgs[T](args: (String, String)*)(test: => T): T = {
    val was = fx(Host.args)
    fx(Host.args = was ++ args)
    try test finally fx(Host.args = was)
  }

  private def all(c: Component): List[Component] = c :: (c match {
    case s: ScrollContainer => s.children().toList.flatMap(all) ++ all(s.content)
    case k: Container => k.children().toList.flatMap(all)
    case _ => Nil
  })

  private def buttons(view: Component): List[BlockActionButton] =
    onFx(all(view).collect { case b: BlockActionButton => b })

  private def labels(view: Component): List[String] = onFx(buttons(view).map(_.semantics().label))

  private def quote(view: MarkdownView): QuoteView = onFx(view.children().collectFirst { case q: QuoteView => q }.get)

  private def code(view: MarkdownView): CodeBlockView =
    onFx(view.children().collectFirst { case c: CodeBlockView => c }.get)

  // how whole the first of the buttons in `c` is drawn
  private def shown(c: Component): Double = onFx(buttons(c).head.opacity())

  // `button` pressed as a click presses it, and what is on the clipboard once it says it copied
  private def copiedBy(button: BlockActionButton): String = {
    fx(button.press())
    eventually(button.acknowledging) shouldBe true
    fx(clipboard)
  }

  private def view(text: String, width: Double = 600.0): MarkdownView = fx(MarkdownView(text, width))

  "A Markdown code block" should {
    "keep its Copy where it was, always shown, copying its code and saying Copied" in {
      val v = view("```scala\nval a = 1\n  val b = \"two\"\n```")
      onScreen(v) {
        val c = code(v)
        val copy = buttons(c)
        copy.map(b => fx(b.semantics().label)) shouldBe List("Copy")
        val b = copy.head
        // in its header's top right corner, 32 points, shown whatever the pointer does
        fx((b.size.width(), b.size.height())) shouldBe (32.0, 32.0)
        fx(b.absoluteLeft + b.size.width() - c.absoluteLeft) shouldBe (c.size.width.get - 4.0 +- 0.01)
        fx(b.absoluteTop - c.absoluteTop) shouldBe 0.0
        shown(c) shouldBe 1.0
        fx(c.children().collectFirst { case s: ScrollContainer => s.position.top() }) shouldBe Some(30.0)
        fx(b.tooltip()) shouldBe "Copy"
        copiedBy(b) shouldBe "val a = 1\n  val b = \"two\""
        fx((b.icon.icon(), b.tooltip(), b.semantics().label)) shouldBe (MaterialIcon.Check, "Copied", "Copied")
        // and back to Copy a moment later
        eventually(!b.acknowledging) shouldBe true
        fx((b.icon.icon(), b.tooltip())) shouldBe (MaterialIcon.ContentCopy, "Copy")
      }
    }

    "copy the code it has come to as it streams in" in {
      val v = view("```\nfirst")
      onScreen(v) {
        val b = buttons(code(v)).head
        fx(v.content @= "```\nfirst\nsecond")
        buttons(code(v)).head shouldBe theSameInstanceAs(b)
        copiedBy(b) shouldBe "first\nsecond"
      }
    }

    "have no Copy, and no header for one, where there is no clipboard" in withArgs("clipboard" -> "false") {
      val v = view("```\nx\n```")
      onScreen(v) {
        buttons(v) shouldBe Nil
        fx(code(v).children().collectFirst { case s: ScrollContainer => s.position.top() }) shouldBe Some(0.0)
      }
    }
  }

  "A Markdown quote" should {
    "have a Copy quote button in the code block's corner, beside its words and never over them" in {
      val v = view("> One line quoted.\n\n```\ncode\n```")
      onScreen(v) {
        val q = quote(v)
        labels(q) shouldBe List("Copy quote")
        val b = buttons(q).head
        fx((b.semantics().role, b.tooltip())) shouldBe ("button", "Copy quote")
        fx((b.size.width(), b.size.height())) shouldBe (32.0, 32.0)
        // top right, as the code block's
        fx(b.absoluteLeft + b.size.width() - q.absoluteLeft) shouldBe (q.size.width.get - 4.0 +- 0.01)
        fx(b.absoluteTop - q.absoluteTop) shouldBe 0.0
        // its words end before the button starts, and the quote is as tall as the button
        val words = fx(all(q).collect { case p: ParagraphView => p }.head)
        fx(words.absoluteLeft + words.size.width()) should be <= fx(b.absoluteLeft - BlockActionBar.apart + 0.01)
        fx(q.size.height()) should be >= 32.0
        // its one line centred beside it
        fx(words.absoluteTop + words.size.height() / 2.0) shouldBe (fx(b.absoluteTop + b.size.height() / 2.0) +- 0.5)
        // a selection across the view copies none of it
        fx(b.copyAs()) shouldBe "none"
        // its one node, and no row to hold it
        fx(q.children().count(_.isInstanceOf[BlockActionButton])) shouldBe 1
      }
    }

    "put it on the left of a quote that reads right to left" in {
      val v = fx(new MarkdownView("> שלום עולם", direction = TextDirection.Auto))
      fx(v.size.width @= 500.0)
      onScreen(v) {
        val q = quote(v)
        val b = buttons(q).head
        fx(b.absoluteLeft - q.absoluteLeft) shouldBe 4.0
        val words = fx(all(q).collect { case p: ParagraphView => p }.head)
        fx(words.absoluteLeft) should be >= fx(b.absoluteLeft + b.size.width() + BlockActionBar.apart - 0.01)
      }
    }

    "copy a plain quote's words without its marker" in {
      val v = view("Before.\n\n> Just the words.\n\nAfter.")
      onScreen(v)(copiedBy(buttons(quote(v)).head) shouldBe "Just the words.")
    }

    "copy a formatted quote as plain prose, its paragraphs a blank line apart" in {
      val v = fx(new MarkdownView("> **Bold**, *slant*, ~~struck~~ and `code`,\n> a [link](https://x.io).\n>\n> Second.",
        breaks = true))
      fx(v.size.width @= 600.0)
      onScreen(v) {
        copiedBy(buttons(quote(v)).head) shouldBe
          "Bold, slant, struck and code,\na link (https://x.io).\n\nSecond."
      }
    }

    "copy a quote in it as its words, with one button for the whole" in {
      val v = view("> Outer.\n>\n> > Inner, *quoted*.\n> > More.\n>\n> After.")
      onScreen(v) {
        val q = quote(v)
        labels(q) shouldBe List("Copy quote")
        copiedBy(buttons(q).head) shouldBe "Outer.\n\nInner, quoted. More.\n\nAfter."
      }
    }

    "copy a list and code in it as Copy message does, the code keeping its own Copy" in {
      val v = view("> Steps:\n>\n> - one\n> - **two**\n>\n> ```sh\n> make all\n> ```")
      onScreen(v) {
        val q = quote(v)
        labels(q) shouldBe List("Copy quote", "Copy")
        copiedBy(buttons(q).head) shouldBe "Steps:\n\n- one\n- two\n\nmake all"
      }
    }

    "show its button as the pointer comes onto it or the focus is on it, and keep its room meanwhile" in {
      val v = view("> Quoted.\n\nAfter.")
      onScreen(v) {
        val q = quote(v)
        val b = buttons(q).head
        fx(b.opacity()) shouldBe 0.0
        // the words take no more room while it is hidden
        val width = fx(all(q).collect { case p: ParagraphView => p.size.width() }.head)
        fx {
          Pointer.consumed = None
          q.event.pointer.heard(q.event.pointer.enter, PointerKind.Enter, q.absoluteLeft + 10.0, q.absoluteTop + 5.0)
        }
        fx(b.opacity()) shouldBe 1.0
        fx(all(q).collect { case p: ParagraphView => p.size.width() }.head) shouldBe width
        fx(q.event.pointer.heard(q.event.pointer.leave, PointerKind.Leave, q.absoluteLeft - 10.0, 0.0))
        fx(b.opacity()) shouldBe 0.0
        fx(b.focus())
        fx(b.opacity()) shouldBe 1.0
        fx(Focus.focused @= None)
        fx(b.opacity()) shouldBe 0.0
      }
    }

    "be reached by Tab, as the code block's Copy is, and copy with Enter" in {
      val v = view("```\ncode\n```\n\n> Reached by the keys.")
      onScreen(v) {
        val copy = buttons(code(v)).head
        val quoted = buttons(quote(v)).head
        fx(copy.focus())
        press(KeyCode.TAB)
        eventually(Focus.focused().exists(_ eq quoted)) shouldBe true
        shown(quote(v)) shouldBe 1.0
        press(KeyCode.ENTER)
        eventually(quoted.acknowledging) shouldBe true
        fx(clipboard) shouldBe "Reached by the keys."
        press(KeyCode.TAB, shift = true)
        eventually(Focus.focused().exists(_ eq copy)) shouldBe true
      }
    }

    "always show it, 44 points square, without a fine pointer" in withArgs("pointer" -> "false") {
      val v = view("> On a phone.\n\n```\ncode\n```")
      onScreen(v) {
        val q = quote(v)
        val b = buttons(q).head
        fx((b.size.width(), b.size.height())) shouldBe (44.0, 44.0)
        shown(q) shouldBe 1.0
        fx(q.size.height()) should be >= 44.0
        val words = fx(all(q).collect { case p: ParagraphView => p }.head)
        fx(words.absoluteLeft + words.size.width()) should be <= fx(b.absoluteLeft - BlockActionBar.apart + 0.01)
        // the code block's Copy is a finger's size too, in a header as tall
        val c = buttons(code(v)).head
        fx((c.size.width(), c.size.height())) shouldBe (44.0, 44.0)
        fx(code(v).children().collectFirst { case s: ScrollContainer => s.position.top() }) shouldBe Some(44.0)
        copiedBy(b) shouldBe "On a phone."
      }
    }

    "have none where there is no clipboard, its words taking all the room" in withArgs("clipboard" -> "false") {
      val v = view("> No clipboard.")
      onScreen(v) {
        buttons(v) shouldBe Nil
        val q = quote(v)
        fx(all(q).collect { case p: ParagraphView => p.size.width() }.head) shouldBe (600.0 - 14.0)
      }
    }

    "say its words in the language in use, made in another" in {
      val was = fx(everyui.i18n.Strings.language())
      def to(code: String): Unit = fx(everyui.i18n.Strings.language @= everyui.i18n.Language(code, code, code))
      to("en")
      try {
        val v = view("> Quoted.\n\n```\ncode\n```")
        onScreen(v) {
          val q = buttons(quote(v)).head
          val c = buttons(code(v)).head
          fx((q.tooltip(), c.tooltip())) shouldBe ("Copy quote", "Copy")
          to("es")
          fx((q.tooltip(), q.semantics().label, c.tooltip())) shouldBe ("Copiar cita", "Copiar cita", "Copiar")
          // and "Copied" in it, once it has copied
          copiedBy(q) shouldBe "Quoted."
          fx(q.tooltip()) shouldBe "Copiado"
        }
      } finally fx(everyui.i18n.Strings.language @= was)
    }

    "have it in a chat's message by default" in {
      val m = fx(new MessageMarkdown(Val("> Quoted in a chat.\n\nA reply."), Val(500.0)))
      onScreen(m) {
        labels(m) shouldBe List("Copy quote")
        copiedBy(buttons(m).head) shouldBe "Quoted in a chat."
      }
    }
  }

  "MarkdownView.blockActions" should {
    "take Copy quote away from one view, which is drawn again without it" in {
      val v = view("> Quoted.\n\n```\ncode\n```")
      onScreen(v) {
        labels(v) shouldBe List("Copy quote", "Copy")
        fx(v.blockActions @= v.blockActions.get.filterNot(_ == BlockAction.copyQuote))
        labels(v) shouldBe List("Copy")
        fx(all(quote(v)).collect { case p: ParagraphView => p.size.width() }.head) shouldBe (600.0 - 14.0)
        // the other views keep theirs
        labels(fx(MarkdownView("> Elsewhere.", 400.0))) shouldBe List("Copy quote")
      }
    }

    "take a default away from every view made after" in {
      val was = fx(MarkdownView.blockActions.get)
      try {
        fx(MarkdownView.blockActions @= was.filterNot(_ == BlockAction.copyCode))
        val v = view("> Quoted.\n\n```\ncode\n```")
        onScreen(v) {
          labels(v) shouldBe List("Copy quote")
          fx(code(v).children().collectFirst { case s: ScrollContainer => s.position.top() }) shouldBe Some(0.0)
        }
        fx(MarkdownView.blockActions @= Nil)
        val none = view("> Quoted.\n\n```\ncode\n```")
        onScreen(none)(buttons(none) shouldBe Nil)
      } finally fx(MarkdownView.blockActions @= was)
    }

    "give an app's own action to the blocks it chooses, run it, and say what it did where it worked" in {
      var ran: List[String] = Nil
      var finish: Option[Boolean => Unit] = None
      val run: MarkdownBlock => List[BlockAction] = b => b.block match {
        case MdBlock.CodeBlock("scala", _, _) =>
          List(BlockAction.now(MaterialIcon.PlayArrow, "Run", done = "Started")(() => ran = ran :+ b.plain))
        case _ => Nil
      }
      val csv: MarkdownBlock => List[BlockAction] = b =>
        if (b.kind != BlockKind.Table) Nil
        else List(BlockAction(MaterialIcon.TableChart, "Copy as CSV", finished => finish = Some(finished),
          done = "Copied as CSV", spoken = "Copy the table as CSV"))
      val v = view("Words.\n\n```scala\nprintln(1)\n```\n\n```\nplain\n```\n\n| a | b |\n|---|---|\n| 1 | 2 |")
      onScreen(v) {
        fx(v.blockActions @= v.blockActions.get ++ List(run, csv))
        // after the code block's Copy, and only on the blocks they choose
        labels(code(v)) shouldBe List("Copy", "Run")
        val plainCode = fx(v.children().collect { case c: CodeBlockView => c }.last)
        labels(plainCode) shouldBe List("Copy")
        val frame = fx(v.children().collectFirst { case f: BlockFrame => f }.get)
        labels(frame) shouldBe List("Copy the table as CSV")
        // the words beside it kept from under it, and no frame for a paragraph none gave actions
        fx(frame.view.size.width() + BlockActionBar.across(1) + 4.0 + BlockActionBar.apart) shouldBe (600.0 +- 0.01)
        fx(v.children().head) shouldBe a[ParagraphView]
        // Run runs at once, and says so
        val go = buttons(code(v)).last
        fx(go.press())
        ran shouldBe List("println(1)")
        fx((go.acknowledging, go.tooltip())) shouldBe (true, "Started")
        // the table's, when it finishes: nothing said where it did not work, said where it did
        val table = frame.actionButtons.head
        fx(table.tooltip()) shouldBe "Copy as CSV"
        fx(table.press())
        fx(finish.get(false))
        fx(table.acknowledging) shouldBe false
        fx(table.press())
        fx(finish.get(true))
        fx((table.acknowledging, table.tooltip(), table.semantics().label)) shouldBe
          (true, "Copied as CSV", "Copied as CSV")
        eventually(!table.acknowledging) shouldBe true
        fx(table.semantics().label) shouldBe "Copy the table as CSV"
      }
    }

    "hand a provider what a block is, what it is in, and its words, as they are when it runs" in {
      var seen: List[(BlockKind, List[BlockKind])] = Nil
      var paragraph: Option[MarkdownBlock] = None
      val look: MarkdownBlock => List[BlockAction] = b => {
        seen = seen :+ (b.kind, b.within)
        if (b.kind == BlockKind.Paragraph && b.within.isEmpty) paragraph = Some(b)
        Nil
      }
      val was = fx(MarkdownView.blockActions.get)
      try {
        fx(MarkdownView.blockActions @= List(look))
        val v = view("# Head\n\nSome **words**\n\n> - item\n\n| a |\n|---|\n| 1 |\n\n```\nx\n```")
        onScreen(v) {
          seen.toSet shouldBe Set(
            (BlockKind.Heading, Nil), (BlockKind.Paragraph, Nil), (BlockKind.Quote, Nil),
            (BlockKind.List, List(BlockKind.Quote)), (BlockKind.Paragraph, List(BlockKind.List, BlockKind.Quote)),
            (BlockKind.Table, Nil), (BlockKind.Code, Nil))
          paragraph.get.plain shouldBe "Some words"
          paragraph.get.block shouldBe MdBlock.Paragraph(List(MdInline.Text("Some "),
            MdInline.Strong(List(MdInline.Text("words")))))
        }
      } finally fx(MarkdownView.blockActions @= was)
    }
  }
}

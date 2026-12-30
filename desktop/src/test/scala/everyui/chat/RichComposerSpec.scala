package everyui.chat

import everyui.async.Task
import everyui.component.{Component, ToggleButton}
import everyui.focus.Focus
import everyui.i18n.Words
import everyui.menu.{MenuItem, MenuRow}
import everyui.rich.{BlockKind, FormatBar, Mark, RichDoc, RichPos, RichRange, RichTextEditor}
import everyui.text.TextArea
import everyui.{FxSpec, ui}
import javafx.scene.control.TextInputControl
import javafx.scene.image.WritableImage
import javafx.scene.input.{ClipboardContent, DataFormat, KeyCode, KeyEvent}
import javafx.scene.paint.Color
import reactify.*

/** A composer written in as rich text (`Composer.rich`) on the desktop backend, where the rich field is its Markdown
  * in a text area: what a plain composer does, run in both (Enter, the suggestion, completions, a reply holding Enter,
  * a queued message put back, a pasted picture); the Markdown each mark and block sends; the toolbar's buttons over a
  * mixed choice; the keys; the toolbar floating over words chosen; `enterSends` both ways; Enter sending in a list or a
  * block of code, and Shift+Enter going on with it until an empty item ends it (Enter with `enterSends` off); and a
  * rich editor on its own going on with a list with Enter, as before. */
class RichComposerSpec extends FxSpec {
  private var sent: List[Draft] = Nil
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
    fx {
      ui.children.clear()
      Focus.focused @= None
    }
    super.afterAll()
  }

  private def make(rich: Boolean): Composer = fx {
    sent = Nil
    val c = new Composer(d => sent = sent :+ d,
      complete = Some((t, p) => Task(Vector("grace", "greta", "ada").filter(_.startsWith(p)).map(n =>
        Completion(n, t.toString + n)))),
      triggers = List(CompletionTrigger('@')), accept = List("image/*", ".txt"), maxSize = Some(1000000L),
      touch = false)
    c.rich @= rich
    ui.children.clear()
    Focus.focused @= None
    ui.children += c
    c.focusField()
    c
  }

  private def press(code: KeyCode, shift: Boolean = false, ctrl: Boolean = false): Unit = fx {
    javafx.event.Event.fireEvent(window, new KeyEvent(KeyEvent.KEY_PRESSED, "", "", code, shift, ctrl, false, false))
    javafx.event.Event.fireEvent(window, new KeyEvent(KeyEvent.KEY_RELEASED, "", "", code, shift, ctrl, false, false))
  }

  // the text area written in: the plain field's, or the rich editor's Markdown
  // (on the JavaFX thread: in an `fx` or an `eventually`, which waits there)
  private def area(c: Composer): TextArea = if (c.rich()) c.richField.editor.area.get else c.field
  private def caret(c: Composer): Int = area(c).field.get.caret

  // every `T` under `c`, in tree order
  private def under[T](c: Component)(using t: scala.reflect.ClassTag[T]): Vector[T] = {
    var found = Vector.empty[T]
    var pending = List(c)
    while (pending.nonEmpty) {
      val at = pending.head
      pending = at.childComponents.toList ::: pending.tail
      at match {
        case x: T => found = found :+ x
        case _ => ()
      }
    }
    found
  }

  private def done(c: Composer): Unit = fx {
    ui.children.clear()
    c.dispose()
    Focus.focused @= None
  }

  List(false, true).foreach { rich =>
    val mode = if (rich) "A rich composer" else "A plain composer"

    mode should {
      "send with Enter and clear, Shift+Enter not" in {
        val c = make(rich)
        fx(c.text @= "Hello")
        press(KeyCode.ENTER, shift = true)
        sent shouldBe Nil
        fx(c.text @= "Hello")
        press(KeyCode.ENTER)
        sent.map(_.text) shouldBe List("Hello")
        fx(c.text()) shouldBe ""
        done(c)
      }
      "hold Enter while a reply comes" in {
        val c = make(rich)
        fx {
          c.busy @= true
          c.text @= "Next"
        }
        press(KeyCode.ENTER)
        sent shouldBe Nil
        fx(c.text()) shouldBe "Next"
        // Stop a button of its own before Send, which stays last and out of use; gone with the reply
        val parts = fx(under[Component](c).filter(p => p.isInstanceOf[StopButton] || p.isInstanceOf[SendButton]))
        fx(parts.map(_.kind)) shouldBe Vector("StopButton", "SendButton")
        fx(under[SendButton](c).head.usable()) shouldBe false
        fx(c.busy @= false)
        fx(under[StopButton](c)).isEmpty shouldBe true
        done(c)
      }
      "take the suggestion with Tab" in {
        val c = make(rich)
        fx(c.suggestion @= Some("Tell me more"))
        press(KeyCode.TAB)
        fx(c.text()) shouldBe "Tell me more"
        done(c)
      }
      "put a completion in place of the word at the caret" in {
        val c = make(rich)
        fx(c.text @= "hi @g")
        fx(area(c).field.get.moveCaret(5))
        eventually(ui.children().exists(_.isInstanceOf[CompletionPopup])) shouldBe true
        press(KeyCode.DOWN)
        press(KeyCode.ENTER)
        fx(c.text()) shouldBe "hi @greta "
        sent shouldBe Nil
        eventually(area(c).field.get.caret == 10) shouldBe true
        done(c)
      }
      "with enterSends off, start a new line with Enter and send with Primary+Enter" in {
        val c = make(rich)
        fx {
          c.enterSends @= false
          c.text @= "Hello"
        }
        press(KeyCode.ENTER)
        sent shouldBe Nil
        press(KeyCode.ENTER, ctrl = true)
        sent.length shouldBe 1
        sent.head.text.trim shouldBe "Hello"
        done(c)
      }
      "queue a message while a reply comes, and put it back to edit as it was" in {
        val c = make(rich)
        fx {
          c.queueWhileBusy @= true
          c.busy @= true
          c.text @= "**bold** words"
        }
        press(KeyCode.ENTER)
        fx(c.queue().map(_.text)) shouldBe List("**bold** words")
        fx(c.text()) shouldBe ""
        fx(c.edit(c.queue().head))
        fx(c.text()) shouldBe "**bold** words"
        if (rich) {
          fx(c.richField.value()) shouldBe "**bold** words"
          fx(c.richField.editor.document().blocks.head.inlines.head) shouldBe
            everyui.rich.RichInline.Text("bold", Set(Mark.Bold))
        }
        done(c)
      }
      "take a pasted picture as a chip, and pasted words as words" in {
        val c = make(rich)
        fx {
          val image = new WritableImage(4, 3)
          (0 until 4).foreach(x => (0 until 3).foreach(y =>
            image.getPixelWriter.setColor(x, y, Color.rgb(x * 60, y * 80, 9))))
          val content = new ClipboardContent()
          content.putImage(image)
          javafx.scene.input.Clipboard.getSystemClipboard.setContent(content)
        }
        fx(area(c).field.get.node.fx.asInstanceOf[TextInputControl].paste())
        eventually(c.attachments().nonEmpty) shouldBe true
        fx {
          val content = new ClipboardContent()
          content.putString("pasted words")
          javafx.scene.input.Clipboard.getSystemClipboard.setContent(content)
        }
        fx(area(c).field.get.node.fx.asInstanceOf[TextInputControl].paste())
        eventually(c.text().contains("pasted words")) shouldBe true
        fx(c.attachments().length) shouldBe 1
        done(c)
      }
    }
  }

  // the rich composer's words chosen from `from` to `to` in its one paragraph
  private def choose(c: Composer, from: Int, to: Int): Unit =
    fx(c.richField.editor.select(RichRange(RichPos(0, from), RichPos(0, to))))

  "A rich composer's Markdown" should {
    val marks: List[(String, Mark, String)] = List(("bold", Mark.Bold, "**plain**"), ("italic", Mark.Italic, "*plain*"),
      ("underline", Mark.Underline, "<u>plain</u>"), ("strikethrough", Mark.Strike, "~~plain~~"),
      ("inline code", Mark.Code, "`plain`"))
    marks.foreach { m =>
      ("send " + m._1 + " as " + m._3) in {
        val c = make(rich = true)
        fx(c.text @= "plain")
        choose(c, 0, 5)
        fx(c.richField.editor.toggleMark(m._2))
        fx(c.text()) shouldBe m._3
        press(KeyCode.ENTER, ctrl = true)
        sent.map(_.text) shouldBe List(m._3)
        done(c)
      }
    }
    val kinds: List[(String, BlockKind, String)] = List(("a block quote", BlockKind.Quote, "> plain"),
      ("a code block", BlockKind.Code(), "```\nplain\n```"), ("a numbered list", BlockKind.Numbered(), "1. plain"),
      ("a bulleted list", BlockKind.Bullet(), "- plain"))
    kinds.foreach { k =>
      ("send " + k._1 + " as its Markdown") in {
        val c = make(rich = true)
        fx(c.text @= "plain")
        choose(c, 0, 5)
        fx(c.richField.editor.toggleKind(k._2))
        fx(c.text()) shouldBe k._3
        press(KeyCode.ENTER, ctrl = true)
        sent.map(_.text) shouldBe List(k._3)
        done(c)
      }
    }
    "send a link made of the words chosen" in {
      val c = make(rich = true)
      fx(c.text @= "plain")
      fx(c.richField.link(RichRange(RichPos(0, 0), RichPos(0, 5)), "https://example.com"))
      fx(c.text()) shouldBe "[plain](https://example.com)"
      done(c)
    }
  }

  "A rich composer's toolbar" should {
    "show with Formatting, its buttons on only where the whole choice has their format, and press over a mixed one" in {
      val c = make(rich = true)
      fx {
        c.formatting @= true
        c.text @= "one **two**"
      }
      val bar = fx(under[FormatBar](c).headOption)
      bar.nonEmpty shouldBe true
      val bold = fx(bar.get.button(Words("keys.bold")).get)
      choose(c, 0, 7)
      fx(bold.on()) shouldBe false
      choose(c, 4, 7)
      fx(bold.on()) shouldBe true
      choose(c, 0, 7)
      fx(bold.activate())
      fx(c.text()) shouldBe "**one two**"
      fx(bold.on()) shouldBe true
      fx(bar.get.button(FormatBar.quote).get.on()) shouldBe false
      fx(bar.get.button(FormatBar.quote).get.activate())
      fx(c.text()) shouldBe "> **one two**"
      fx(bar.get.button(FormatBar.quote).get.on()) shouldBe true
      fx(c.formatting @= false)
      fx(under[FormatBar](c)) shouldBe empty
      done(c)
    }
    "be turned over in the \"+\" menu where the app has it there, ticked while it shows, the caret left where it was" in {
      val c = make(rich = true)
      def button: Option[ToggleButton] = under[ToggleButton](c).headOption
      def entry: Option[MenuItem] = c.plusEntries.find(_.label == FormatBar.formatting)
      fx(button.nonEmpty) shouldBe true
      fx(entry) shouldBe None
      fx(c.text @= "one two")
      fx(area(c).field.get.moveCaret(3))
      eventually(caret(c) == 3) shouldBe true
      // as the person writes: the field keeps the focus, its words and its caret
      var left = 0
      fx(c.input.inFocus.attach(on => if (!on) left += 1))
      fx(c.formattingInMenu @= true)
      fx(button) shouldBe None
      fx(entry.map(_.checked)) shouldBe Some(Some(false))
      fx(left) shouldBe 0
      fx(caret(c)) shouldBe 3
      // from the menu itself: the toolbar shows, and the words have the focus back
      List(true, false).foreach { on =>
        fx(everyui.menu.Menu.below(c, c.plusEntries))
        eventually(!c.input.inFocus()) shouldBe true
        val row = fx(ui.children().toVector.flatMap(k => under[MenuRow](k)).find(_.item.label == FormatBar.formatting).get)
        fx(row.item.checked) shouldBe Some(!on)
        fx(row.chosen @= (()))
        eventually(c.input.inFocus()) shouldBe true
        fx(c.formatting()) shouldBe on
        fx(under[FormatBar](c).nonEmpty) shouldBe on
        fx(caret(c)) shouldBe 3
        fx(c.text()) shouldBe "one two"
      }
      fx(c.formattingInMenu @= false)
      fx(button.nonEmpty) shouldBe true
      fx(entry) shouldBe None
      // a plain field has nothing to format
      fx(c.formattingInMenu @= true)
      fx(c.rich @= false)
      fx(entry) shouldBe None
      done(c)
    }
    "float over the words chosen, within the window, and go once nothing is chosen" in {
      val c = make(rich = true)
      fx(c.text @= "hello there")
      fx(c.focusField())
      choose(c, 0, 5)
      eventually(c.floatingBar.nonEmpty) shouldBe true
      val b = fx(c.floatingBar.get)
      fx(b.position.left()) should be >= 0.0
      fx(b.position.top()) should be >= 0.0
      fx(b.position.left() + b.size.width()) should be <= fx(ui.size.width())
      choose(c, 5, 5)
      eventually(c.floatingBar.isEmpty) shouldBe true
      fx(c.formatting @= true)
      choose(c, 0, 5)
      Thread.sleep(200L)
      fx(c.floatingBar) shouldBe None
      done(c)
    }
  }

  "A rich composer's keys" should {
    "bold, strike and code what is chosen: Primary+B, Primary+Shift+X, Primary+E" in {
      val c = make(rich = true)
      fx(c.text @= "plain")
      choose(c, 0, 5)
      press(KeyCode.B, ctrl = true)
      eventually(c.text() == "**plain**") shouldBe true
      fx(c.text @= "plain")
      choose(c, 0, 5)
      press(KeyCode.X, shift = true, ctrl = true)
      eventually(c.text() == "~~plain~~") shouldBe true
      fx(c.text @= "plain")
      choose(c, 0, 5)
      press(KeyCode.E, ctrl = true)
      eventually(c.text() == "`plain`") shouldBe true
      sent shouldBe Nil
      done(c)
    }
  }

  // `words` written in `c`'s rich field, the caret put at their end
  private def writeAtEnd(c: Composer, words: String): Unit = {
    fx(c.text @= words)
    fx(c.richField.caretToEnd())
    eventually(caret(c) == words.length) shouldBe true
  }

  "Enter in a rich composer's list" should {
    "send, as it does anywhere (0.1.106)" in {
      val c = make(rich = true)
      writeAtEnd(c, "1. a")
      fx(c.richField.inBlock) shouldBe true
      press(KeyCode.ENTER)
      sent.map(_.text) shouldBe List("1. a")
      fx(c.text()) shouldBe ""
      done(c)
    }
    "send in a fenced code block too" in {
      val c = make(rich = true)
      writeAtEnd(c, "```\nval x = 1")
      fx(c.richField.inBlock) shouldBe true
      press(KeyCode.ENTER)
      sent.length shouldBe 1
      done(c)
    }
    "with enterSends off, begin the next item, and send with Primary+Enter" in {
      val c = make(rich = true)
      fx(c.enterSends @= false)
      writeAtEnd(c, "1. a")
      press(KeyCode.ENTER)
      eventually(c.text() == "1. a\n2. ") shouldBe true
      sent shouldBe Nil
      press(KeyCode.ENTER, ctrl = true)
      sent.length shouldBe 1
      done(c)
    }
  }

  "Shift+Enter in a rich composer's list" should {
    "begin the next item, and in an empty one end the list, sending nothing (0.1.106)" in {
      val c = make(rich = true)
      writeAtEnd(c, "- a")
      press(KeyCode.ENTER, shift = true)
      eventually(c.text() == "- a\n- ") shouldBe true
      press(KeyCode.ENTER, shift = true)
      eventually(c.text() == "- a\n\n") shouldBe true
      sent shouldBe Nil
      fx(c.richField.inBlock) shouldBe false
      writeAtEnd(c, "1. a")
      press(KeyCode.ENTER, shift = true)
      eventually(c.text() == "1. a\n2. ") shouldBe true
      sent shouldBe Nil
      press(KeyCode.ENTER)
      sent.length shouldBe 1
      done(c)
    }
    "go on with a quote, an empty line of it ending it" in {
      val c = make(rich = true)
      writeAtEnd(c, "> a")
      fx(c.richField.inBlock) shouldBe true
      press(KeyCode.ENTER, shift = true)
      eventually(c.text() == "> a\n> ") shouldBe true
      press(KeyCode.ENTER, shift = true)
      eventually(c.text() == "> a\n\n") shouldBe true
      sent shouldBe Nil
      done(c)
    }
    "go on with a fenced code block until it is closed" in {
      val c = make(rich = true)
      writeAtEnd(c, "```\nval x = 1")
      fx(c.richField.inBlock) shouldBe true
      press(KeyCode.ENTER, shift = true)
      eventually(c.text() == "```\nval x = 1\n") shouldBe true
      sent shouldBe Nil
      writeAtEnd(c, "```\nval x = 1\n```\ndone")
      fx(c.richField.inBlock) shouldBe false
      done(c)
    }
  }

  "A rich editor on its own (not a composer's)" should {
    "go on with a list with Enter, as before (0.1.106), and `enter` do the same" in {
      val e = fx {
        val r = new RichTextEditor(RichDoc.empty, 300.0, 24.0, 200.0, grow = true)
        ui.children.clear()
        Focus.focused @= None
        ui.children += r
        r.focus()
        r.area.foreach(_.editing @= true)
        r.area.get.value @= "- a"
        r
      }
      fx(e.area.get.field.get.moveCaret(3))
      eventually(e.area.get.field.get.caret == 3) shouldBe true
      press(KeyCode.ENTER)
      eventually(e.area.get.value() == "- a\n- ") shouldBe true
      press(KeyCode.ENTER)
      eventually(e.area.get.value() == "- a\n\n") shouldBe true
      fx {
        e.area.get.value @= "1. a"
        e.area.get.field.get.moveCaret(4)
      }
      eventually(e.area.get.field.get.caret == 4) shouldBe true
      fx(e.enter())
      eventually(e.area.get.value() == "1. a\n2. ") shouldBe true
      fx {
        ui.children.clear()
        e.dispose()
        Focus.focused @= None
      }
    }
  }

  "A rich composer's line" should {
    "give its words a line's box, grow by its lines and come back to a line, as a plain one does (0.1.101)" in {
      val box = fx(Composer.defaults.geometry().lineHeight)
      val heights = List(false, true).map { rich =>
        val c = make(rich)
        if (rich) fx(c.richField.editor.look().lineBox) shouldBe box
        val empty = fx(c.size.height())
        fx(c.text @= "one")
        val one = fx(c.size.height())
        fx(c.text @= "one\ntwo")
        eventually(c.size.height() > one) shouldBe true
        val two = fx(c.size.height())
        fx(c.text @= "one\ntwo\nthree")
        eventually(c.size.height() > two) shouldBe true
        val three = fx(c.size.height())
        fx(c.text @= "")
        eventually(c.size.height() == empty) shouldBe true
        done(c)
        List(empty, one, two, three)
      }
      // (a line tall with one line as empty; the rich field's Markdown is drawn at the text area's own size here, so
      // its grown heights are not the plain one's to the pixel)
      heights.foreach(h => h.head shouldBe h(1))
    }
  }
}

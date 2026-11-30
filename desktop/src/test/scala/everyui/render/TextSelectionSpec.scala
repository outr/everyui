package everyui.render

import everyui.chat.{ChatEntry, ChatView, Participant}
import everyui.component.{Component, Container, RichText, TextView}
import everyui.markdown.MarkdownView
import everyui.{Color, FxSpec, ui}
import javafx.geometry.Point2D
import javafx.scene.input.{KeyCode, KeyEvent, MouseButton, MouseEvent}
import reactify.*

/** Words selected with the pointer on the JavaFX desktop, as the web selects a page's and the Qt layer does: a drag
  * across words that can be selected (`Component.selectable`) selects them, across lines and on into the next words; a
  * double click a word, a third the words of the node, Shift and a click carry it on; Ctrl+C copies them, a Markdown
  * message as Markdown copies (clean HTML and prose: `SelectionCopy`), and they are lit behind their letters
  * (`TextSelection`). The pointer's presses, moves and releases are the window's own events, sent to the node under
  * them (and the moves and the release to the one pressed, as JavaFX sends a drag), in the window only. */
class TextSelectionSpec extends FxSpec {
  private var pressedOn: javafx.scene.Node = null

  // the primary button pressed (with its count of clicks), moved held, or released at the window's point
  private def mouse(kind: javafx.event.EventType[MouseEvent], x: Double, y: Double, clicks: Int = 1,
                    shift: Boolean = false): Unit = fx {
    // laid out as a pulse lays the window out before the pointer is heard
    Host.root.applyCss()
    Host.root.layout()
    val target = if (kind == MouseEvent.MOUSE_PRESSED || pressedOn == null) {
      val at = TextSelection.nodeAt(new Point2D(x, y))
      if (at == null) Host.root else at
    } else pressedOn
    if (kind == MouseEvent.MOUSE_PRESSED) pressedOn = target
    if (kind == MouseEvent.MOUSE_RELEASED) pressedOn = null
    val held = kind != MouseEvent.MOUSE_RELEASED
    javafx.event.Event.fireEvent(target, new MouseEvent(kind, x, y, x, y, MouseButton.PRIMARY, clicks, shift, false,
      false, false, held, false, false, false, false, false, null))
  }

  private def drag(x: Double, y: Double, toX: Double, toY: Double): Unit = {
    mouse(MouseEvent.MOUSE_PRESSED, x, y)
    (1 to 6).foreach(i => mouse(MouseEvent.MOUSE_DRAGGED, x + (toX - x) * i / 6.0, y + (toY - y) * i / 6.0))
    mouse(MouseEvent.MOUSE_RELEASED, toX, toY)
  }

  private def click(x: Double, y: Double, clicks: Int = 1, shift: Boolean = false): Unit = {
    mouse(MouseEvent.MOUSE_PRESSED, x, y, clicks, shift)
    mouse(MouseEvent.MOUSE_RELEASED, x, y, clicks, shift)
  }

  private def selected(): String = fx(Platform.selectedText())

  // Ctrl+C in the window, and what it put on the clipboard
  private def copied(): String = fx {
    val clipboard = javafx.scene.input.Clipboard.getSystemClipboard
    val empty = new javafx.scene.input.ClipboardContent
    empty.putString("")
    clipboard.setContent(empty)
    javafx.event.Event.fireEvent(window, new KeyEvent(KeyEvent.KEY_PRESSED, "c", "c", KeyCode.C, false, true, false, false))
    javafx.event.Event.fireEvent(window, new KeyEvent(KeyEvent.KEY_RELEASED, "c", "c", KeyCode.C, false, true, false, false))
    javafx.event.Event.fireEvent(window, new KeyEvent(KeyEvent.KEY_RELEASED, "", "", KeyCode.CONTROL, false, false, false, false))
    Option(clipboard.getString).getOrElse("")
  }

  // a white page in the window, what `fill` puts on it, and the page let go after `check`
  private def page[T](fill: Container => T)(check: T => Unit): Unit = {
    val (p, made) = fx {
      val p = new Container
      p.size.width @= 800.0
      p.size.height @= 600.0
      p.backgroundColor @= Color.White
      val made = fill(p)
      ui.children.clear()
      ui.children += p
      (p, made)
    }
    try check(made)
    finally {
      click(790.0, 590.0)
      fx {
        ui.children.clear()
        p.dispose()
      }
    }
  }

  private def words(text: String, x: Double, y: Double): TextView = new TextView {
    content @= text
    font.size @= 20.0
    color @= Color.Black
    position.left @= x
    position.top @= y
  }

  // two lines of words that can be selected, at (20, 20) and (20, 60), and a line that cannot, at (20, 140)
  private def lines(p: Container): (Container, TextView, TextView, TextView) = {
    val first = words("Hello world", 0.0, 0.0)
    val second = words("Second line here", 0.0, 40.0)
    val holder = new Container
    holder.position.left @= 20.0
    holder.position.top @= 20.0
    holder.size.width @= 600.0
    holder.size.height @= 100.0
    holder.children ++= List(first, second)
    holder.selectable @= true
    val plain = words("Not to be selected", 20.0, 140.0)
    p.children ++= List(holder, plain)
    (holder, first, second, plain)
  }

  "Words that can be selected" should {
    "be selected by a drag across them, on into the next, and copied by Ctrl+C" in page(lines) { case (_, first, _, _) =>
      fx(Platform.selectsText()) shouldBe true
      // from the first line's start to past the second's end
      drag(21.0, 30.0, 615.0, 70.0)
      selected() shouldBe "Hello world\nSecond line here"
      copied() shouldBe "Hello world\nSecond line here"
      // from inside the first word to inside the second: a part of the first line alone
      val w = fx(first.size.width())
      drag(20.0 + w * 0.2, 30.0, 20.0 + w * 0.8, 30.0)
      val part = selected()
      part should not be empty
      "Hello world".contains(part) shouldBe true
      part.length should be < "Hello world".length
      copied() shouldBe part
      // and back from past the second line's end to the first's start, in the box that can be selected
      drag(615.0, 70.0, 21.0, 30.0)
      selected() shouldBe "Hello world\nSecond line here"
    }

    "be chosen a word at a time by a double click, all of a node's by a third, and carried on by Shift and a click" in page(lines) { case (_, _, second, _) =>
      click(24.0, 30.0)
      click(24.0, 30.0, clicks = 2)
      selected() shouldBe "Hello"
      click(24.0, 30.0, clicks = 3)
      selected() shouldBe "Hello world"
      click(21.0, 30.0)
      click(20.0 + fx(second.size.width()) + 30.0, 70.0, shift = true)
      selected() shouldBe "Hello world\nSecond line here"
    }

    "leave words that cannot be selected alone, keep the selection under a press on what hears a click, and let it go under a press elsewhere" in page { p =>
      val made = lines(p)
      val button = new Container
      button.position.left @= 300.0
      button.position.top @= 200.0
      button.size.width @= 80.0
      button.size.height @= 30.0
      button.backgroundColor @= Color.fromHex("#cccccc")
      button.event.click.attach(_ => ())
      p.children += button
      made
    } { _ =>
      drag(10.0, 150.0, 400.0, 150.0)
      selected() shouldBe ""
      drag(21.0, 30.0, 615.0, 30.0)
      selected() shouldBe "Hello world"
      click(340.0, 215.0)
      selected() shouldBe "Hello world"
      click(700.0, 400.0)
      selected() shouldBe ""
      copied() shouldBe ""
    }

    "be lit behind their letters while they are selected" in page(lines) { case (_, first, _, _) =>
      def lit(): Int = fx {
        val shot = window.snapshot(null)
        val px = shot.getPixelReader
        // the pixels over the first line's box that are neither white nor grey: lit
        (20 until 20 + first.size.width().toInt).flatMap(x => (20 until 44).map(y => px.getArgb(x, y))).count { c =>
          val (r, b) = ((c >> 16) & 0xff, c & 0xff)
          b > r + 30
        }
      }
      lit() shouldBe 0
      drag(21.0, 30.0, 615.0, 30.0)
      lit() should be > (fx(first.size.width()).toInt * 10)
      click(700.0, 400.0)
      lit() shouldBe 0
    }
  }

  "Markdown's words" should {
    "be copied as Markdown copies them: their marks, links, lists and code as clean HTML and prose" in page { p =>
      val md = new MarkdownView("Some **bold** and `code` with a [link](https://example.com/).\n\n- one\n- two\n\n" +
        "```\nval x = 1\n```\n\nThe end.")
      md.position.left @= 20.0
      md.position.top @= 20.0
      md.size.width @= 600.0
      md.selectable @= true
      p.children += md
      md
    } { md =>
      drag(21.0, 26.0, 615.0, 20.0 + fx(md.size.height()) - 2.0)
      val plain = selected()
      plain should include("Some bold and code with a link.")
      plain should include("one")
      plain should include("val x = 1")
      plain should include("The end.")
      val (html, prose) = fx(TextSelection.selection()).get
      html should include("<strong>bold</strong>")
      html should include("<code>code</code>")
      html should include("<a href=\"https://example.com/\">link</a>")
      html should include("<li>")
      html should include("<pre>")
      prose should include("val x = 1")
      copied() shouldBe prose
    }
  }

  "A chat's messages" should {
    "be selected by a drag across a message's words, not dragged as a row, and copied by Ctrl+C" in page { p =>
      val ada = Participant("u-ada", "Ada")
      val chat = new ChatView(Var(Vector(
        ChatEntry.message("m1", ada, self = false, "The socket drops after a minute idle."),
        ChatEntry.message("m2", ada, self = false, "I ran the **tests** again and they pass.")
      )))
      chat.size.width @= 600.0
      chat.size.height @= 500.0
      p.children += chat
      chat
    } { chat =>
      // the first message's words, where the transcript drew them
      def all(c: Component): Vector[Component] = c +: c.childComponents.flatMap(all)
      eventually(all(chat).exists {
        case r: RichText => r.runs().map(_.text).mkString.contains("socket")
        case _ => false
      }) shouldBe true
      val words = fx(all(chat).filter {
        case r: RichText => r.runs().map(_.text).mkString.contains("socket")
        case t: TextView => t.content().contains("socket")
        case _ => false
      })
      words should not be empty
      val (x, y, w, h) = fx((words.head.absoluteLeft, words.head.absoluteTop, words.head.size.width(), words.head.size.height()))
      drag(x + 1.0, y + h / 2.0, x + w * 0.6, y + h / 2.0)
      val chosen = selected()
      chosen should startWith("The socket")
      copied() shouldBe chosen
      fx(words.head.node.holdsSelection()) shouldBe true
      // Select all (the context menu's, Ctrl+A): every message's words
      fx(chat.transcript.list.selectText())
      selected() should (include("The socket drops") and include("again and they pass."))
      fx(chat.transcript.menuFor(chat.entries().head).map(_.label)) should contain(everyui.chat.ChatWords.copy)
    }
  }
}

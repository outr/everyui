package everyui.qt

import everyui.Color
import everyui.chat.{ChatEntry, ChatView, Participant}
import everyui.component.{Container, RichText, TextView}
import everyui.markdown.MarkdownView
import everyui.render.{ClipboardAccess, Nodes, Platform, RenderNode, TextSelection}
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import reactify.*

/** Words selected with the pointer on the Qt backend, as the web selects a page's: a drag across words that can be
  * selected (`Component.selectable`) selects them, across lines and on into the next words; a double click a word, a
  * third the words of the node, Shift and a click carry it on; Ctrl+C copies them, a Markdown message as Markdown copies
  * (clean HTML and prose: `TextSelection`), and they are lit behind their letters. Driven through the layer's own input
  * (`eui_test_mouse`, `eui_test_chord`), in the window only. */
class QtSelectionSpec extends AnyWordSpec with Matchers with OnQtThread {
  QtLayerSpec.started

  private val ctrl = 1
  private val shift = 8

  private def drag(x: Double, y: Double, toX: Double, toY: Double, held: Int = 0): Unit = {
    Abi.eui_test_mouse(1, x, y, held)
    (1 to 6).foreach(i => Abi.eui_test_mouse(2, x + (toX - x) * i / 6.0, y + (toY - y) * i / 6.0, held))
    Abi.eui_test_mouse(3, toX, toY, held)
  }
  private def click(x: Double, y: Double, held: Int = 0): Unit = {
    Abi.eui_test_mouse(1, x, y, held)
    Abi.eui_test_mouse(3, x, y, held)
  }
  private def doubleClick(x: Double, y: Double): Unit = {
    click(x, y)
    Abi.eui_test_mouse(4, x, y, 0)
    Abi.eui_test_mouse(3, x, y, 0)
  }
  private def copied(): String = {
    Abi.eui_clipboard_set("", "")
    Abi.eui_test_chord("C", ctrl)
    var got = ""
    ClipboardAccess.read(c => got = c.getOrElse(""))
    got
  }

  // a white page in the window, what `fill` puts on it, and the page let go after `check`
  private def page[T](fill: RenderNode => T)(check: T => Unit): Unit = {
    Abi.eui_window(0L, 800, 600, 1)
    val p = Nodes.container()
    p.setWidth(800.0)
    p.setHeight(600.0)
    p.setBackgroundColor("#ffffff")
    val made = fill(p)
    QtLayerSpec.rootNode.append(p)
    Abi.eui_test_pump(50.0)
    try check(made)
    finally {
      click(790.0, 590.0)
      p.dispose()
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
  private def lines(p: RenderNode): (Container, TextView, TextView, TextView) = {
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
    p.append(holder.node)
    p.append(plain.node)
    (holder, first, second, plain)
  }

  "Words that can be selected" should {
    "be selected by a drag across them, on into the next, and copied by Ctrl+C" in page(lines) { case (_, first, second, _) =>
      Platform.selectsText() shouldBe true
      // from the first line's start to past the second's end
      drag(21.0, 30.0, 615.0, 70.0)
      Platform.selectedText() shouldBe "Hello world\nSecond line here"
      copied() shouldBe "Hello world\nSecond line here"
      // from inside the first word to inside the second: a part of the first line alone
      val w = first.size.width()
      drag(20.0 + w * 0.2, 30.0, 20.0 + w * 0.8, 30.0)
      val part = Platform.selectedText()
      part should not be empty
      "Hello world".contains(part) shouldBe true
      part.length should be < "Hello world".length
      copied() shouldBe part
      // and back from past the second line's end to the first's start, in the box that can be selected
      drag(615.0, 70.0, 21.0, 30.0)
      Platform.selectedText() shouldBe "Hello world\nSecond line here"
    }

    "be chosen a word at a time by a double click, all of a node's by a third, and carried on by Shift and a click" in page(lines) { case (_, first, second, _) =>
      doubleClick(24.0, 30.0)
      Platform.selectedText() shouldBe "Hello"
      doubleClick(24.0, 30.0)
      Abi.eui_test_mouse(1, 24.0, 30.0, 0)
      Abi.eui_test_mouse(3, 24.0, 30.0, 0)
      Platform.selectedText() shouldBe "Hello world"
      click(21.0, 30.0)
      click(20.0 + second.size.width() + 30.0, 70.0, shift)
      Platform.selectedText() shouldBe "Hello world\nSecond line here"
    }

    "leave words that cannot be selected alone, keep the selection under a press on what hears a click, and let it go under a press elsewhere" in page { p =>
      val made = lines(p)
      var clicks = 0
      val button = new Container
      button.position.left @= 300.0
      button.position.top @= 200.0
      button.size.width @= 80.0
      button.size.height @= 30.0
      button.backgroundColor @= Color.fromHex("#cccccc")
      button.event.click.attach(_ => clicks += 1)
      p.append(button.node)
      made
    } { case (_, _, _, plain) =>
      drag(10.0, 150.0, 400.0, 150.0)
      Platform.selectedText() shouldBe ""
      drag(21.0, 30.0, 615.0, 30.0)
      Platform.selectedText() shouldBe "Hello world"
      click(340.0, 215.0)
      Platform.selectedText() shouldBe "Hello world"
      click(700.0, 400.0)
      Platform.selectedText() shouldBe ""
      copied() shouldBe ""
    }

    "be let go under a press on the page where the window's root hears a click, as on JavaFX, a page's body being no button" in page(lines) { _ =>
      var heard = 0
      QtLayerSpec.rootNode.onPointer(everyui.event.PointerKind.Click, (_, _) => heard += 1)
      drag(21.0, 30.0, 615.0, 30.0)
      Platform.selectedText() shouldBe "Hello world"
      click(700.0, 400.0)
      heard should be > 0
      Platform.selectedText() shouldBe ""
    }

    "be let go by a finger's tap, which selects nothing, as on JavaFX" in page(lines) { _ =>
      val finger = 16
      drag(21.0, 30.0, 615.0, 30.0)
      Platform.selectedText() shouldBe "Hello world"
      click(24.0, 70.0, finger)
      Platform.selectedText() shouldBe ""
      drag(21.0, 30.0, 615.0, 30.0, finger)
      Platform.selectedText() shouldBe ""
    }

    "be let go once they have left the window, and not come back with them, as on JavaFX" in page(p => (p, lines(p))) {
      case (p, (holder, _, _, plain)) =>
        drag(21.0, 30.0, 615.0, 30.0)
        Platform.selectedText() shouldBe "Hello world"
        holder.node.remove()
        plain.selectable @= true   // the selection drawn again while its words are out of the window
        Abi.eui_test_pump(30.0)
        Platform.selectedText() shouldBe ""
        p.append(holder.node)
        plain.selectable @= false   // and again with them back
        Abi.eui_test_pump(30.0)
        Platform.selectedText() shouldBe ""
    }

    "be left uncopied by Ctrl+C while the field with the focus has words of its own chosen, as on JavaFX" in page { p =>
      lines(p)
      val field = Nodes.input(false)
      field.setX(20.0)
      field.setY(200.0)
      field.setWidth(200.0)
      field.setHeight(30.0)
      field.setValue("Field words")
      p.append(field)
      field
    } { field =>
      field.focusInput(true)
      field.setSelection(0, 5)
      Abi.eui_test_pump(30.0)
      drag(21.0, 30.0, 615.0, 30.0)
      Platform.selectedText() shouldBe "Hello world"
      copied() should not be "Hello world"
      // and copied once the field has none chosen
      field.setCaret(0)
      Abi.eui_test_pump(30.0)
      drag(21.0, 30.0, 615.0, 30.0)
      copied() shouldBe "Hello world"
      field.focusInput(false)
    }

    // with the app drawn larger too: its words laid out larger than they are drawn (Qt's layer, fineOf), each pointer's
    // place found among them and each lit as drawn
    for (zoom <- List(1.0, 1.25, 1.75, 2.0)) "be lit behind their letters while they are selected, the app drawn " + zoom + " times its size" in {
      Platform.setUiScale(zoom)
      try page(lines) { case (_, first, _, _) => litAt(zoom, first) }
      finally Platform.setUiScale(1.0)
    }
  }

  private def litAt(zoom: Double, first: TextView): Unit = {
    def lit(): Int = {
      val file = java.io.File.createTempFile("everyui-lit", ".png")
      try {
        Abi.eui_screenshot(file.getAbsolutePath)
        val size = new Array[Int](2)
        val px = Abi.eui_decode(java.nio.file.Files.readAllBytes(file.toPath), size)
        // the pixels over the first line's box that are neither white nor grey: lit, in the app's pixels (the screen's
        // are `s` to each of the app's: the window's 800 across, QT_SCALE_FACTOR, and the app's zoom)
        val s = size(0) / 800.0 * zoom
        def at(v: Double): Int = math.floor(v * s).toInt
        val box = (at(20.0) until at(20.0 + first.size.width()))
          .flatMap(x => (at(20.0) until at(44.0)).map(y => px(y * size(0) + x)))
        (box.count { c =>
          val (r, g, b) = ((c >> 16) & 0xff, (c >> 8) & 0xff, c & 0xff)
          b > r + 30
        } / (s * s)).round.toInt
      } finally file.delete()
    }
    lit() shouldBe 0
    drag(21.0 * zoom, 30.0 * zoom, math.min(615.0 * zoom, 790.0), 30.0 * zoom)
    Abi.eui_test_pump(30.0)
    Platform.selectedText() shouldBe "Hello world"
    lit() should be > (first.size.width().toInt * 10)
    // a word chosen by a double click on its letters
    doubleClick((20.0 + first.size.width() * 0.8) * zoom, 30.0 * zoom)
    Abi.eui_test_pump(30.0)
    Platform.selectedText() shouldBe "world"
    click(700.0, 400.0)
    Abi.eui_test_pump(30.0)
    lit() shouldBe 0
  }

  "Markdown's words" should {
    "be copied as Markdown copies them: their marks, links, lists and code as clean HTML and prose" in page { p =>
      val md = new MarkdownView("Some **bold** and `code` with a [link](https://example.com/).\n\n- one\n- two\n\n" +
        "```\nval x = 1\n```\n\nThe end.")
      md.position.left @= 20.0
      md.position.top @= 20.0
      md.size.width @= 600.0
      md.selectable @= true
      p.append(md.node)
      md
    } { md =>
      Abi.eui_test_pump(50.0)
      drag(21.0, 26.0, 615.0, 20.0 + md.size.height() - 2.0)
      val plain = Platform.selectedText()
      plain should include("Some bold and code with a link.")
      plain should include("one")
      plain should include("val x = 1")
      plain should include("The end.")
      val (html, prose) = TextSelection.selection().get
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
      p.append(chat.node)
      chat
    } { chat =>
      Abi.eui_test_pump(200.0)
      // the first message's words, where the transcript drew them
      def all(c: everyui.component.Component): Vector[everyui.component.Component] = c +: c.childComponents.flatMap(all)
      val words = all(chat).filter {
        case r: RichText => r.runs().map(_.text).mkString.contains("socket")
        case t: TextView => t.content().contains("socket")
        case _ => false
      }
      words should not be empty
      val (x, y, w, h) = (words.head.absoluteLeft, words.head.absoluteTop, words.head.size.width(), words.head.size.height())
      drag(x + 1.0, y + h / 2.0, x + w * 0.6, y + h / 2.0)
      val selected = Platform.selectedText()
      selected should startWith("The socket")
      copied() shouldBe selected
      words.head.node.holdsSelection() shouldBe true
      // Select all (the context menu's, Ctrl+A): every message's words
      chat.transcript.list.selectText()
      Platform.selectedText() should (include("The socket drops") and include("again and they pass."))
      chat.transcript.menuFor(chat.entries().head).map(_.label) should contain(everyui.chat.ChatWords.copy)
    }
  }
}

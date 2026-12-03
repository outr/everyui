package everyui.qt

import everyui.component.{Column, Container, ScrollContainer}
import everyui.rich.RichTextEditor
import everyui.text.TextArea
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** A growing box of lines in a page that scrolls keeps its caret in the window as it is typed into: once the box is at
  * its most its words scroll inside it, and the page around it follows the caret too (Voidcraft's email reply, a
  * RichTextEditor to 700 on Qt, its Markdown TextArea: after 40 lines the caret was below the window's bottom, the page
  * never moved). After each edit (typing, Enter, an undo) the caret's line shows in the field and in the window, the
  * page moved by the least that shows it (its line's foot at the window's foot, give or take a line) and not at all where
  * it showed. Typed as the system hands a keyboard's keys to the window, on both editions (and under raster in
  * `rasterTest`). */
class QtCaretRevealSpec extends AnyWordSpec with Matchers with OnQtThread {
  QtLayerSpec.started

  private val tall = 600.0

  // `box` 200 down a page as tall as the window, with room under it, focused; the page let go after `test`
  private def inPage(box: Container, area: TextArea)(test: ScrollContainer => Unit): Unit = {
    Abi.eui_window(0L, 800, tall.toInt, 1)
    def gap(h: Double): Container = {
      val c = new Container
      c.size.width @= 800.0
      c.size.height @= h
      c
    }
    val page = new ScrollContainer
    page.size.width @= 800.0
    page.size.height @= tall
    page.content.children += Column(0.0)(gap(200.0), box, gap(400.0))
    everyui.ui.children += page
    Abi.eui_test_pump(60.0)
    area.focus()
    Abi.eui_test_pump(60.0)
    try test(page)
    finally {
      everyui.ui.children -= page
      page.dispose()
      Abi.eui_test_pump(30.0)
    }
  }

  private def typed(words: String): Unit = {
    Abi.eui_test_window_type(words)
    Abi.eui_test_pump(60.0)
  }
  // (not `key`: Matchers' `key(Any)` would be taken for a call with one argument)
  private def press(name: String, modifiers: Int = 0): Unit = {
    Abi.eui_test_window_key(name, modifiers, 2)
    Abi.eui_test_pump(60.0)
  }

  // the caret's line in the window: its top and its foot; and in the field's box
  private def caret(area: TextArea): (Double, Double, Double, Double) = {
    val field = area.field.get
    val (top, h) = field.node.caretLine(false)
    (field.absoluteTop + top, field.absoluteTop + top + h, top, top + h)
  }

  // the caret's line within the field's box and the window's
  private def shows(area: TextArea, clue: String): Unit = {
    val (top, foot, inTop, inFoot) = caret(area)
    withClue(s"$clue: the caret's line at $top to $foot in the window, $inTop to $inFoot in a field ${area.field.get.size.height()} tall: ") {
      (foot - top) should be > 0.0
      inTop should be >= -0.5
      inFoot should be <= area.field.get.size.height() + 0.5
      top should be >= -0.5
      foot should be <= tall + 0.5
    }
  }

  private def forty(area: TextArea, page: ScrollContainer): Unit = {
    typed("line 1")
    for (i <- 2 to 40) {
      press("Enter")
      shows(area, s"after Enter $i")
      typed("line " + i)
      shows(area, s"after line $i")
    }
    // the box at its most, its words scrolled inside it, and the page moved on by the least: the caret's foot at the
    // window's foot, within a line
    area.size.height() shouldBe 700.0
    area.field.get.scrolled() should be > 0.0
    page.offset() should be > 0.0
    val (_, foot, _, _) = caret(area)
    foot should be >= tall - 2.0 * (foot - caret(area)._1) - 1.0
    // a key typed where the caret shows moves nothing
    val at = page.offset()
    typed("x")
    page.offset() shouldBe at
    shows(area, "after a key where it showed")
    // the page scrolled to its top, the caret out of view: an undo brings it back
    page.scrollTo(0.0)
    Abi.eui_test_pump(60.0)
    press("z", 1)
    shows(area, "after an undo")
  }

  "A growing box of lines in a page that scrolls" should {
    "keep its caret in the window through 40 lines, a TextArea" in {
      val area = new TextArea(width = 500.0, grow = true, minHeight = 72.0, maxHeight = 700.0)
      inPage(area, area)(page => forty(area, page))
    }
    "keep its caret in the window through 40 lines, a RichTextEditor's Markdown TextArea" in {
      val editor = new RichTextEditor(width = 500.0, minHeight = 72.0, maxHeight = 700.0)
      val area = editor.children().collectFirst { case a: TextArea => a }.get
      inPage(editor, area)(page => forty(area, page))
    }
  }
}

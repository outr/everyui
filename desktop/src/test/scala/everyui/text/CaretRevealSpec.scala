package everyui.text

import everyui.component.*
import everyui.focus.Focus
import everyui.{FxSpec, ui}
import javafx.scene.input.{KeyCode, KeyEvent}

/** A growing box of lines in a page that scrolls keeps its caret in the page's view as it is typed into: once the box is
  * at its most its words scroll inside it, and the page around it follows the caret too (Voidcraft's email reply grew to
  * 700 and then left the caret below the window, the page never moving: seen on Qt; JavaFX the same). After each edit
  * (typing, Enter, an undo) the caret's line shows in the field and in the page, which moved by the least that shows it
  * and not at all where it showed. Keys as JavaFX sends them to the focused field. */
class CaretRevealSpec extends FxSpec {
  private val tall = 400.0

  override def beforeAll(): Unit = {
    super.beforeAll()
    onStage()
  }

  override def afterAll(): Unit = {
    offStage()
    super.afterAll()
  }

  private def fxArea(area: TextArea): javafx.scene.control.TextArea =
    area.field.get.node.fx.asInstanceOf[javafx.scene.control.TextArea]

  private def onScreen(area: TextArea)(test: ScrollContainer => Unit): Unit = {
    val page = fx {
      val page = new ScrollContainer
      page.size.width @= 800.0
      page.size.height @= tall
      def gap(h: Double): Container = {
        val c = new Container
        c.size.width @= 100.0
        c.size.height @= h
        c
      }
      page.content.children += Column(0.0)(gap(150.0), area, gap(400.0))
      ui.children.clear()
      Focus.focused @= None
      ui.children += page
      page
    }
    try {
      eventually(area.size.height() > 0.0 && fxArea(area).getSkin != null) shouldBe true
      fx(area.focus())
      eventually(area.editing() && fxArea(area).isFocused) shouldBe true
      test(page)
    } finally {
      fx {
        ui.children.clear()
        Focus.focused @= None
      }
    }
  }

  // a key pressed and let go, or a letter typed, on the box's field, as JavaFX sends them to what has the focus
  private def key(area: TextArea, code: KeyCode, control: Boolean = false): Unit = fx {
    for (kind <- List(KeyEvent.KEY_PRESSED, KeyEvent.KEY_RELEASED))
      javafx.event.Event.fireEvent(fxArea(area), new KeyEvent(kind, "", "", code, false, control, false, false))
  }
  private def typed(area: TextArea, words: String): Unit = fx {
    words.foreach { c =>
      javafx.event.Event.fireEvent(fxArea(area),
        new KeyEvent(KeyEvent.KEY_TYPED, c.toString, "", KeyCode.UNDEFINED, false, false, false, false))
    }
  }

  // the caret's line, on the screen and in the field's box (on the FX thread)
  private def caret(area: TextArea): (Double, Double, Double, Double) = {
    val field = area.field.get
    val (top, h) = field.node.caretLine(false)
    (field.absoluteTop + top, field.absoluteTop + top + h, top, top + h)
  }

  // the caret's line within the field's box and the page's view, once the frames after the edit are done
  private def shows(area: TextArea, page: ScrollContainer, clue: String): Unit = {
    def now: Boolean = {
      val (top, foot, inTop, inFoot) = caret(area)
      // (JavaFX's caret reaches a few pixels past its line's height: within the field and the page to 4 px)
      foot > top && inTop >= -4.0 && inFoot <= area.field.get.size.height() + 4.0 &&
        top >= page.absoluteTop - 4.0 && foot <= page.absoluteTop + tall + 4.0
    }
    withClue(s"$clue: ${fx(caret(area))} in a field ${fx(area.field.get.size.height())} tall, the page at ${fx(page.offset())}: ") {
      eventually(now) shouldBe true
    }
  }

  "A growing box of lines in a page that scrolls" should {
    "keep its caret in the page's view through 40 lines" in {
      val area = fx(new TextArea(width = 500.0, grow = true, minHeight = 72.0, maxHeight = 700.0))
      onScreen(area) { page =>
        typed(area, "line 1")
        for (i <- 2 to 40) {
          key(area, KeyCode.ENTER)
          shows(area, page, s"after Enter $i")
          typed(area, "line " + i)
          shows(area, page, s"after line $i")
        }
        eventually(area.size.height() == 700.0 && fxArea(area).getScrollTop > 0.0 && page.offset() > 0.0) shouldBe true
        // moved by the least: the caret's foot at the page's foot, within a line
        fx {
          val (top, foot, _, _) = caret(area)
          foot should be >= page.absoluteTop + tall - 2.0 * (foot - top) - 1.0
        }
        // a key typed where the caret shows moves nothing
        Thread.sleep(300L)
        val at = fx(page.offset())
        typed(area, "x")
        shows(area, page, "after a key where it showed")
        Thread.sleep(300L)
        fx(page.offset()) shouldBe at
        // the page scrolled to its top, the caret out of view: an undo brings it back
        fx(page.scrollTo(0.0))
        key(area, KeyCode.Z, control = true)
        shows(area, page, "after an undo")
        fx(page.offset()) should be > 0.0
      }
    }
  }
}

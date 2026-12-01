package everyui.text

import everyui.component.*
import everyui.component.types.ScrollChain
import everyui.focus.Focus
import everyui.{FxSpec, ui}
import javafx.scene.input.{KeyCode, KeyEvent, ScrollEvent}

/** A box of lines in a page that scrolls: the wheel over it scrolls its own words first, and only once they are at
  * their end the page (`TextArea.scrollChain`, `ScrollChain.Chain`); one whose words all show passes the wheel straight
  * to the page; read-only and code alike, code's sideways too; a finger's drag on a touch screen the same; the page
  * keys while it is edited move its caret, and the page once they move nothing; `ScrollChain.Contain` keeps the wheel
  * in the box while its words overflow. */
class TextAreaScrollSpec extends FxSpec {
  private val long = (1 to 60).map(i => "line " + i).mkString("\n")

  // a page 300 high holding room above, the box, and more room below
  // the scene in a window, for the fields' skins and their layout, for every test of the spec
  override def beforeAll(): Unit = {
    super.beforeAll()
    onStage()
  }

  override def afterAll(): Unit = {
    offStage()
    super.afterAll()
  }

  private def onScreen[T](area: TextArea)(test: ScrollContainer => T): T = {
    val page = fx {
      val page = new ScrollContainer
      page.size.width @= 800.0
      page.size.height @= 300.0
      val above = new Container
      above.size.width @= 100.0
      above.size.height @= 60.0
      val below = new Container
      below.size.width @= 100.0
      below.size.height @= 900.0
      page.content.children += Column(0.0)(above, area, below)
      ui.children.clear()
      Focus.focused @= None
      ui.children += page
      page
    }
    try {
      eventually(area.size.height() > 0.0 && fxArea(area).lookup(".content") != null) shouldBe true
      // its words from their start, as a page shows them (JavaFX scrolls to the caret, at their end, as they are set)
      fx {
        fxArea(area).positionCaret(0)
        fxArea(area).setScrollTop(0.0)
        fxArea(area).setScrollLeft(0.0)
      }
      eventually(top(area) == 0.0 && left(area) == 0.0 && laidOut(area)) shouldBe true
      test(page)
    } finally {
      fx {
        ui.children.clear()
        Focus.focused @= None
      }
    }
  }

  private def fxArea(area: TextArea): javafx.scene.control.TextArea =
    area.field.get.node.fx.asInstanceOf[javafx.scene.control.TextArea]

  // the wheel over the box's words, as JavaFX sends it (down is a negative delta)
  // (`direct`: a finger's drag on a touch screen, as JavaFX gives it)
  private def wheel(area: TextArea, dx: Double, dy: Double, direct: Boolean = false): Unit = fx {
    val words = fxArea(area).lookup(".content")
    javafx.event.Event.fireEvent(words, new ScrollEvent(ScrollEvent.SCROLL, 0, 0, 0, 0, false, false, false, false,
      direct, false, dx, dy, dx, dy, ScrollEvent.HorizontalTextScrollUnits.NONE, 0,
      ScrollEvent.VerticalTextScrollUnits.NONE, 0, 0, null))
  }

  // how far its words have scrolled down and across (on the FX thread)
  private def top(area: TextArea): Double = fxArea(area).getScrollTop
  private def left(area: TextArea): Double = fxArea(area).getScrollLeft

  // whether the field is at its size and its words laid out in their scroll (every line at least 10 px high), nothing in
  // it waiting for a layout: JavaFX's skin scrolls its caret into view again at a layout that moves the caret, so a turn
  // before the field's own first one is undone
  private def laidOut(area: TextArea): Boolean = {
    val field = fxArea(area)
    val scroll = field.lookup(".scroll-pane").asInstanceOf[javafx.scene.control.ScrollPane]
    val content = field.lookup(".content").asInstanceOf[javafx.scene.Parent]
    field.getWidth == area.size.width() - 20.0 && field.getHeight == area.size.height() - 20.0 &&
      !field.isNeedsLayout && !content.isNeedsLayout && scroll.getViewportBounds.getHeight > 0.0 &&
      scroll.getContent.getLayoutBounds.getHeight >= (field.getText.count(_ == '\n') + 1) * 10.0
  }

  // whether its words are scrolled to their end (on the FX thread)
  private def atEnd(area: TextArea): Boolean = {
    val scroll = fxArea(area).lookup(".scroll-pane").asInstanceOf[javafx.scene.control.ScrollPane]
    scroll.getVvalue >= scroll.getVmax - 1e-9
  }

  // the wheel turned down over the box until its words are at their end: how many turns that took
  private def toEnd(area: TextArea): Int = {
    var turns = 0
    while (!fx(atEnd(area)) && turns < 200) {
      wheel(area, 0.0, -40.0)
      turns += 1
    }
    turns
  }

  // a key pressed and let go on the box's field, as JavaFX sends one to what has the focus
  private def key(area: TextArea, code: KeyCode): Unit = fx {
    for (kind <- List(KeyEvent.KEY_PRESSED, KeyEvent.KEY_RELEASED))
      javafx.event.Event.fireEvent(fxArea(area), new KeyEvent(kind, "", "", code, false, false, false, false))
  }

  private def area(): TextArea = fx {
    val a = new TextArea(width = 400.0, minHeight = 120.0)
    a.value @= long
    a
  }

  "A text area in a page that scrolls" should {
    "scroll its own words under the wheel until they end, then the page" in {
      val a = area()
      onScreen(a) { page =>
        wheel(a, 0.0, -40.0)
        eventually(top(a) > 0.0) shouldBe true
        fx(page.offset()) shouldBe 0.0
        toEnd(a) should be > 3
        fx(page.offset()) shouldBe 0.0
        val end = fx(top(a))
        wheel(a, 0.0, -40.0)
        eventually(page.offset() == 40.0) shouldBe true
        fx(top(a)) shouldBe end
        // and back up: its words first, the page only once they are at their start
        wheel(a, 0.0, 40.0)
        eventually(top(a) < end) shouldBe true
        fx(page.offset()) shouldBe 40.0
      }
    }
    "do the same under a finger's drag on a touch screen" in {
      val a = area()
      onScreen(a) { page =>
        wheel(a, 0.0, -40.0, direct = true)
        eventually(top(a) > 0.0) shouldBe true
        fx(page.offset()) shouldBe 0.0
        while (!fx(atEnd(a))) wheel(a, 0.0, -40.0, direct = true)
        fx(page.offset()) shouldBe 0.0
        wheel(a, 0.0, -40.0, direct = true)
        eventually(page.offset() == 40.0) shouldBe true
      }
    }
    "pass the wheel straight to the page where its words all show" in {
      val a = fx {
        val a = new TextArea(width = 400.0, minHeight = 120.0)
        a.value @= "two\nlines"
        a
      }
      onScreen(a) { page =>
        wheel(a, 0.0, -40.0)
        eventually(page.offset() == 40.0) shouldBe true
        fx(top(a)) shouldBe 0.0
      }
    }
    "do the same read-only" in {
      val a = area()
      fx(a.readOnly @= true)
      onScreen(a) { page =>
        wheel(a, 0.0, -40.0)
        eventually(top(a) > 0.0) shouldBe true
        toEnd(a)
        fx(page.offset()) shouldBe 0.0
        wheel(a, 0.0, -40.0)
        eventually(page.offset() == 40.0) shouldBe true
      }
    }
    "scroll code's long lines sideways, and down as words do" in {
      val a = fx {
        val a = new TextArea(width = 300.0, minHeight = 120.0)
        a.code @= true
        a.value @= (1 to 60).map(i => "val line" + i + " = \"" + ("x" * 120) + "\"").mkString("\n")
        a
      }
      onScreen(a) { page =>
        wheel(a, -40.0, 0.0)
        eventually(left(a) > 0.0) shouldBe true
        fx(page.offset()) shouldBe 0.0
        wheel(a, 0.0, -40.0)
        eventually(top(a) > 0.0) shouldBe true
        toEnd(a)
        fx(page.offset()) shouldBe 0.0
        wheel(a, 0.0, -40.0)
        eventually(page.offset() == 40.0) shouldBe true
      }
    }
    "move its caret with the page keys while it is edited, and the page once they move nothing" in {
      val a = area()
      onScreen(a) { page =>
        fx(a.focus())
        fx(a.editing()) shouldBe true
        key(a, KeyCode.PAGE_DOWN)
        eventually(fxArea(a).getCaretPosition > 0) shouldBe true
        fx(page.offset()) shouldBe 0.0
        // at the end of its words, the next goes on to the page
        fx(fxArea(a).positionCaret(fxArea(a).getLength))
        eventually(atEnd(a)) shouldBe true
        key(a, KeyCode.PAGE_DOWN)
        eventually(page.offset() == 270.0) shouldBe true
        fx(fxArea(a).getCaretPosition) shouldBe fx(fxArea(a).getLength)
        // and back: its caret up a page first, the page only from their start
        key(a, KeyCode.PAGE_UP)
        eventually(fxArea(a).getCaretPosition < fxArea(a).getLength) shouldBe true
        fx(page.offset()) shouldBe 270.0
        fx(fxArea(a).positionCaret(0))
        eventually(top(a) == 0.0) shouldBe true
        key(a, KeyCode.PAGE_UP)
        eventually(page.offset() == 0.0) shouldBe true
        // kept, the keys never move the page: only the one pressed once it follows the app's again does
        fx(a.scrollChain @= ScrollChain.Contain)
        fx(fxArea(a).positionCaret(fxArea(a).getLength))
        eventually(atEnd(a)) shouldBe true
        key(a, KeyCode.PAGE_DOWN)
        fx(a.scrollChain.reset())
        key(a, KeyCode.PAGE_DOWN)
        eventually(page.offset() == 270.0) shouldBe true
        Thread.sleep(200)
        fx(page.offset()) shouldBe 270.0
      }
    }
    "keep the wheel while its words overflow, with ScrollChain.Contain" in {
      val a = area()
      fx(a.scrollChain @= ScrollChain.Contain)
      onScreen(a) { page =>
        toEnd(a)
        (1 to 3).foreach(_ => wheel(a, 0.0, -40.0))
        fx(page.offset()) shouldBe 0.0
        // and every box at once, by the app's value
        fx(a.scrollChain.reset())
        fx(TextArea.defaults.scrollChain @= ScrollChain.Contain)
        try {
          wheel(a, 0.0, -40.0)
          fx(page.offset()) shouldBe 0.0
        } finally fx(TextArea.defaults.scrollChain @= ScrollChain.Chain)
        wheel(a, 0.0, -40.0)
        eventually(page.offset() == 40.0) shouldBe true
      }
    }
  }
}

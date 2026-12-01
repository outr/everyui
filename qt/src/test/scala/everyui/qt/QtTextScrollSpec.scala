package everyui.qt

import everyui.component.types.ScrollChain
import everyui.component.{Column, Container, ScrollContainer}
import everyui.text.TextArea
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** A box of lines in a page that scrolls, on Qt (Matt's ruling of 2026-11-30): each turn of the wheel over it scrolls
  * its words while they can go its way, and only then the page, never both (`ScrollChain.Chain`); a box whose words all
  * show passes every turn to the page; read-only and code alike, code's lines sideways too; `ScrollChain.Contain` keeps
  * every turn while its words overflow; and the page keys while it is edited move its caret, and the page once they
  * move nothing. Driven through the layer's own input (`eui_test_wheel`, `eui_test_press`), on both editions. */
class QtTextScrollSpec extends AnyWordSpec with Matchers with OnQtThread {
  QtLayerSpec.started

  private val long = (1 to 60).map(i => "line " + i).mkString("\n")

  // a page 300 high at the window's top left: room above, the box (400 by 120, from 60 down), and more room below
  private def onScreen(words: String)(made: TextArea => Unit)(test: (ScrollContainer, TextArea) => Unit): Unit = {
    Abi.eui_window(0L, 800, 600, 1)
    val area = new TextArea(width = 400.0, minHeight = 120.0)
    area.value @= words
    made(area)
    val above = new Container
    above.size.width @= 100.0
    above.size.height @= 60.0
    val below = new Container
    below.size.width @= 100.0
    below.size.height @= 900.0
    val page = new ScrollContainer
    page.size.width @= 800.0
    page.size.height @= 300.0
    page.content.children += Column(0.0)(above, area, below)
    everyui.ui.children += page
    Abi.eui_test_pump(100.0)
    try test(page, area)
    finally {
      everyui.ui.children -= page
      page.dispose()
    }
  }

  private def scrolled(area: TextArea, across: Boolean = false): Double = area.field.get.scrolled(across)

  // a turn over the box's words (down a positive `dy`, as the layer's own test hook takes it)
  private def wheel(dx: Double, dy: Double): Unit = {
    Abi.eui_test_wheel(200.0, 120.0, dx, dy)
    Abi.eui_test_pump(30.0)
  }

  // turns down over the box until the page moves, each as what it moved: "words", "page", "both" or "none"
  private def turns(page: ScrollContainer, area: TextArea, most: Int = 100): List[String] = {
    var moved = List.empty[String]
    while (!moved.lastOption.contains("page") && moved.size < most) {
      val (words, at) = (scrolled(area), page.offset())
      wheel(0.0, 40.0)
      val (w, p) = (scrolled(area) != words, page.offset() != at)
      moved :+= (if (w && p) "both" else if (w) "words" else if (p) "page" else "none")
    }
    moved
  }

  private val finger = 16

  // a drag up over the box's words, from 40 under its middle to 40 over it, by a finger (`finger`) or the mouse
  private def drag(held: Int): Unit = {
    Abi.eui_test_mouse(1, 200.0, 160.0, held)
    (1 to 8).foreach { i =>
      Abi.eui_test_mouse(2, 200.0, 160.0 - i * 10.0, held)
      Abi.eui_test_pump(10.0)
    }
    Abi.eui_test_mouse(3, 200.0, 80.0, held)
    // (past a page's glide on from a finger's lift)
    Abi.eui_test_pump(700.0)
  }

  // finger drags up over the box until the page moves, each as what it moved (as `turns`)
  private def drags(page: ScrollContainer, area: TextArea, most: Int = 60): List[String] = {
    var moved = List.empty[String]
    while (!moved.lastOption.contains("page") && moved.size < most) {
      val (words, at) = (scrolled(area), page.offset())
      drag(finger)
      val (w, p) = (scrolled(area) != words, page.offset() != at)
      moved :+= (if (w && p) "both" else if (w) "words" else if (p) "page" else "none")
    }
    moved
  }

  "A box of lines in a page that scrolls" should {
    "scroll its words under the wheel until they end, and only then the page" in onScreen(long)(_ => ()) { (page, area) =>
      scrolled(area) shouldBe 0.0
      val moved = turns(page, area)
      moved.last shouldBe "page"
      moved.init.size should be > 3
      moved.init.forall(_ == "words") shouldBe true
      // and back up: its words first
      val (end, at) = (scrolled(area), page.offset())
      wheel(0.0, -40.0)
      scrolled(area) should be < end
      page.offset() shouldBe at
    }
    "pass the wheel straight to the page where its words all show" in onScreen("two\nlines")(_ => ()) { (page, area) =>
      wheel(0.0, 40.0)
      page.offset() shouldBe 40.0
      scrolled(area) shouldBe 0.0
    }
    "do the same read-only" in onScreen(long)(_.readOnly @= true) { (page, area) =>
      val moved = turns(page, area)
      moved.init.size should be > 3
      moved.init.forall(_ == "words") shouldBe true
      moved.last shouldBe "page"
    }
    "scroll code's long lines sideways, and down as words do" in onScreen(
      (1 to 60).map(i => "val line" + i + " = \"" + ("x" * 120) + "\"").mkString("\n"))(_.code @= true) { (page, area) =>
      wheel(40.0, 0.0)
      scrolled(area, across = true) should be > 0.0
      page.offset() shouldBe 0.0
      val moved = turns(page, area)
      moved.init.size should be > 3
      moved.init.forall(_ == "words") shouldBe true
      moved.last shouldBe "page"
    }
    "keep the wheel while its words overflow, with ScrollChain.Contain" in onScreen(long)(
      _.scrollChain @= ScrollChain.Contain) { (page, area) =>
      val moved = turns(page, area, most = 40)
      moved.contains("page") shouldBe false
      moved.last shouldBe "none"
      area.scrollChain.reset()
      wheel(0.0, 40.0)
      page.offset() shouldBe 40.0
    }
    "scroll its words under a finger's drag until they end, and only the next drag the page" in onScreen(long)(_ => ()) {
      (page, area) =>
        val moved = drags(page, area)
        moved.last shouldBe "page"
        moved.init.size should be > 3
        moved.init.forall(_ == "words") shouldBe true
        // a drag that scrolled is no tap: nothing started editing it
        area.editing() shouldBe false
    }
    "keep a finger's drags while its words overflow, with ScrollChain.Contain" in onScreen(long)(
      _.scrollChain @= ScrollChain.Contain) { (page, area) =>
      val moved = drags(page, area, most = 24)
      moved.contains("page") shouldBe false
      moved.contains("words") shouldBe true
      moved.last shouldBe "none"
    }
    "start editing at a finger's tap, and leave a mouse's drag over its words to them, never the page" in onScreen(long)(
      _ => ()) { (page, area) =>
      Abi.eui_test_mouse(1, 200.0, 120.0, finger)
      Abi.eui_test_mouse(3, 200.0, 120.0, finger)
      Abi.eui_test_pump(60.0)
      area.editing() shouldBe true
      drag(0)
      page.offset() shouldBe 0.0
    }
    "move its caret with the page keys while it is edited, and the page once they move nothing" in onScreen(long)(_ => ()) {
      (page, area) =>
        val field = area.field.get
        area.focus()
        Abi.eui_test_pump(30.0)
        area.editing() shouldBe true
        field.moveCaret(0)
        Abi.eui_test_press(field.node.sg, "PageDown")
        Abi.eui_test_pump(60.0)
        field.caret should be > 0
        page.offset() shouldBe 0.0
        // at the end of its words (Qt's page key scrolls them to their end first, the caret already there), the next goes on
        // to the page, and moves nothing of theirs
        field.moveCaret(area.value().length)
        Abi.eui_test_pump(30.0)
        var presses = 0
        var words = scrolled(area)
        while (page.offset() == 0.0 && presses < 5) {
          words = scrolled(area)
          Abi.eui_test_press(field.node.sg, "PageDown")
          Abi.eui_test_pump(60.0)
          presses += 1
        }
        page.offset() shouldBe 270.0
        scrolled(area) shouldBe words
        field.caret shouldBe area.value().length
    }
  }
}

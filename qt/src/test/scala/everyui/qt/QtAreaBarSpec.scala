package everyui.qt

import everyui.component.{Column, Container, ScrollContainer}
import everyui.text.TextArea
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** A box of lines shows no scrollbar where its words fit (Voidcraft's composer, an empty line of it, showed a small
  * grey bar at 1.75), and where they overflow shows a thin one over them, as the web's, only while they scroll or the
  * pointer is over it: never Qt's own beside them. Whether its words fit is theirs to say by their height, not Qt's
  * count of whole lines, which counts a last line a pixel short of the box as one that does not show. Both editions,
  * and at 1, 1.25, 1.75 and 2 in qt/scaledTest; read through the layer (`eui_test_area_bar`). */
class QtAreaBarSpec extends AnyWordSpec with Matchers with OnQtThread {
  QtLayerSpec.started

  private val long = (1 to 40).map(i => "line " + i).mkString("\n")

  private case class Bar(qts: Boolean, range: Double, thin: Boolean, shows: Double, words: Double)

  // what the box shows of its scroll, after the pointer comes over it (1), leaves it (2), or neither (0)
  private def bar(area: TextArea, pointer: Int = 0): Bar = {
    val out = new Array[Double](5)
    Abi.eui_test_area_bar(area.field.get.node.sg, pointer, out) shouldBe 1
    Abi.eui_test_pump(30.0)
    val after = new Array[Double](5)
    Abi.eui_test_area_bar(area.field.get.node.sg, 0, after)
    Bar(after(0) == 1.0, after(1), after(2) == 1.0, after(3), after(4))
  }

  // `area` at the top of a page that scrolls, at the window's top left, with room under it
  private def inPage(area: TextArea)(test: ScrollContainer => Unit): Unit = {
    Abi.eui_window(0L, 800, 600, 1)
    val below = new Container
    below.size.width @= 800.0
    below.size.height @= 900.0
    val page = new ScrollContainer
    page.size.width @= 800.0
    page.size.height @= 300.0
    page.content.children += Column(0.0)(area, below)
    everyui.ui.children += page
    Abi.eui_test_pump(150.0)
    try test(page)
    finally {
      everyui.ui.children -= page
      page.dispose()
    }
  }

  // a composer's box: one line tall, growing with its lines up to 200 (everyui.chat.ComposerField's)
  private def composer(words: String): TextArea = {
    val a = new TextArea("", 300.0, grow = true, minHeight = 40.0, maxHeight = 200.0, points = 15.0)
    a.value @= words
    a
  }

  private def fixed(words: String, height: Double = 120.0): TextArea = {
    val a = new TextArea("", 400.0, minHeight = height)
    a.value @= words
    a
  }

  // no bar of any kind, at rest or under the pointer, and nothing to scroll
  private def none(area: TextArea): Unit = {
    val rest = bar(area)
    withClue(rest.toString) {
      rest.qts shouldBe false
      rest.thin shouldBe false
      rest.range shouldBe 0.0
    }
    val over = bar(area, 1)
    withClue(over.toString) {
      over.qts shouldBe false
      over.thin shouldBe false
    }
    bar(area, 2)
  }

  "A box of lines whose words fit" should {
    "show no bar, an empty composer's one line" in {
      val area = composer("")
      inPage(area)(_ => none(area))
    }
    "show no bar, a composer grown to its lines" in {
      val area = composer("one\ntwo\nthree\nfour")
      inPage(area)(_ => none(area))
    }
    "show no bar, a box taller than its few lines" in {
      val area = fixed("one\ntwo")
      inPage(area)(_ => none(area))
    }
    "leave a wheel's notch over it to the page" in {
      val area = composer("")
      inPage(area) { page =>
        Abi.eui_test_notch(150.0, 20.0, 1.0, 0.0)
        Abi.eui_test_pump(400.0)
        page.offset() should be > 0.0
        area.field.get.scrolled(false) shouldBe 0.0
      }
    }
  }

  "A box of lines whose words overflow" should {
    "show a thin bar over its words only while the pointer is over it, never Qt's beside them" in {
      val area = fixed(long)
      inPage(area) { _ =>
        val rest = bar(area)
        withClue(rest.toString) {
          rest.range should be > 0.0
          rest.qts shouldBe false
          rest.thin shouldBe false
        }
        val over = bar(area, 1)
        withClue(over.toString) {
          over.thin shouldBe true
          over.qts shouldBe false
        }
        bar(area, 2)
        Abi.eui_test_pump(1500.0)
        bar(area).thin shouldBe false
      }
    }
    "show the thin bar while its words scroll by the wheel, before the page, and hide it after" in {
      val area = fixed(long)
      inPage(area) { page =>
        Abi.eui_test_notch(200.0, 60.0, 1.0, 0.0)
        Abi.eui_test_pump(60.0)
        val scrolling = bar(area)
        area.field.get.scrolled(false) should be > 0.0
        page.offset() shouldBe 0.0
        withClue(scrolling.toString) {
          scrolling.thin shouldBe true
          scrolling.qts shouldBe false
        }
        Abi.eui_test_pump(1500.0)
        bar(area).thin shouldBe false
        // its words to their end, and then the page
        var turns = 0
        while (page.offset() == 0.0 && turns < 40) {
          Abi.eui_test_notch(200.0, 60.0, 1.0, 0.0)
          Abi.eui_test_pump(60.0)
          turns += 1
        }
        turns should be > 3
        page.offset() should be > 0.0
      }
    }
    "show only the thin bar, under the pointer, where a composer has grown to its most and scrolls" in {
      val area = composer(long)
      inPage(area) { _ =>
        val rest = bar(area)
        withClue(rest.toString) {
          rest.range should be > 0.0
          rest.qts shouldBe false
          rest.thin shouldBe false
        }
        bar(area, 1).thin shouldBe true
        bar(area, 2)
      }
    }
  }
}

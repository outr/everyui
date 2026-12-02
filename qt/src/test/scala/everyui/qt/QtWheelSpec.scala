package everyui.qt

import everyui.component.{Column, Container, ScrollContainer}
import everyui.render.Platform
import everyui.text.TextArea
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** A mouse wheel's notch scrolls as far on Qt as in Chrome on the same platform: on Linux 120 of the window's pixels
  * (Chrome's three lines of 40, measured in Chromium 156), times
  * the system's lines a notch over three (`QApplication::wheelScrollLines`, three here), whether the platform gives the
  * notch as its angle alone (X11) or with a distance of the compositor's beside it (Wayland, 15 pixels a notch on KDE),
  * at any scale of the screen (qt/scaledTest runs it at 1, 1.25, 1.75 and 2) and of the app (`Platform.setUiScale`). A
  * touchpad's pixels still go as they come, and a box of lines still scrolls its own words first. Given to the layer
  * as Qt hands it a turn (`eui_test_notch`, `eui_test_wheel`), on both editions. */
class QtWheelSpec extends AnyWordSpec with Matchers with OnQtThread {
  QtLayerSpec.started

  private val notch = 120.0

  // a page 300 high at the window's top left, 3,000 long
  private def onPage(test: ScrollContainer => Unit): Unit = {
    Abi.eui_window(0L, 800, 600, 1)
    val long = new Container
    long.size.width @= 800.0
    long.size.height @= 3000.0
    val page = new ScrollContainer
    page.size.width @= 800.0
    page.size.height @= 300.0
    page.content.children += long
    everyui.ui.children += page
    Abi.eui_test_pump(100.0)
    try test(page)
    finally {
      everyui.ui.children -= page
      page.dispose()
    }
  }

  // past a notch's glide (a few frames)
  private def settle(): Unit = Abi.eui_test_pump(400.0)

  "A mouse wheel's notch" should {
    "scroll a page 120 pixels as X11 gives it, its angle alone" in onPage { page =>
      Abi.eui_test_notch(200.0, 150.0, 1.0, 0.0)
      settle()
      page.offset() shouldBe notch +- 0.5
    }
    "scroll a page as far as Wayland gives it, the compositor's small distance beside its angle" in onPage { page =>
      Abi.eui_test_notch(200.0, 150.0, 1.0, 15.0)
      settle()
      page.offset() shouldBe notch +- 0.5
      Abi.eui_test_notch(200.0, 150.0, 2.0, 30.0)
      settle()
      page.offset() shouldBe 3 * notch +- 0.5
      Abi.eui_test_notch(200.0, 150.0, -1.0, -15.0)
      settle()
      page.offset() shouldBe 2 * notch +- 0.5
    }
    "scroll the system's lines a notch over three times as far, as the desktop sets them" in onPage { page =>
      try {
        Abi.eui_test_wheel_lines(5) shouldBe 5
        Abi.eui_test_notch(200.0, 150.0, 1.0, 0.0)
        settle()
        page.offset() shouldBe notch * 5 / 3 +- 0.5
        Abi.eui_test_wheel_lines(1) shouldBe 1
        Abi.eui_test_notch(200.0, 150.0, 1.0, 15.0)
        settle()
        page.offset() shouldBe notch * 5 / 3 + notch / 3 +- 0.5
      } finally Abi.eui_test_wheel_lines(0)
    }
    "scroll the same distance on the screen with the app drawn larger" in onPage { page =>
      try {
        Platform.setUiScale(1.75)
        Abi.eui_test_pump(60.0)
        Abi.eui_test_notch(200.0, 150.0, 1.0, 15.0)
        settle()
        page.offset() shouldBe notch / 1.75 +- 0.5
      } finally {
        Platform.setUiScale(1.0)
        Abi.eui_test_pump(60.0)
      }
    }
  }

  "A touchpad's scroll" should {
    "move a page by its own pixels, as they come" in onPage { page =>
      Abi.eui_test_wheel(200.0, 150.0, 0.0, 37.0)
      Abi.eui_test_pump(60.0)
      page.offset() shouldBe 37.0
      Abi.eui_test_wheel(200.0, 150.0, 0.0, 5.0)
      Abi.eui_test_pump(60.0)
      page.offset() shouldBe 42.0
    }
  }

  "A notch over a box of lines whose words overflow" should {
    "scroll its words first and leave the page, however the platform gives it" in {
      Abi.eui_window(0L, 800, 600, 1)
      val area = new TextArea(width = 400.0, minHeight = 120.0)
      area.value @= (1 to 60).map(i => "line " + i).mkString("\n")
      val below = new Container
      below.size.width @= 100.0
      below.size.height @= 900.0
      val page = new ScrollContainer
      page.size.width @= 800.0
      page.size.height @= 300.0
      page.content.children += Column(0.0)(area, below)
      everyui.ui.children += page
      Abi.eui_test_pump(100.0)
      try {
        val field = area.field.get
        Abi.eui_test_notch(200.0, 60.0, 1.0, 0.0)
        settle()
        val first = field.scrolled(false)
        first should be > 0.0
        page.offset() shouldBe 0.0
        Abi.eui_test_notch(200.0, 60.0, 1.0, 15.0)
        settle()
        field.scrolled(false) should be > first
        page.offset() shouldBe 0.0
      } finally {
        everyui.ui.children -= page
        page.dispose()
      }
    }
  }
}

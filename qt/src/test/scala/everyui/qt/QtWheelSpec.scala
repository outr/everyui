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
  * touchpad's pixels still go as they come, and a box of lines still scrolls its own words first. A high-resolution
  * wheel's eighths of a notch go a notch for eight, whatever pixels Qt gives beside them, and from whatever device Wayland
  * names (the seat's one, a touchpad wherever the compositor offers gestures); a touchpad is told by its phase, the
  * system's source, pixels with no angle, or a device X11 names a touchpad. The app's and a scroll's own `wheelSpeed` and `touchpadSpeed` multiply those distances, a scroll's own in
  * place of the app's. Given to the layer as Qt hands it a turn (`eui_test_notch`, `eui_test_wheel`, `eui_test_turn`), on both editions. */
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

  // `eui_test_turn`'s bits: in a phase, from the system (Wayland's finger or continuous source), from a touchpad device
  // (as X11 names one), as Wayland hands every turn (the seat's one device, named a touchpad)
  private val phase = 1
  private val system = 2
  private val touchpadDevice = 4
  private val seat = 8

  "A high-resolution wheel's eighths of a notch (Logitech's, 15 of Qt's 120 each)" should {
    "scroll a whole notch for eight, with the compositor's few pixels beside each, from the seat's touchpad (Wayland)" in
      onPage { page =>
        (1 to 8).foreach(_ => Abi.eui_test_turn(200.0, 150.0, 15.0, 2.0, seat))
        settle()
        page.offset() shouldBe notch +- 0.5
      }
    "scroll a whole notch for eight by their angle alone" in onPage { page =>
      (1 to 8).foreach(_ => Abi.eui_test_turn(200.0, 150.0, 15.0, 0.0, 0))
      settle()
      page.offset() shouldBe notch +- 0.5
      (1 to 8).foreach(_ => Abi.eui_test_turn(200.0, 150.0, -15.0, -2.0, seat))
      settle()
      page.offset() shouldBe 0.0 +- 0.5
    }
  }

  "A touchpad's turn, an angle beside its pixels" should {
    "go its pixels where the system gave it (Wayland's finger source)" in onPage { page =>
      Abi.eui_test_turn(200.0, 150.0, 120.0, 12.0, phase | system)
      Abi.eui_test_pump(60.0)
      page.offset() shouldBe 12.0
    }
    "go its pixels where the device is a touchpad (X11)" in onPage { page =>
      Abi.eui_test_turn(200.0, 150.0, 72.0, 9.0, touchpadDevice)| touchpadDevice)
      Abi.eui_test_pump(60.0)
      page.offset() shouldBe 9.0
    }
    "go its pixels with no angle beside them, whatever the device" in onPage { page =>
      Abi.eui_test_turn(200.0, 150.0, 0.0, 7.0, 0)
      Abi.eui_test_pump(60.0)
      page.offset() shouldBe 7.0
    }
  }

  // the app's speeds as they were after
  private def speeds(test: => Unit): Unit =
    try test
    finally {
      ScrollContainer.defaults.wheelSpeed.reset()
      ScrollContainer.defaults.touchpadSpeed.reset()
    }

  "The wheel's speed" should {
    "double a notch at the app's wheelSpeed of 2, and leave a touchpad's pixels until touchpadSpeed is set" in
      onPage { page =>
        speeds {
          ScrollContainer.defaults.wheelSpeed @= 2.0
          Abi.eui_test_notch(200.0, 150.0, 1.0, 15.0)
          settle()
          page.offset() shouldBe 2 * notch +- 0.5
          Abi.eui_test_turn(200.0, 150.0, 120.0, 12.0, phase | system)
          Abi.eui_test_pump(60.0)
          page.offset() shouldBe 2 * notch + 12.0 +- 0.5
          ScrollContainer.defaults.touchpadSpeed @= 0.5
          Abi.eui_test_turn(200.0, 150.0, 120.0, 12.0, phase | system)
          Abi.eui_test_pump(60.0)
          page.offset() shouldBe 2 * notch + 18.0 +- 0.5
        }
      }
    "take a scroll's own wheelSpeed in place of the app's" in onPage { page =>
      speeds {
        ScrollContainer.defaults.wheelSpeed @= 2.0
        page.wheelSpeed @= 0.5
        (1 to 8).foreach(_ => Abi.eui_test_turn(200.0, 150.0, 15.0, 2.0, seat))
        settle()
        page.offset() shouldBe notch / 2 +- 0.5
      }
    }
    "go by a changed wheelSpeed from the next notch" in onPage { page =>
      speeds {
        Abi.eui_test_notch(200.0, 150.0, 1.0, 0.0)
        settle()
        page.offset() shouldBe notch +- 0.5
        ScrollContainer.defaults.wheelSpeed @= 1.5
        Abi.eui_test_notch(200.0, 150.0, 1.0, 0.0)
        settle()
        page.offset() shouldBe notch * 2.5 +- 0.5
      }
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

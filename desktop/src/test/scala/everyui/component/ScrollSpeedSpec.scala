package everyui.component

import everyui.event.{PointerEvent, PointerKind}
import everyui.focus.Focus
import everyui.list.VirtualList
import everyui.{FxSpec, ui}
import reactify.*

/** How fast a scroll goes for the wheel, whatever the platform: a mouse wheel's notch by `wheelSpeed`, a touchpad's
  * pixels (`PointerEvent.fine`) by `touchpadSpeed`, each a scroll's own where it is set and the app's
  * (`ScrollContainer.defaults`) where it is not, never the two multiplied; read as each turn comes. A ScrollContainer
  * and a VirtualList both. The turns are handed to the scroll as the platform hands them on, in its pixels. */
class ScrollSpeedSpec extends FxSpec {
  private def notch(y: Double): PointerEvent = PointerEvent(PointerKind.Wheel, 0.0, y)
  private def pad(y: Double): PointerEvent = PointerEvent(PointerKind.Wheel, 0.0, y, fine = true)

  // a page 300 high over 3,000, under `ui` for the test, the app's speeds as they were after
  private def onPage[T](test: ScrollContainer => T): T = {
    val page = fx {
      val long = new Container
      long.size.width @= 400.0
      long.size.height @= 3000.0
      val page = new ScrollContainer
      page.size.width @= 400.0
      page.size.height @= 300.0
      page.content.children += long
      ui.children.clear()
      Focus.focused @= None
      ui.children += page
      page
    }
    try test(page) finally fx {
      ui.children.clear()
      ScrollContainer.defaults.wheelSpeed.reset()
      ScrollContainer.defaults.touchpadSpeed.reset()
    }
  }

  private def turn(page: ScrollContainer, e: PointerEvent): Unit = fx(page.event.pointer.wheel @= e)

  "A ScrollContainer" should {
    "go a notch and a touchpad's pixels as they come, at the speeds of 1 by default" in onPage { page =>
      fx(page.wheelSpeed()) shouldBe 1.0
      fx(page.touchpadSpeed()) shouldBe 1.0
      turn(page, notch(40.0))
      fx(page.offset()) shouldBe 40.0
      turn(page, pad(7.5))
      fx(page.offset()) shouldBe 47.5
    }
    "go twice as far a notch at the app's wheelSpeed of 2, and a touchpad's pixels as they come" in onPage { page =>
      fx(ScrollContainer.defaults.wheelSpeed @= 2.0)
      fx(page.wheelSpeed()) shouldBe 2.0
      turn(page, notch(40.0))
      fx(page.offset()) shouldBe 80.0
      turn(page, pad(10.0))
      fx(page.offset()) shouldBe 90.0
      fx(ScrollContainer.defaults.touchpadSpeed @= 0.5)
      turn(page, pad(10.0))
      fx(page.offset()) shouldBe 95.0
    }
    "take its own wheelSpeed in place of the app's, never the two multiplied, and the app's again once reset" in
      onPage { page =>
        fx(ScrollContainer.defaults.wheelSpeed @= 2.0)
        fx(page.wheelSpeed @= 0.5)
        turn(page, notch(40.0))
        fx(page.offset()) shouldBe 20.0
        fx(ScrollContainer.defaults.wheelSpeed @= 3.0)
        turn(page, notch(40.0))
        fx(page.offset()) shouldBe 40.0
        fx(page.wheelSpeed.reset())
        fx(page.wheelSpeed()) shouldBe 3.0
        turn(page, notch(40.0))
        fx(page.offset()) shouldBe 160.0
      }
    "go by a changed speed from the next notch" in onPage { page =>
      turn(page, notch(40.0))
      fx(page.offset()) shouldBe 40.0
      fx(page.wheelSpeed @= 1.5)
      turn(page, notch(40.0))
      fx(page.offset()) shouldBe 100.0
      fx(page.touchpadSpeed @= 2.0)
      turn(page, pad(0.25))
      fx(page.offset()) shouldBe 100.5
    }
    "keep a fraction of a pixel, turn after turn" in onPage { page =>
      fx(page.wheelSpeed @= 0.1)
      (1 to 8).foreach(_ => turn(page, notch(15.0)))
      fx(page.offset()) shouldBe (12.0 +- 1e-9)
    }
  }

  "A VirtualList" should {
    "follow the app's speeds until given its own" in {
      val list = fx {
        val list = VirtualList.text[String](Var((0 until 200).map(i => "item " + i).toVector), s => s, s => s)
        list.size.width @= 300.0
        list.size.height @= 300.0
        ui.children.clear()
        Focus.focused @= None
        ui.children += list
        list
      }
      try {
        eventually(list.total > 1000.0) shouldBe true
        fx(ScrollContainer.defaults.wheelSpeed @= 2.0)
        fx(list.event.pointer.wheel @= notch(40.0))
        fx(list.offset()) shouldBe 80.0
        fx(list.event.pointer.wheel @= pad(10.0))
        fx(list.offset()) shouldBe 90.0
        fx(list.wheelSpeed @= 0.5)
        fx(list.event.pointer.wheel @= notch(40.0))
        fx(list.offset()) shouldBe 110.0
      } finally fx {
        ui.children.clear()
        ScrollContainer.defaults.wheelSpeed.reset()
        ScrollContainer.defaults.touchpadSpeed.reset()
      }
    }
  }
}

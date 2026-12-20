package everyui.kit

import everyui.component.{Container, Modal, ScrollContainer}
import everyui.event.{Pointer, PointerEvent, PointerKind}
import everyui.focus.Focus
import everyui.i18n.Direction
import everyui.layout.HorizontalLayout
import everyui.theme.Theme
import everyui.{FxSpec, ui}
import reactify.*

/** A tab bar whose tabs are wider than it, at a phone's width (0.1.100, Voidcraft's ask: the page's scrollbar lay over
  * the tabs' foot, its thumb hiding the shown tab's underline): its strip draws no scrollbar and keeps no room for one,
  * on any platform, and still scrolls by the wheel, turned down as well as sideways, and by the keys; the tab shown is
  * kept in view as it changes; and each end with more beyond it fades, above the tabs' foot, never over an underline,
  * the side as seen following the language. */
class TabStripSpec extends FxSpec {
  // a key press, with no pointer used just now
  private def press(key: String): Unit = fx {
    Pointer.usedAt = -1.0e9
    Focus.key(key, true)
    Focus.key(key, false)
  }

  private def clean(): Unit = fx {
    while (Modal.showing) Modal.close()
    ui.children.clear()
    Focus.focused @= None
  }

  /** A bar `width` wide (a phone's 390 by default) of `n` closable tabs, the first shown, on the screen. */
  private def barOf(n: Int, width: Double = 390.0, current: Var[String] = Var("t0")): TabBar = fx {
    ui.children.clear()
    Focus.focused @= None
    val bar = new TabBar(current, width, showOnFocus = false)
    (0 until n).foreach(i => bar.add("t" + i.toString, "Tab number " + i.toString, closable = true))
    bar.position.left @= 100.0
    bar.position.top @= 50.0
    ui.children += bar
    bar
  }

  private def scrollOf(bar: TabBar): ScrollContainer =
    bar.childComponents.collectFirst { case s: ScrollContainer => s }.get

  // whether `key`'s tab shows whole in the strip
  private def whole(bar: TabBar, key: String): Boolean = {
    val t = bar(key).get
    val s = scrollOf(bar)
    t.absoluteLeft >= s.absoluteLeft - 0.5 && t.absoluteLeft + t.size.width() <= s.absoluteLeft + s.size.width() + 0.5
  }

  private def turn(bar: TabBar, x: Double, y: Double): Unit = fx {
    Pointer.wheelTold()
    scrollOf(bar).event.pointer.wheel @= PointerEvent(PointerKind.Wheel, x, y)
  }

  private def fadeLength: Double = fx(Theme.density().of(TabBar.fade))

  "A tab bar that overflows at a phone's width" should {
    "draw no scrollbar over its tabs and keep no room for one, its tabs and their underlines the bar's whole height" in {
      val bar = barOf(12)
      try {
        val scroll = fx(scrollOf(bar))
        eventually(bar.overflowing()) shouldBe true
        fx(scroll.bar()) shouldBe false
        fx(scroll.scrollbarRoom()) shouldBe 0.0
        fx(scroll.content.size.height()) shouldBe TabBar.height
        fx(scroll.size.height()) shouldBe TabBar.height
        // the desktop's own thin bar along the strip's foot never shows, scrolled or not
        turn(bar, 0.0, 120.0)
        fx(scroll.offset()) should be > 0.0
        fx(scroll.thumbShown) shouldBe None
        // the shown tab's underline is its foot, wholly inside the strip
        val shown = fx(bar("t0").get)
        fx(shown.size.height()) shouldBe TabBar.height
        fx(shown.absoluteTop + shown.size.height()) shouldBe fx(scroll.absoluteTop + scroll.size.height())
      }
      finally clean()
    }

    "scroll along by the wheel turned down as well as sideways, and leave what it cannot take to what it is in" in {
      val bar = barOf(12)
      try {
        val scroll = fx(scrollOf(bar))
        eventually(bar.overflowing()) shouldBe true
        // turned down, as most mice can only turn: along it, and taken
        turn(bar, 0.0, 100.0)
        fx(scroll.offset()) shouldBe 100.0
        fx(Pointer.wheelLeft & Pointer.LeftDown) shouldBe 0
        // turned sideways, a touchpad's or a tilting wheel's
        turn(bar, -40.0, 0.0)
        fx(scroll.offset()) shouldBe 60.0
        // with Shift, the desktops' way to turn it sideways
        fx {
          Pointer.wheelTold()
          scroll.event.pointer.wheel @= PointerEvent(PointerKind.Wheel, 0.0, 30.0, shift = true)
        }
        fx(scroll.offset()) shouldBe 90.0
        // up at its start it cannot go: left to what it is in
        fx(scroll.scrollTo(0.0))
        turn(bar, 0.0, -100.0)
        fx(scroll.offset()) shouldBe 0.0
        fx(Pointer.wheelLeft & Pointer.LeftDown) should not be 0
        // and no further than its end
        turn(bar, 0.0, 100000.0)
        val most = fx(scroll.content.size.width() - scroll.size.width())
        fx(scroll.offset()) shouldBe most +- 0.5
      }
      finally clean()
    }

    "leave a turn down to what it is in where it is a plain rail, not a bar of tabs (wheelAlong off by default)" in {
      val rail = fx {
        ui.children.clear()
        val rail = new ScrollContainer(horizontal = true) {
          size.width @= 300.0
          size.height @= 40.0
          content.layout @= Some(HorizontalLayout(0.0))
        }
        rail.content.children := Vector.fill(10)(new Container {
          size.width @= 100.0
          size.height @= 40.0
        })
        ui.children += rail
        rail
      }
      try {
        fx(rail.wheelAlong()) shouldBe false
        fx {
          Pointer.wheelTold()
          rail.event.pointer.wheel @= PointerEvent(PointerKind.Wheel, 0.0, 100.0)
        }
        fx(rail.offset()) shouldBe 0.0
        fx(rail.wheelAlong @= true)
        fx(rail.event.pointer.wheel @= PointerEvent(PointerKind.Wheel, 0.0, 100.0))
        fx(rail.offset()) shouldBe 100.0
        // Ctrl with the wheel is a zoom's, never a scroll along
        fx(rail.event.pointer.wheel @= PointerEvent(PointerKind.Wheel, 0.0, 100.0, ctrl = true))
        fx(rail.offset()) shouldBe 100.0
      }
      finally clean()
    }

    "scroll by the keys, the tab the focus moves to brought into view: End, Home and the arrows" in {
      val bar = barOf(12)
      try {
        val scroll = fx(scrollOf(bar))
        eventually(bar.overflowing()) shouldBe true
        fx(bar.tabs().head.focus())
        press("End")
        fx(Focus.focused()) shouldBe Some(fx(bar.tabs().last))
        eventually(whole(bar, "t11")) shouldBe true
        fx(scroll.offset()) should be > 0.0
        press("Home")
        fx(Focus.focused()) shouldBe Some(fx(bar.tabs().head))
        eventually(whole(bar, "t0")) shouldBe true
        // along with the arrow, each tab in view as the focus reaches it
        (1 to 6).foreach { i =>
          press("ArrowRight")
          fx(Focus.focused()) shouldBe Some(fx(bar.tabs()(i)))
          eventually(whole(bar, "t" + i.toString)) shouldBe true
        }
      }
      finally clean()
    }

    "keep the tab shown in view as the shown one changes, there and back" in {
      val current = Var("t0")
      val bar = barOf(12, current = current)
      try {
        eventually(whole(bar, "t0")) shouldBe true
        fx(whole(bar, "t11")) shouldBe false
        fx(current @= "t11")
        eventually(whole(bar, "t11")) shouldBe true
        fx(whole(bar, "t0")) shouldBe false
        fx(current @= "t5")
        eventually(whole(bar, "t5")) shouldBe true
        fx(current @= "t0")
        eventually(whole(bar, "t0")) shouldBe true
        // with room for the fade beside it, so the fade lies over none of it
        fx(scrollOf(bar).revealMargin()) should be >= fadeLength
      }
      finally clean()
    }
  }

  "A tab bar's edge fades" should {
    "not be there while the tabs fit" in {
      val bar = barOf(3, width = 1000.0)
      try {
        fx(bar.overflowing()) shouldBe false
        val (start, end) = fx(bar.fades)
        fx(bar.childComponents.exists(c => (c eq start) || (c eq end))) shouldBe false
      }
      finally clean()
    }

    "fade only the side with more beyond it, following the scroll, above the tabs' foot and never over an underline" in {
      val bar = barOf(12)
      try {
        val scroll = fx(scrollOf(bar))
        eventually(bar.overflowing()) shouldBe true
        val (start, end) = fx(bar.fades)
        fx(bar.childComponents.exists(_ eq start) && bar.childComponents.exists(_ eq end)) shouldBe true
        // at the start: only the end, at the strip's right
        fx(scroll.offset()) shouldBe 0.0
        fx(start.visible()) shouldBe false
        fx(end.visible()) shouldBe true
        fx(end.size.width()) shouldBe fadeLength
        fx(end.absoluteLeft + end.size.width()) shouldBe fx(scroll.absoluteLeft + scroll.size.width()) +- 0.5
        // above the tabs' foot: the underline (its last 3 pixels) and the rule are never under it
        fx(end.absoluteTop) shouldBe fx(bar.absoluteTop)
        fx(end.size.height()) shouldBe TabBar.height - 3.0
        val t = fx(bar.tabs().head)
        fx(end.absoluteTop + end.size.height()) should be <= fx(t.absoluteTop + TabBar.height - 3.0)
        // from the bar's fill to clear, inward; and the pointer goes through it
        fx(end.gradient().nonEmpty) shouldBe true
        // between: both
        fx(scroll.scrollTo(200.0))
        fx(start.visible() && end.visible()) shouldBe true
        fx(start.absoluteLeft) shouldBe fx(scroll.absoluteLeft) +- 0.5
        fx(start.size.width()) shouldBe fadeLength
        // at the end: only the start
        fx(scroll.scrollTo(100000.0))
        fx(start.visible()) shouldBe true
        fx(end.visible()) shouldBe false
        // and gone from the bar once the tabs fit again
        fx((2 to 11).reverse.foreach(i => bar.remove("t" + i.toString)))
        eventually(bar.overflowing()) shouldBe false
        fx(bar.childComponents.exists(c => (c eq start) || (c eq end))) shouldBe false
      }
      finally clean()
    }

    "lie the start's at the right in a right-to-left language" in {
      fx(Direction.set(true))
      try {
        val bar = barOf(12)
        val scroll = fx(scrollOf(bar))
        eventually(bar.overflowing()) shouldBe true
        val (start, end) = fx(bar.fades)
        fx(scroll.offset()) shouldBe 0.0
        // at its start (the right) more lies to the left: the end's fade, at the left
        fx(end.visible()) shouldBe true
        fx(end.absoluteLeft) shouldBe fx(scroll.absoluteLeft) +- 0.5
        fx(scroll.scrollTo(100000.0))
        fx(start.visible()) shouldBe true
        fx(start.absoluteLeft + start.size.width()) shouldBe fx(scroll.absoluteLeft + scroll.size.width()) +- 0.5
      }
      finally {
        clean()
        fx(Direction.set(false))
      }
    }
  }
}

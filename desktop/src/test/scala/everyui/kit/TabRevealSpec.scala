package everyui.kit

import everyui.component.{Component, Container}
import everyui.focus.Focus
import everyui.menu.MenuItem
import everyui.{FxSpec, ui}
import reactify.*

/** The tab shown on a bar whose tabs overflow is brought wholly into view, its label and close button with a little room
  * either side, and never under what trails the tabs (the "+" and the app's own): as it is opened past the bar's end,
  * shown, opened as the one shown already, moved, and renamed longer. */
class TabRevealSpec extends FxSpec {
  // a bar 400 wide of `n` closable tabs, with a "+" and a pin of the app's after them
  private def barOf(current: Var[String], n: Int): (TabBar, Component) = fx {
    ui.children.clear()
    Focus.focused @= None
    val bar = new TabBar(current, 400.0, showOnFocus = false)
    (0 until n).foreach(i => bar.add("t" + i.toString, "Tab number " + i.toString, closable = true))
    bar.addMenu @= Some(() => List(MenuItem("New")))
    val pin = new Container
    pin.size.width @= 24.0
    pin.size.height @= 24.0
    bar.trailing @= List(pin)
    bar.position.left @= 100.0
    bar.position.top @= 50.0
    ui.children += bar
    (bar, pin)
  }

  private def scrollOf(bar: TabBar): Component = bar.childComponents.find(_.kind == "ScrollContainer").get

  // whether `key`'s tab, its close button with it, is inside the bar's visible strip, short of what trails the tabs
  private def whole(bar: TabBar, pin: Component, key: String): Boolean = {
    val t = bar(key).get
    val s = scrollOf(bar)
    val left = t.absoluteLeft
    val right = left + t.size.width()
    val end = math.min(s.absoluteLeft + s.size.width(), math.min(bar.addButton.get.absoluteLeft, pin.absoluteLeft))
    val close = t.closeButton.get
    left >= s.absoluteLeft - 0.5 && right <= end + 0.5 &&
      close.absoluteLeft + close.size.width() <= end + 0.5
  }

  private def clean(): Unit = fx {
    ui.children.clear()
    Focus.focused @= None
  }

  "The tab shown on a bar that overflows" should {
    "be brought wholly into view as it is opened past the bar's end, short of the + and the app's own" in {
      val current = Var("t0")
      val (bar, pin) = barOf(current, 8)
      try {
        eventually(whole(bar, pin, "t0")) shouldBe true
        fx {
          bar.add("new", "A newly opened tab", closable = true)
          current @= "new"
        }
        // placed past the bar's end along the strip
        fx(bar("new").get.position.left()) should be > 400.0
        eventually(whole(bar, pin, "new")) shouldBe true
        // and the one opened as the one shown already
        fx {
          current @= "later"
          bar.add("later", "Opened as the one shown", closable = true, at = 0)
        }
        eventually(whole(bar, pin, "later")) shouldBe true
      }
      finally clean()
    }
    "be brought into view as it is shown, moved and renamed longer" in {
      val current = Var("t0")
      val (bar, pin) = barOf(current, 8)
      try {
        fx(current @= "t7")
        eventually(whole(bar, pin, "t7")) shouldBe true
        fx(whole(bar, pin, "t0")) shouldBe false
        fx(current @= "t0")
        eventually(whole(bar, pin, "t0")) shouldBe true
        // moved to the end, as Alt+Shift and an arrow move it
        fx(bar.move("t0"))
        eventually(whole(bar, pin, "t0")) shouldBe true
        fx(bar.move("t0", 0))
        eventually(whole(bar, pin, "t0")) shouldBe true
        // the last one shown and renamed longer: its close button still in view
        fx(current @= "t7")
        eventually(whole(bar, pin, "t7")) shouldBe true
        val was = fx(bar("t7").get.size.width())
        fx(bar("t7").get.label @= "Tab seven, renamed longer")
        eventually(bar("t7").get.size.width() > was + 50.0 && whole(bar, pin, "t7")) shouldBe true
      }
      finally clean()
    }
  }
}

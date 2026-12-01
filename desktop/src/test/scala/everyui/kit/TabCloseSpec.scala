package everyui.kit

import everyui.Color
import everyui.component.Component
import everyui.event.Pointer
import everyui.focus.Focus
import everyui.render.Host
import everyui.theme.Theme
import everyui.{FxSpec, ui}
import javafx.scene.input.{MouseButton, MouseEvent}
import reactify.*

/** A closable tab's close target (`TabClose`): 24 px square with a fine pointer and 44 without one, centred on the ×
  * and over the tab's padding, the tab no wider; a click a few pixels off the glyph but in it closes the tab, one on
  * the label shows it; a hovering pointer over it lights a round plate and brightens the glyph, a finger's press shows
  * the plate until it lifts and leaves nothing lit; Tab reaches it, its ring drawn for the keys alone, and Enter closes.
  * Driven by the mouse events JavaFX sends the nodes, fired at the node under the point. */
class TabCloseSpec extends FxSpec {
  private def mouse(on: Component, kind: javafx.event.EventType[MouseEvent], x: Double, y: Double,
                    finger: Boolean = false): Unit = fx {
    javafx.event.Event.fireEvent(on.node.fx, new MouseEvent(kind, x, y, x, y, MouseButton.PRIMARY, 1, false, false,
      false, false, kind == MouseEvent.MOUSE_PRESSED, false, false, finger, false, true, null))
  }
  private def click(on: Component, x: Double, y: Double): Unit = {
    mouse(on, MouseEvent.MOUSE_PRESSED, x, y)
    mouse(on, MouseEvent.MOUSE_RELEASED, x, y)
    mouse(on, MouseEvent.MOUSE_CLICKED, x, y)
  }

  private def press(key: String): Unit = fx {
    Pointer.usedAt = -1.0e9
    Focus.key(key, true)
    Focus.key(key, false)
  }

  // a bar of an open tab and a closable one, on the screen, and the keys asked to close
  private def barOf(current: Var[String]): (TabBar, TabItem, List[String] => Unit, () => List[String]) = fx {
    ui.children.clear()
    Focus.focused @= None
    val bar = new TabBar(current, 800.0, showOnFocus = false)
    bar.add("a", "Alpha")
    val b = bar.add("b", "Beta", closable = true)
    bar.position.left @= 100.0
    bar.position.top @= 50.0
    ui.children += bar
    var asked = List.empty[String]
    bar.closing.attach(k => asked = asked :+ k)
    (bar, b, l => asked = l, () => asked)
  }

  private def clean(): Unit = fx {
    ui.children.clear()
    Focus.focused @= None
  }

  "A closable tab's close target" should {
    "reach 24 px square with a fine pointer, its plate centred on the glyph, the tab no wider" in {
      val (_, b, _, _) = barOf(Var("a"))
      try {
        val t = fx(b.closeTarget.get)
        val glyph = fx(b.closeButton.get)
        eventually(glyph.size.width() > 0.0) shouldBe true
        fx((t.size.width(), t.size.height())) shouldBe (TabClose.plate, TabClose.plate)
        fx(t.absoluteLeft + TabClose.plate / 2.0) shouldBe fx(glyph.absoluteLeft + glyph.size.width() / 2.0) +- 0.5
        fx(t.absoluteTop + TabClose.plate / 2.0) shouldBe fx(b.absoluteTop + TabBar.height / 2.0) +- 0.5
        val (cx, cy) = fx((t.absoluteLeft + TabClose.plate / 2.0, t.absoluteTop + TabClose.plate / 2.0))
        fx(List(-11.5, 11.5).map(d => b.closeHolds(cx + d, cy + d))) shouldBe List(true, true)
        fx(List(-12.5, 12.5).map(d => b.closeHolds(cx + d, cy))) shouldBe List(false, false)
        // the tab ends the padding past the glyph, as it did, and the target is within it
        fx(b.absoluteLeft + b.size.width()) shouldBe fx(glyph.absoluteLeft + glyph.size.width() + TabItem.padH) +- 0.5
        fx(t.absoluteLeft + t.size.width()) should be <= fx(b.absoluteLeft + b.size.width())
      }
      finally clean()
    }
    "reach 44 px square without a fine pointer, over the padding, the tab no wider and its plate as it was" in {
      val was = Host.args
      fx(Host.args = Host.args + ("pointer" -> "false"))
      try {
        val (_, b, _, _) = barOf(Var("a"))
        val t = fx(b.closeTarget.get)
        val glyph = fx(b.closeButton.get)
        eventually(glyph.size.width() > 0.0) shouldBe true
        // what it draws stays round the glyph, clear of the words; what it takes is 44 across, the tab's height
        fx((t.size.width(), t.size.height())) shouldBe (TabClose.plate, TabClose.plate)
        val (cx, cy) = fx((glyph.absoluteLeft + glyph.size.width() / 2.0, b.absoluteTop + TabBar.height / 2.0))
        fx(t.absoluteLeft + TabClose.plate / 2.0) shouldBe cx +- 0.5
        fx(List(-21.5, 21.5).map(d => b.closeHolds(cx + d, cy))) shouldBe List(true, true)
        fx(List(-21.5, 21.5).map(d => b.closeHolds(cx, cy + d))) shouldBe List(true, true)
        fx(List(-22.5, 22.5).map(d => b.closeHolds(cx + d, cy))) shouldBe List(false, false)
        fx(cx + 22.0) should be <= fx(b.absoluteLeft + b.size.width())
        fx(b.absoluteLeft + b.size.width()) shouldBe fx(glyph.absoluteLeft + glyph.size.width() + TabItem.padH) +- 0.5
      }
      finally {
        fx(Host.args = was)
        clean()
      }
    }
    "close the tab from a click a few px off the glyph, and a click on the label show it" in {
      val current = Var("a")
      val (_, b, _, asked) = barOf(current)
      try {
        val glyph = fx(b.closeButton.get)
        eventually(glyph.size.width() > 0.0) shouldBe true
        val row = fx(glyph.parent().get)
        val (gx, gy) = fx((glyph.absoluteLeft, glyph.absoluteTop + glyph.size.height() / 2.0))
        // beside the glyph, on the row of words, and under it, on the tab itself
        click(row, gx + glyph.size.width() + 3.0, gy)
        asked() shouldBe List("b")
        fx(current()) shouldBe "a"
        click(b, gx - 3.0, gy + glyph.size.height() / 2.0 + 2.0)
        asked() shouldBe List("b", "b")
        fx(current()) shouldBe "a"
        // the label
        val label = fx(row.childComponents.head)
        click(label, fx(label.absoluteLeft + 4.0), gy)
        fx(current()) shouldBe "b"
        asked() shouldBe List("b", "b")
        // past the target (4 px beyond the glyph), on the padding at the tab's end
        click(b, fx(b.absoluteLeft + b.size.width() - 2.0), gy)
        asked() shouldBe List("b", "b")
      }
      finally clean()
    }
    "light a plate under a hovering pointer, show a finger's press until it lifts, and leave nothing lit" in {
      val (_, b, _, _) = barOf(Var("a"))
      try {
        val t = fx(b.closeTarget.get)
        val glyph = fx(b.closeButton.get)
        eventually(glyph.size.width() > 0.0) shouldBe true
        val (cx, cy) = fx((t.absoluteLeft + TabClose.plate / 2.0, t.absoluteTop + TabClose.plate / 2.0))
        fx(t.backgroundColor()) shouldBe Color.Clear
        fx(glyph.color()) shouldBe fx(Theme.muted())
        mouse(b, MouseEvent.MOUSE_MOVED, cx, cy)
        fx(t.backgroundColor()) shouldBe fx(Theme.controlLit())
        fx(glyph.color()) shouldBe fx(Theme.text())
        fx(t.radius()) shouldBe TabClose.plate / 2.0
        // off it onto the label, then off the tab
        mouse(b, MouseEvent.MOUSE_MOVED, fx(b.absoluteLeft + 20.0), cy)
        fx(t.backgroundColor()) shouldBe Color.Clear
        mouse(b, MouseEvent.MOUSE_MOVED, cx, cy)
        mouse(b, MouseEvent.MOUSE_EXITED, cx, cy + 60.0)
        fx(t.backgroundColor()) shouldBe Color.Clear
        fx(glyph.color()) shouldBe fx(Theme.muted())
        // a finger: pressed, the plate; lifted, nothing
        mouse(b, MouseEvent.MOUSE_PRESSED, cx, cy, finger = true)
        fx(t.backgroundColor()) shouldBe fx(Theme.controlLit())
        mouse(b, MouseEvent.MOUSE_RELEASED, cx, cy, finger = true)
        fx(t.backgroundColor()) shouldBe Color.Clear
        fx(glyph.color()) shouldBe fx(Theme.muted())
        // a finger's move over it lights nothing
        mouse(b, MouseEvent.MOUSE_MOVED, cx, cy, finger = true)
        fx(t.backgroundColor()) shouldBe Color.Clear
      }
      finally clean()
    }
    "be reached by Tab, ringed for the keys alone, and close with Enter" in {
      val (_, b, _, asked) = barOf(Var("a"))
      try {
        val t = fx(b.closeTarget.get)
        fx(t.borderWidth()) shouldBe 0.0
        fx(b.focus())
        press("Tab")
        fx(Focus.focused()) shouldBe Some(t)
        fx(t.borderWidth()) should be > 0.0
        fx(b.closeButton.get.color()) shouldBe fx(Theme.text())
        press("Enter")
        asked() shouldBe List("b")
      }
      finally clean()
    }
  }
}

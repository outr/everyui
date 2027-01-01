package everyui.component

import everyui.event.{Flick, Stretch}
import everyui.focus.Focus
import everyui.list.{ListRow, VirtualList}
import everyui.perf.Quality
import everyui.{FxSpec, ui}
import javafx.scene.input.{MouseButton, MouseEvent}
import reactify.*

/** A page, a rail and a list dragged past their ends where the platform's scrolls give there (`Stretch.on`, an iPhone's
  * and an iPad's, set here): drawn further than their offset by the rubber band, the offset never past an end, and back
  * once the finger lifts; not where there is nothing to scroll, nor anywhere else. What springs goes at once
  * (`Quality.glides` off), so the places are exact. */
class StretchScrollSpec extends FxSpec {
  private var now = 0.0

  private def mouse(on: Container, kind: javafx.event.EventType[MouseEvent], x: Double, y: Double): Unit =
    javafx.event.Event.fireEvent(on.node.fx, new MouseEvent(kind, x, y, x, y, MouseButton.PRIMARY, 1, false, false,
      false, false, true, false, false, true, false, false, null))

  // a finger down at 200, 150 and moved by `dx`, `dy` in ten moves
  private def drag(on: Container, dx: Double, dy: Double): Unit = {
    mouse(on, MouseEvent.MOUSE_PRESSED, 200.0, 150.0)
    (1 to 10).foreach { i =>
      now += 16.0
      mouse(on, MouseEvent.MOUSE_DRAGGED, 200.0 + dx * i / 10.0, 150.0 + dy * i / 10.0)
    }
    now += 200.0
  }
  private def lift(on: Container, dx: Double, dy: Double): Unit =
    mouse(on, MouseEvent.MOUSE_RELEASED, 200.0 + dx, 150.0 + dy)

  private def stretching[C <: Container](gives: Boolean, make: => C)(test: C => Unit): Unit = {
    val was = Stretch.on
    try {
      val part = fx {
        Stretch.on = () => gives
        Flick.ticks = () => now
        Quality.glides = false
        val made = make
        ui.children.clear()
        ui.children += made
        made
      }
      // (a turn for what was put there to be laid out)
      fx(())
      fx(test(part))
    } finally fx {
      ui.children.clear()
      Focus.focused @= None
      Stretch.on = was
      Flick.ticks = () => everyui.render.Platform.ticks()
      Quality.glides = true
    }
  }

  private def scroll(across: Boolean, long: Double): ScrollContainer = {
    val s = new ScrollContainer(horizontal = across)
    s.size.width @= 400.0
    s.size.height @= 300.0
    val held = new Container
    held.size.width @= (if (across) long else 400.0)
    held.size.height @= (if (across) 300.0 else long)
    s.content.children += held
    s
  }

  "A page that gives past its ends" should {
    "be drawn past its top by the rubber band, and back as the finger lifts" in
      stretching(gives = true, scroll(across = false, 3000.0)) { s =>
        drag(s, 0.0, 100.0)
        s.offset() shouldBe 0.0
        s.content.position.top() shouldBe Stretch.band(100.0, 300.0) +- 0.01
        lift(s, 0.0, 100.0)
        s.content.position.top() shouldBe 0.0
      }
    "be drawn past its foot" in stretching(gives = true, scroll(across = false, 3000.0)) { s =>
      s.scrollTo(2700.0)
      drag(s, 0.0, -100.0)
      s.offset() shouldBe 2700.0
      s.content.position.top() shouldBe (-2700.0 - Stretch.band(100.0, 300.0)) +- 0.01
      lift(s, 0.0, -100.0)
      s.content.position.top() shouldBe -2700.0
    }
    "stay where it is with nothing to scroll" in stretching(gives = true, scroll(across = false, 200.0)) { s =>
      drag(s, 0.0, 100.0)
      s.content.position.top() shouldBe 0.0
      lift(s, 0.0, 100.0)
    }
    "give along a rail" in stretching(gives = true, scroll(across = true, 3000.0)) { s =>
      drag(s, 100.0, 0.0)
      s.offset() shouldBe 0.0
      s.content.position.left() shouldBe Stretch.band(100.0, 400.0) +- 0.01
      lift(s, 100.0, 0.0)
      s.content.position.left() shouldBe 0.0
    }
  }

  "A page that does not" should {
    "stop at its top" in stretching(gives = false, scroll(across = false, 3000.0)) { s =>
      drag(s, 0.0, 100.0)
      s.content.position.top() shouldBe 0.0
      lift(s, 0.0, 100.0)
    }
  }

  "A list that gives past its ends" should {
    "draw its rows past its top, and take that back before it scrolls" in stretching(gives = true, {
      val l = VirtualList.text[String](Var((0 until 200).map("r" + _).toVector), s => s, s => s)
      l.size.width @= 400.0
      l.size.height @= 300.0
      l
    }) { l =>
      def first: Double = l.children().collectFirst { case r: ListRow[?] if r.index() == 0 => r.position.top() }.get
      val at = first
      drag(l, 0.0, 100.0)
      l.offset() shouldBe 0.0
      first shouldBe (at + Stretch.band(100.0, 300.0)) +- 0.01
      // back up past where it was: the rows home first, then scrolled by the rest
      now += 16.0
      mouse(l, MouseEvent.MOUSE_DRAGGED, 200.0, 110.0)
      l.offset() shouldBe 40.0 +- 0.01
      first shouldBe (at - 40.0) +- 0.01
      now += 200.0
      lift(l, 0.0, -40.0)
      l.offset() shouldBe 40.0 +- 0.01
    }
  }
}

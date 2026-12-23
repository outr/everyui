package everyui.date

import everyui.component.{Component, Container, ScrollContainer}
import everyui.event.{Fling, Flick, Haptics, KeyEvent, Keys, LandingRun, Pointer, PointerKind}
import everyui.focus.Focus
import everyui.motion.ReduceMotion
import everyui.perf.Quality
import everyui.{FxSpec, ui}
import javafx.scene.input.{MouseButton, MouseEvent, ScrollEvent}
import reactify.*

/** A time picker's wheels turned by a drag, on a page that scrolls: a finger, or a mouse held down, moves the values
  * with it, the one in the middle chosen as it comes there; a flick spins the wheel on to rest on a value, a press stops
  * it, and it settles on the nearest rather than the one tapped; the minutes go round their end, morning and afternoon
  * stop at theirs; with less motion asked for nothing spins; a finger ticks past each value and a mouse does not; and
  * the page never moves. The drag is timed on `Flick.ticks`, and what glides goes all the way at once (as at Minimal)
  * but in the cases that say so, which are waited for by the wheel coming to rest. */
class TimeWheelDragSpec extends FxSpec {
  // the clock the finger's moves are timed by, moved on only where a case says
  private var now = 10000.0
  private var ticked = 0

  private def mouse(on: Component, kind: javafx.event.EventType[MouseEvent], x: Double, y: Double, finger: Boolean,
                    still: Boolean = false): Unit =
    // a touch screen's finger comes to JavaFX as the mouse, made from the touch (synthesized)
    javafx.event.Event.fireEvent(on.node.fx, new MouseEvent(kind, x, y, x, y, MouseButton.PRIMARY, 1, false, false,
      false, false, true, false, false, finger, false, still, null))

  private def middle(c: Component): (Double, Double) =
    (c.absoluteLeft + c.size.width() / 2.0, c.absoluteTop + c.size.height() / 2.0)

  private def press(on: Component, finger: Boolean = true): Unit = {
    val (x, y) = middle(on)
    mouse(on, MouseEvent.MOUSE_PRESSED, x, y, finger, still = true)
  }
  // moved to `by` below where it was pressed, 16 ms on
  private def move(on: Component, by: Double, finger: Boolean = true): Unit = {
    val (x, y) = middle(on)
    now += 16.0
    mouse(on, MouseEvent.MOUSE_DRAGGED, x, y + by, finger)
  }
  // lifted there `still` ms later, with the click JavaFX sends after it
  private def lift(on: Component, by: Double, still: Double = 0.0, finger: Boolean = true): Unit = {
    val (x, y) = middle(on)
    now += still
    mouse(on, MouseEvent.MOUSE_RELEASED, x, y + by, finger)
    mouse(on, MouseEvent.MOUSE_CLICKED, x, y + by, finger)
  }
  // `by` in four even moves, let go at once
  private def flick(on: Component, by: Double): Unit = {
    press(on)
    (1 to 4).foreach(i => move(on, by * i / 4.0))
    lift(on, by)
  }
  // `by` in four even moves, held a moment, and let go
  private def drag(on: Component, by: Double, finger: Boolean = true): Unit = {
    press(on, finger)
    (1 to 4).foreach(i => move(on, by * i / 4.0, finger))
    lift(on, by, Fling.stopped + 10.0, finger)
  }
  // a finger put down `by` below the middle, rolled `wobble` as it presses, and lifted
  private def tap(on: Component, by: Double, wobble: Double = 0.0): Unit = {
    val (x, y) = middle(on)
    mouse(on, MouseEvent.MOUSE_PRESSED, x, y + by, finger = true, still = true)
    now += 60.0
    if (wobble != 0.0) mouse(on, MouseEvent.MOUSE_DRAGGED, x, y + by + wobble, finger = true)
    mouse(on, MouseEvent.MOUSE_RELEASED, x, y + by + wobble, finger = true, still = true)
    mouse(on, MouseEvent.MOUSE_CLICKED, x, y + by + wobble, finger = true, still = true)
  }

  // the mouse's wheel turned a notch down over it, a while after the last one (JavaFX's turns are told apart by when
  // they came alone: `Pointer.hold`)
  private def notch(on: Component, ctrl: Boolean = false): Unit = {
    Pointer.consumed = None
    javafx.event.Event.fireEvent(on.node.fx, new ScrollEvent(ScrollEvent.SCROLL, 0, 0, 0, 0, false, ctrl, false, false,
      false, false, 0, -40, 0, -40, ScrollEvent.HorizontalTextScrollUnits.NONE, 0, ScrollEvent.VerticalTextScrollUnits.NONE, 0,
      0, null))
  }

  // a page 400 high of a picker at 2:35 PM and room below it to scroll down to
  private class Page {
    val picker: TimePicker = new TimePicker(Var(Option(ClockTime(14, 35))), step = 5, twelve = true)
    val filler: Container = new Container {
      size.width @= 300.0
      size.height @= 2000.0
      position.top @= 300.0
    }
    val scroll: ScrollContainer = new ScrollContainer {
      size.width @= 400.0
      size.height @= 400.0
    }
    scroll.content.children ++= List(picker, filler)
    val minute: TimeWheel = picker.minuteWheel
    val row: Double = minute.size.height() / 3.0
    def rested: Boolean = !minute.spinning && minute.turned == 0.0
  }

  private def onScreen[T](glides: Boolean = false, staged: Boolean = false)(test: Page => T): T = {
    if (staged) onStage()
    val p = fx {
      Flick.ticks = () => now
      Quality.glides = glides
      ticked = 0
      Haptics.tick = () => ticked += 1
      ui.children.clear()
      val p = new Page
      ui.children += disposedAfter(p.scroll)
      p
    }
    try test(p) finally {
      fx {
        Flick.ticks = () => everyui.render.Platform.ticks()
        Quality.glides = true
        Haptics.tick = () => everyui.render.Platform.hapticTick()
        ReduceMotion.on @= false
        ui.children.clear()
        Focus.focused @= None
      }
      if (staged) offStage()
    }
  }

  "A drag on a time's wheel" should {
    "move its values with the finger, choosing each as it comes to the middle, and settle on the nearest" in
      onScreen() { p => fx {
        var heard = List.empty[Option[ClockTime]]
        p.picker.value.attach(v => heard = heard :+ v)
        press(p.minute)
        move(p.minute, -p.row * 0.4)
        p.minute.turned shouldBe p.row * 0.4 +- 0.001
        p.minute.at() shouldBe 7
        move(p.minute, -p.row * 0.75)
        p.minute.turned shouldBe -p.row * 0.25 +- 0.001
        p.picker.value() shouldBe Some(ClockTime(14, 40))
        move(p.minute, -p.row * 2.2)
        p.minute.turned shouldBe p.row * 0.2 +- 0.001
        lift(p.minute, -p.row * 2.2, Fling.stopped + 10.0)
        p.rested shouldBe true
        p.minute.at() shouldBe 9
        heard shouldBe List(Some(ClockTime(14, 40)), Some(ClockTime(14, 45)))
        p.scroll.offset() shouldBe 0.0
      } }
    "do the same under a mouse held down, which ticks nothing where a finger ticks past each value" in
      onScreen() { p => fx {
        drag(p.minute, p.row * 2.2, finger = false)
        (p.minute.at(), ticked) shouldBe ((5, 0))
        drag(p.minute, -p.row * 2.2)
        (p.minute.at(), ticked) shouldBe ((7, 2))
        p.rested shouldBe true
        p.scroll.offset() shouldBe 0.0
      } }
    "go round the end" in onScreen() { p => fx {
      p.picker.value @= Some(ClockTime(14, 55))
      drag(p.minute, -p.row)
      p.picker.value() shouldBe Some(ClockTime(14, 0))
      drag(p.minute, p.row)
      p.picker.value() shouldBe Some(ClockTime(14, 55))
    } }
    "stop at the ends of morning and afternoon, and turn back from there as the finger does" in
      onScreen() { p => fx {
        val period = p.picker.period.get
        drag(period, -p.row * 2.0)
        (period.at(), period.turned) shouldBe ((1, 0.0))
        press(period)
        move(period, p.row * 3.0)
        (period.at(), period.turned) shouldBe ((0, 0.0))
        // by where the finger is, not from where the wheel stopped
        move(period, p.row * 0.75)
        period.at() shouldBe 0
        period.turned shouldBe p.row * 0.25 +- 0.001
        lift(period, p.row * 0.75, Fling.stopped + 10.0)
        p.picker.value() shouldBe Some(ClockTime(2, 35))
        flick(period, -p.row * 1.5)
        p.picker.value() shouldBe Some(ClockTime(14, 35))
        period.turned shouldBe 0.0
      } }
    "leave the page alone, which a drag beside the wheels scrolls" in onScreen() { p => fx {
      flick(p.minute, -60.0)
      flick(p.picker.hours, -60.0)
      p.scroll.offset() shouldBe 0.0
      drag(p.filler, -60.0)
      p.scroll.offset() should be > 50.0
    } }
  }

  // where a flick of 60 px in 64 ms, up from the value `from`, brings a wheel to rest: as far again as a fling of that
  // speed goes, slowing two and a half times as soon
  private def flicked(from: Int, row: Double): Int =
    (from + math.floor((60.0 + Fling.distance(60.0 / 64.0) / 2.5) / row + 0.5).toInt) % 12

  "A flick on a time's wheel" should {
    "spin it on to rest on a value" in onScreen() { p => fx {
      flick(p.minute, -60.0)
      p.minute.at() shouldBe flicked(7, p.row)
      p.rested shouldBe true
    } }
    "slow it over the frames, the value in the middle chosen all the while" in
      onScreen(glides = true, staged = true) { p =>
        val seen = fx {
          flick(p.minute, -56.0)
          p.minute.spinning shouldBe true
          // not yet a frame on: what OK would answer now is what shows
          p.minute.at()
        }
        seen shouldBe 7 + math.floor(56.0 / fx(p.row) + 0.5).toInt
        eventually(p.rested) shouldBe true
        fx {
          p.minute.at() should not be seen
          p.picker.value().map(_.minute) shouldBe Some(p.minute.at() * 5)
          p.scroll.offset() shouldBe 0.0
        }
      }
    "be stopped by a tap, which settles it on the nearest value and not the one tapped" in
      onScreen(glides = true, staged = true) { p =>
        // the flick and the tap in one turn, before a frame of the spin: 1.4 rows on
        fx {
          flick(p.minute, -p.row * 1.4)
          p.minute.spinning shouldBe true
          tap(p.minute, p.row)
          p.minute.at() shouldBe 8
        }
        eventually(p.rested) shouldBe true
        fx(p.minute.at()) shouldBe 8
      }
    "give way to a key, and to a time the app sets" in onScreen(glides = true) { p => fx {
      flick(p.minute, -p.row * 1.4)
      p.minute.event.key.down @= KeyEvent(Keys.of("ArrowDown"), "ArrowDown")
      (p.minute.at(), p.rested) shouldBe ((9, true))
      flick(p.minute, -p.row * 1.4)
      p.picker.value @= Some(ClockTime(9, 5))
      (p.minute.at(), p.rested) shouldBe ((1, true))
    } }
    "not spin with less motion asked for: it settles at once where it was let go" in
      onScreen(glides = true) { p => fx {
        ReduceMotion.on @= true
        flick(p.minute, -p.row * 1.4)
        (p.minute.at(), p.rested) shouldBe ((8, true))
      } }
  }

  "A tap on a time's wheel" should {
    "go to the value tapped, once, however the finger rolled" in onScreen() { p => fx {
      tap(p.minute, p.row)
      p.minute.at() shouldBe 8
      tap(p.minute, -p.row, wobble = 3.0)
      p.minute.at() shouldBe 7
      tap(p.minute, 0.0)
      (p.minute.at(), p.rested) shouldBe ((7, true))
    } }
  }

  "A mouse's wheel over a time's wheel" should {
    "turn it a value a notch and scroll nothing, morning and afternoon too, but with Ctrl held, a zoom's" in
      onScreen() { p => fx {
        // whether the last turn was kept from what the wheel is in, the browser's own scroll among it (`Pointer.wheelTaken`)
        def taken: Boolean = Pointer.consumed.exists(_.kind == PointerKind.Wheel)
        val period = p.picker.period.get
        notch(p.minute)
        (p.minute.at(), taken) shouldBe ((8, true))
        List(0, 1, 0).foreach { to =>
          notch(period)
          (period.at(), taken) shouldBe ((to, true))
        }
        p.scroll.offset() shouldBe 0.0
        notch(p.minute, ctrl = true)
        (p.minute.at(), taken) shouldBe ((8, false))
        notch(p.filler)
        taken shouldBe false
        p.scroll.offset() should be > 0.0
      } }
  }

  "A glide to a place" should {
    "land exactly there whatever its frames, each step on the way" in {
      List(16.0, 7.0, 90.0).foreach { frame =>
        var steps = Vector.empty[Double]
        val run = fx(new LandingRun(-200.0, 2.5, d => { steps = steps :+ d; d }))
        fx(while (run.advance(frame)) ())
        steps.sum shouldBe -200.0 +- 0.0001
        steps.forall(_ <= 0.0) shouldBe true
        run.gliding shouldBe false
      }
    }
  }
}

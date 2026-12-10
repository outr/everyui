package everyui.qt

import everyui.chat.{ChatEntry, Participant, Transcript}
import everyui.component.{Component, Container, ScrollContainer}
import everyui.list.VirtualList
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import reactify.*

/** A mouse wheel's click scrolls Chrome's distance however the platform hands it, on a chat's Transcript, a plain
  * ScrollContainer and a VirtualList alike, at the app's wheelSpeed of 1 and of 2: 120 of the window's pixels a notch on
  * Linux (Chrome's three lines of 40, the system's three lines a notch), its angle taken in proportion and never
  * rounded on the way. Each turn is handed to the window as the system hands it (`eui_test_window_turn`, the walk's
  * `turnat`): KWin's coarse notch (an angle of 120 with the compositor's 15 pixels beside it, from the seat's one device,
  * which Qt on Wayland names a touchpad wherever the compositor offers pointer gestures), X11's (the angle alone), a
  * high-resolution wheel's click (Logitech's, eight eighths of 15, each with its few pixels), and a click under KDE's
  * ScrollFactor of 1.5 (eight eighths of 22 and 23 that sum to 180, and one turn of 180), which scrolls 180, as Chrome
  * honours it. A touchpad's turn (in a phase, Wayland's finger source) goes its own pixels, one for one, at either
  * wheelSpeed (`touchpadSpeed` is its own). How far a list moved is read off a row that stays in view, so rows measured
  * as they come into view do not count. */
class QtWheelDistanceSpec extends AnyWordSpec with Matchers with OnQtThread {
  QtLayerSpec.started

  private val notch = 120.0

  // `eui_test_window_turn`'s bits
  private val phase = 1
  private val system = 2
  private val seat = 8

  // past a notch's glide (a few frames)
  private def settle(): Unit = Abi.eui_test_pump(400.0)

  // a turn handed to the window at the middle of `c`
  private def turn(c: Component, angle: Double, pixels: Double, how: Int): Unit =
    Abi.eui_test_window_turn(c.absoluteLeft + c.size.width() / 2, c.absoluteTop + c.size.height() / 2, angle, pixels, how)

  // what scrolls, put back where it started before each case, and how far it has moved down since
  private trait Scrolled {
    def target: Component
    def start(): Unit
    def moved: Double
  }

  private def page(): (Scrolled, () => Unit) = {
    val long = new Container
    long.size.width @= 600.0
    long.size.height @= 6000.0
    val p = new ScrollContainer
    p.size.width @= 600.0
    p.size.height @= 400.0
    p.content.children += long
    everyui.ui.children += p
    val s = new Scrolled {
      def target: Component = p
      def start(): Unit = {
        p.scrollTo(1000.0)
        Abi.eui_test_pump(60.0)
      }
      def moved: Double = p.offset() - 1000.0
    }
    (s, () => {
      everyui.ui.children -= p
      p.dispose()
    })
  }

  // a list's (or a transcript's list's) movement, by where row `k`, near the view's foot as it starts, is seen
  private class ByRow(list: VirtualList[?], shown: Component, from: Double) extends Scrolled {
    private var k = 0
    private var seen = 0.0
    def target: Component = shown
    def start(): Unit = {
      list.scrollTop(from)
      (1 to 5).foreach { _ =>
        list.refresh()
        Abi.eui_test_pump(60.0)
      }
      k = list.indexAt(list.offset() + list.size.height() - 60.0)
      seen = list.top(k) - list.offset()
    }
    def moved: Double = seen - (list.top(k) - list.offset())
  }

  private def rows(): (Scrolled, () => Unit) = {
    val items = Var((0 until 600).map(i => "item " + i).toVector)
    val list = VirtualList.text[String](items, s => s, s => s)
    list.size.width @= 600.0
    list.size.height @= 400.0
    everyui.ui.children += list
    (new ByRow(list, list, 2000.0), () => {
      everyui.ui.children -= list
      list.dispose()
    })
  }

  private def transcript(): (Scrolled, () => Unit) = {
    val ada = Participant("u-ada", "Ada")
    val me = Participant("u-me", "Me")
    val entries = Var((0 until 200).toVector.map { i =>
      ChatEntry.message("m" + i, if (i % 3 == 0) me else ada, self = i % 3 == 0, "Message " + i): ChatEntry
    })
    val t = new Transcript(entries)
    t.size.width @= 600.0
    t.size.height @= 500.0
    everyui.ui.children += t
    (new ByRow(t.list, t.list, 1500.0), () => {
      everyui.ui.children -= t
      t.dispose()
    })
  }

  private val kinds: List[(String, () => (Scrolled, () => Unit))] =
    List("a Transcript" -> (() => transcript()), "a ScrollContainer" -> (() => page()), "a VirtualList" -> (() => rows()))

  // each kind on the window at each wheelSpeed, `test` given what scrolls and the speed
  private def everywhere(test: (Scrolled, Double) => Unit): Unit = kinds.foreach { case (name, make) =>
    List(1.0, 2.0).foreach { speed =>
      withClue(name + " at wheelSpeed " + speed + ": ") {
        Abi.eui_window(0L, 800, 600, 1)
        val (s, gone) = make()
        Abi.eui_test_pump(100.0)
        try {
          ScrollContainer.defaults.wheelSpeed @= speed
          test(s, speed)
        } finally {
          ScrollContainer.defaults.wheelSpeed.reset()
          ScrollContainer.defaults.touchpadSpeed.reset()
          gone()
          Abi.eui_test_pump(30.0)
        }
      }
    }
  }

  "A mouse wheel's click" should {
    "scroll a notch, times wheelSpeed, as KWin hands it: an angle of 120 and 15 pixels from the seat's touchpad" in
      everywhere { (s, speed) =>
        s.start()
        turn(s.target, 120.0, 15.0, seat)
        settle()
        s.moved shouldBe notch * speed +- 0.5
      }
    "scroll a notch, times wheelSpeed, as X11 hands it: its angle alone" in everywhere { (s, speed) =>
      s.start()
      turn(s.target, 120.0, 0.0, 0)
      settle()
      s.moved shouldBe notch * speed +- 0.5
    }
    "scroll a notch, times wheelSpeed, as a high-resolution wheel hands it: eight eighths of 15, each with its pixels" in
      everywhere { (s, speed) =>
        s.start()
        (1 to 8).foreach(_ => turn(s.target, 15.0, 2.0, seat))
        settle()
        s.moved shouldBe notch * speed +- 0.5
      }
    "scroll 180, times wheelSpeed, under KDE's ScrollFactor of 1.5: eight eighths of 22 and 23" in everywhere { (s, speed) =>
      s.start()
      (1 to 8).foreach(i => turn(s.target, if (i % 2 == 1) 22.0 else 23.0, 3.0, seat))
      settle()
      s.moved shouldBe 180.0 * speed +- 0.5
    }
    "scroll 180, times wheelSpeed, under KDE's ScrollFactor of 1.5: one turn of 180" in everywhere { (s, speed) =>
      s.start()
      turn(s.target, 180.0, 22.0, seat)
      settle()
      s.moved shouldBe 180.0 * speed +- 0.5
    }
  }

  "A touchpad's turn" should {
    "go its own pixels one for one, at either wheelSpeed, in a phase from the system as Wayland's finger hands it" in
      everywhere { (s, _) =>
        s.start()
        List(10.0, 7.0, 5.0).foreach { px =>
          turn(s.target, px * 12.0, px, phase | system | seat)
          Abi.eui_test_pump(30.0)
        }
        Abi.eui_test_pump(60.0)
        s.moved shouldBe 22.0 +- 0.5
      }
    "go its own pixels one for one in a phase alone, whatever device it names" in everywhere { (s, _) =>
      s.start()
      List(10.0, 7.0, 5.0).foreach { px =>
        turn(s.target, px * 12.0, px, phase | seat)
        Abi.eui_test_pump(30.0)
      }
      Abi.eui_test_pump(60.0)
      s.moved shouldBe 22.0 +- 0.5
    }
  }
}

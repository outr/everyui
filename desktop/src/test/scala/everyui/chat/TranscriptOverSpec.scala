package everyui.chat

import everyui.component.{Component, ScrollContainer}
import everyui.event.{Flick, Fling, Pointer, PointerKind}
import everyui.focus.Focus
import everyui.perf.Quality
import everyui.{FxSpec, ui}
import javafx.scene.input.{MouseButton, MouseEvent, ScrollEvent}
import reactify.*

/** What a transcript draws over its rows scrolls them: the buttons beside a message, the turn header (EveryUI's own, and
  * an app's that holds it), and "Jump to latest". A wheel turned with the pointer on one went nowhere, and so did a
  * finger's drag that began there. Each turn scrolls the rows once, and is not the page's around them as well. */
class TranscriptOverSpec extends FxSpec {
  private val ada = Participant("u-ada", "Ada")
  private var now = 0.0

  private def talk: Vector[ChatEntry] = (0 until 60).toVector.map(i =>
    ChatEntry.message("m" + i, ada, self = i % 10 == 0, "Message " + i + " of the thread."))

  // (down is a negative delta, as JavaFX sends it, to what is innermost under the pointer, from where it climbs)
  private def wheel(on: Component, down: Double): Unit = fx {
    javafx.event.Event.fireEvent(on.node.fx, new ScrollEvent(ScrollEvent.SCROLL, 0, 0, 0, 0, false, false, false, false,
      false, false, 0, -down, 0, -down, ScrollEvent.HorizontalTextScrollUnits.NONE, 0,
      ScrollEvent.VerticalTextScrollUnits.NONE, 0, 0, null))
  }

  private def mouse(on: Component, kind: javafx.event.EventType[MouseEvent], x: Double, y: Double): Unit =
    javafx.event.Event.fireEvent(on.node.fx, new MouseEvent(kind, x, y, x, y, MouseButton.PRIMARY, 1, false, false,
      false, false, true, false, false, true, false, false, null))

  // a finger down on `on`, `dy` down in eight moves, and lifted once it has stopped
  private def drag(on: Component, dy: Double): Unit = fx {
    val x = on.absoluteLeft + on.size.width() / 2.0
    val y = on.absoluteTop + on.size.height() / 2.0
    mouse(on, MouseEvent.MOUSE_PRESSED, x, y)
    (1 to 8).foreach { i =>
      now += 16.0
      mouse(on, MouseEvent.MOUSE_DRAGGED, x, y + dy * i / 8)
    }
    now += Fling.stopped + 10.0
    mouse(on, MouseEvent.MOUSE_RELEASED, x, y + dy)
  }

  private def onScreen[T](change: Transcript => Unit = _ => ())(test: (Transcript, ScrollContainer) => T): T = {
    val (t, page) = fx {
      Flick.ticks = () => now
      Quality.glides = false
      ui.children.clear()
      val t = new Transcript(Var(talk))
      t.turnHeader @= Some(e => Option.when(e.id.drop(1).toInt % 10 == 0)(TurnHeader(Val("Turn " + e.id))))
      change(t)
      t.size.width @= 700.0
      t.size.height @= 500.0
      // in a page that scrolls itself
      val page = new ScrollContainer
      page.size.width @= 700.0
      page.size.height @= 500.0
      val tall = new everyui.component.Container
      tall.size.width @= 700.0
      tall.size.height @= 2000.0
      tall.children += t
      page.content.children += tall
      ui.children += page
      (t, page)
    }
    (1 to 5).foreach(_ => fx(t.list.refresh()))
    // (among a turn's messages, its start out of sight above: the header shows)
    fx(t.list.scrollTo(24))
    (1 to 5).foreach(_ => fx(t.list.refresh()))
    try test(t, page) finally fx {
      Flick.ticks = () => everyui.render.Platform.ticks()
      Quality.glides = true
      ui.children.clear()
      t.dispose()
      Focus.focused @= None
    }
  }

  // how far a turn of 40 over `on` scrolls the rows, and the page around them
  private def turned(t: Transcript, page: ScrollContainer, on: Component): (Double, Double) = {
    val (before, around) = fx((t.list.offset(), page.offset()))
    wheel(on, 40.0)
    fx((t.list.offset() - before, page.offset() - around))
  }

  private def bar(t: Transcript): MessageActions = {
    fx {
      Pointer.consumed = None
      val i = t.list.indexAt(t.list.offset() + 250.0)
      t.list.event.pointer.heard(t.list.event.pointer.move, PointerKind.Move, t.list.absoluteLeft + 60.0,
        t.list.absoluteTop + t.list.top(i) - t.list.offset() + 10.0)
    }
    eventually(t.actions.exists(_.showing())) shouldBe true
    fx(t.actions.get)
  }

  "A wheel turned over a transcript" should {
    "scroll its rows as far from what is drawn over them as from a row" in onScreen() { (t, page) =>
      val own = fx {
        val was = t.list.offset()
        t.list.event.pointer.heard(t.list.event.pointer.wheel, PointerKind.Wheel, 0.0, 40.0)
        t.list.offset() - was
      }
      own should be > 0.0
      eventually(t.header.visible()) shouldBe true
      fx(t.jump.visible()) shouldBe true
      List(t.jump, t.header, fx(t.header.children().head)).foreach(c => turned(t, page, c) shouldBe (own, 0.0))
      val buttons = bar(t)
      turned(t, page, fx(buttons.actionButtons.head)) shouldBe (own, 0.0)
    }
    "scroll them once from a header of the app's that holds EveryUI's" in onScreen { t =>
      t.parts.turnHeader.render @= (_ => {
        val c = new everyui.component.Container
        c.size.width @= 400.0
        c.size.height @= 60.0
        c.children += t.header
        c
      })
    } { (t, page) =>
      val own = turned(t, page, t.jump)._1
      own should be > 0.0
      eventually(t.header.parent().exists(p => !(p eq t))) shouldBe true
      turned(t, page, t.header) shouldBe (own, 0.0)
    }
  }

  "A finger's drag that begins on what is over the rows" should {
    "scroll them, once" in onScreen() { (t, _) =>
      // (where a row is on the screen: the offset may go further, as rows above are drawn at heights of their own)
      def top: Double = fx(t.list.rowAt(26).get.absoluteTop)
      List[Component](t.jump, t.header).foreach { c =>
        val before = top
        drag(c, 80.0)
        top shouldBe (before + 80.0) +- 0.001
      }
    }
  }
}

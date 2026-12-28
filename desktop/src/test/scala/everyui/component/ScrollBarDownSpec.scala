package everyui.component

import everyui.focus.Focus
import everyui.i18n.Direction
import everyui.layout.VerticalLayout
import everyui.list.VirtualList
import everyui.{FxSpec, ui}
import javafx.scene.input.{MouseButton, MouseEvent}
import reactify.*

/** The thin bar down the side of a scroll that scrolls down, on the JavaFX desktop, which draws none of its own
  * (`ScrollContainer.bar`, `ScrollBar`): made only once it is wanted; shown while the pointer is over a scroll with more
  * than shows, a moment after it scrolls and while it is dragged; a press on its track pages; never part of what
  * scrolls; at the left in a right-to-left language; and clear of the bars of what it holds and what it is in. */
class ScrollBarDownSpec extends FxSpec {
  private def box(width: Double, height: Double): Container = new Container {
    size.width @= width
    size.height @= height
  }

  // a scroll 300 by 200 holding `held`, one under the other
  private def scrolls(held: => Vector[Component]): ScrollContainer = {
    val s = new ScrollContainer {
      size.width @= 300.0
      size.height @= 200.0
      content.layout @= Some(VerticalLayout(0.0))
    }
    s.content.children ++= held
    s
  }

  // `make`'s scroll under `ui` for the test
  private def page[T](make: => ScrollContainer)(test: ScrollContainer => T): T = {
    val s = fx {
      val s = make
      ui.children.clear()
      ui.children += s
      s
    }
    try test(s) finally fx {
      ui.children.clear()
      Focus.focused @= None
      Direction.set(false)
    }
  }

  private def mouse(on: Component, kind: javafx.event.EventType[MouseEvent], x: Double, y: Double): Unit = fx {
    javafx.event.Event.fireEvent(on.node.fx, new MouseEvent(kind, x, y, x, y, MouseButton.PRIMARY, 1, false, false, false,
      false, kind == MouseEvent.MOUSE_PRESSED || kind == MouseEvent.MOUSE_DRAGGED, false, false, false, false, true, null))
  }
  private def enter(s: Component): Unit = mouse(s, MouseEvent.MOUSE_ENTERED, 100.0, 100.0)
  private def leave(s: Component): Unit = mouse(s, MouseEvent.MOUSE_EXITED, 900.0, 700.0)

  // the handle's box in its scroll: left, top, width, height
  private def handle(s: ScrollContainer): Option[(Double, Double, Double, Double)] =
    fx(s.thumbShown.map(t => (t.position.left(), t.position.top(), t.size.width(), t.size.height())))

  "A scroll that scrolls down, on the desktop" should {
    "have no bar made before it is wanted, and one down its right side while the pointer is over it" in
      page(scrolls(Vector(box(300.0, 800.0)))) { s =>
        fx(s.children().size) shouldBe 1
        val reach = fx(s.content.size.height())
        enter(s)
        // 200 of 800 shows: a quarter of the side, 8 in from the right
        handle(s) shouldBe Some((292.0, 0.0, 6.0, 50.0))
        fx(s.trackShown.nonEmpty) shouldBe true
        // over the content, no part of it
        fx(s.content.size.height()) shouldBe reach
        fx(s.content.size.width()) shouldBe 300.0
        fx(s.scrollTo(10000.0))
        fx(s.offset()) shouldBe 600.0
        handle(s).map(_._2) shouldBe Some(150.0)
        leave(s)
        eventually(s.thumbShown.isEmpty && s.trackShown.isEmpty) shouldBe true
      }
    "show it a moment as it scrolls, with the pointer elsewhere" in page(scrolls(Vector(box(300.0, 800.0)))) { s =>
      fx(s.scrollTo(300.0))
      handle(s).map(_._2) shouldBe Some(75.0)
      eventually(s.thumbShown.isEmpty) shouldBe true
    }
    "make one alone where the pointer is said to go and come back as its parts are put in, as Qt says it" in
      page(scrolls(Vector(box(300.0, 800.0)))) { s =>
        fx(s.children.attach { _ =>
          leave(s)
          enter(s)
        })
        enter(s)
        // what it holds, the track and the handle
        fx(s.children().size) shouldBe 3
        fx(s.children().count(_.visible())) shouldBe 3
        leave(s)
        eventually(s.children().count(_.visible()) == 1) shouldBe true
      }
    "scroll as its handle is dragged, and page at a press on the track" in
      page(scrolls(Vector(box(300.0, 800.0)))) { s =>
        enter(s)
        val (thumb, x, y) = fx {
          val t = s.thumbShown.get
          (t, t.absoluteLeft + 3.0, t.absoluteTop + 10.0)
        }
        mouse(thumb, MouseEvent.MOUSE_PRESSED, x, y)
        mouse(thumb, MouseEvent.MOUSE_DRAGGED, x, y + 30.0)
        mouse(thumb, MouseEvent.MOUSE_DRAGGED, x, y + 75.0)
        // half its run of 150: half the way
        fx(s.offset()) shouldBe 300.0 +- 0.5
        mouse(thumb, MouseEvent.MOUSE_RELEASED, x, y + 75.0)
        val (track, below, above) = fx {
          val k = s.trackShown.get
          (k, k.absoluteTop + 190.0, k.absoluteTop + 5.0)
        }
        mouse(track, MouseEvent.MOUSE_PRESSED, x, below)
        mouse(track, MouseEvent.MOUSE_RELEASED, x, below)
        fx(s.offset()) shouldBe 500.0 +- 0.5
        mouse(track, MouseEvent.MOUSE_PRESSED, x, above)
        mouse(track, MouseEvent.MOUSE_RELEASED, x, above)
        fx(s.offset()) shouldBe 300.0 +- 0.5
      }
    "have none where all of it shows, nor with `bar` off, and one once it holds more than shows" in
      page(scrolls(Vector(box(300.0, 200.0)))) { s =>
        enter(s)
        fx(s.children().size) shouldBe 1
        fx(s.bar @= false)
        fx(s.content.children += box(300.0, 600.0))
        fx(s.scrollTo(100.0))
        fx(s.children().size) shouldBe 1
        fx(s.bar @= true)
        handle(s) shouldBe Some((292.0, 25.0, 6.0, 50.0))
        // and gone again as what it holds shortens to what shows
        fx(s.content.children @= Vector(box(300.0, 200.0)))
        eventually(s.thumbShown.isEmpty) shouldBe true
      }
    "have it at the left in a right-to-left language" in page {
      Direction.set(true)
      scrolls(Vector(box(300.0, 800.0)))
    } { s =>
      enter(s)
      handle(s).map(_._1) shouldBe Some(2.0)
      fx(s.trackShown.get.position.left()) shouldBe 0.0
    }
  }

  "The bar of a scroll that holds others" should {
    "stand clear of a scroll as wide as it, which shows its own at the edge" in {
      var inner: ScrollContainer = null
      page {
        inner = scrolls(Vector(box(300.0, 500.0)))
        scrolls(Vector(inner, box(300.0, 600.0)))
      } { s =>
        enter(s)
        enter(inner)
        handle(inner).map(_._1) shouldBe Some(292.0)
        handle(s).map(_._1) shouldBe Some(282.0)
        fx(s.trackShown.get.position.left()) shouldBe 280.0
      }
    }
    "stay at its edge beside a narrower scroll, or one with all of it showing" in {
      page {
        val narrow = scrolls(Vector(box(280.0, 500.0)))
        narrow.size.width @= 280.0
        scrolls(Vector(narrow, scrolls(Vector(box(300.0, 100.0))), box(300.0, 600.0)))
      } { s =>
        enter(s)
        handle(s).map(_._1) shouldBe Some(292.0)
      }
    }
    "have none of its own where a list fills it, and stand clear of the list's where there is more below" in {
      var list: VirtualList[String] = null
      page {
        list = VirtualList.text(Var((1 to 100).toVector.map("Row " + _)), (w: String) => w, (w: String) => w)
        list.size.width @= 300.0
        list.size.height @= 200.0
        scrolls(Vector(list))
      } { s =>
        eventually(list.barDown) shouldBe true
        enter(s)
        fx(s.children().size) shouldBe 1
        fx(s.content.children += box(300.0, 600.0))
        handle(s).map(_._1) shouldBe Some(282.0)
      }
    }
    "stand clear of a box of lines as wide as it" in page {
      val field = new InputView(multiline = true)
      field.size.width @= 300.0
      field.size.height @= 80.0
      scrolls(Vector(field, box(300.0, 600.0)))
    } { s =>
      enter(s)
      handle(s).map(_._1) shouldBe Some(282.0)
    }
    "leave the corner to itself: a rail as wide as it stops short of its bar" in {
      var rail: ScrollContainer = null
      page {
        rail = new ScrollContainer(horizontal = true)
        rail.size.width @= 300.0
        rail.size.height @= 60.0
        rail.content.children += box(900.0, 60.0)
        scrolls(Vector(rail, box(300.0, 600.0)))
      } { s =>
        enter(s)
        enter(rail)
        handle(s).map(_._1) shouldBe Some(292.0)
        fx(rail.scrollTo(600.0))
        // the rail's end is where the page's track begins
        val end = handle(rail).map(h => h._1 + h._3)
        end shouldBe Some(290.0)
      }
    }
  }
}

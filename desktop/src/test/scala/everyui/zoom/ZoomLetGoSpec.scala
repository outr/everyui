package everyui.zoom

import everyui.component.{Component, Container}
import everyui.focus.Focus
import everyui.layout.LayoutPass
import everyui.{Color, FxSpec, ui}

/** What a canvas shows and takes apart (past `keep`) as the view moves while its items' components are being placed:
  * a container tells a child its parent only once its change of children is placed, so what a component does as it
  * is told (here, moving the view) runs inside the canvas's own pass. That inner pass was undone by the outer one's
  * end, which put back what it had worked out before the move: the item left behind stayed shown, made, off the view.
  * And what is taken apart is decided by what the canvas shows, never by whether a component has a parent yet, which
  * lags in such a change (VirtualList's rows joined their list twice by it, 8af089ec). */
class ZoomLetGoSpec extends FxSpec {
  private def canvas(): ZoomCanvas = fx {
    val c = new ZoomCanvas
    c.autoFit @= false
    c.overscan @= 0.0
    c.keep @= 0
    c.size.width @= 400.0
    c.size.height @= 300.0
    c.items @= items()
    c
  }

  private def items(): Vector[ZoomItem] = Vector(
    ZoomItem("a", 10.0, 10.0, 50.0, 50.0, () => new Container { backgroundColor @= Color.Gray }),
    ZoomItem("b", 2000.0, 2000.0, 50.0, 50.0, () => new Container { backgroundColor @= Color.Gray }))

  private def onScreen[T](c: Component)(test: => T): T = {
    fx(ui.children += c)
    try test finally fx {
      ui.children -= c
      c.dispose()
      Focus.focused @= None
    }
  }

  "A zoom canvas's components" should {
    "leave the view, and be taken apart, where the view moves as one of them is told its place" in {
      val c = canvas()
      onScreen(c) {
        // b's component, as it is told its place among the canvas's items (that change being placed), moves the view
        // back to a: b leaves the view at once, inside the pass that put it in
        var moved = false
        var made: Option[Component] = None
        val items2 = items().map(i => if (i.key != "b") i else i.copy(make = () => {
          val b = new Container { backgroundColor @= Color.Gray }
          b.parent.attach(p => if (p.nonEmpty && !moved) {
            moved = true
            c.view @= everyui.zoom.ZoomView(0.0, 0.0, 1.0)
          })
          made = Some(b)
          b
        }))
        fx(c.items @= items2)
        fx(c.view @= everyui.zoom.ZoomView(1990.0, 1990.0, 1.0))
        moved shouldBe true
        fx(c.componentAt("b")) shouldBe None
        fx(c.componentAt("a")).nonEmpty shouldBe true
        // b taken apart and a alone made, where b stayed shown off the view
        fx(made.get.takenApart) shouldBe true
        fx(made.get.parent()) shouldBe None
        fx(c.made) shouldBe 1
      }
    }

    "never be taken apart while they show, put in, taken out and put back while such a change waits" in {
      val c = canvas()
      onScreen(c) {
        val shown = fx {
          LayoutPass.batch {
            c.view @= everyui.zoom.ZoomView(1990.0, 1990.0, 1.0)
            c.view @= everyui.zoom.ZoomView(0.0, 0.0, 1.0)
            c.items @= items()
            c.view @= everyui.zoom.ZoomView(1.0, 0.0, 1.0)
          }
          c.componentAt("a")
        }
        shown.nonEmpty shouldBe true
        fx(shown.get.takenApart) shouldBe false
        fx(shown.get.parent().nonEmpty) shouldBe true
        fx(c.made) shouldBe 1
        // and taken apart once it leaves after all
        fx(c.view @= everyui.zoom.ZoomView(1990.0, 1990.0, 1.0))
        fx(shown.get.takenApart) shouldBe true
        fx(c.made) shouldBe 1
      }
    }
  }
}

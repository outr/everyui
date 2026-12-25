package everyui.component

import everyui.focus.Focus
import everyui.image.{Image, ImageBudget}
import everyui.layout.{LayoutPass, VerticalLayout}
import everyui.perf.Quality
import everyui.{FxSpec, ui}
import reactify.*

/** What the app says of a child's `visible` holds in a scroll, which leaves undrawn what is out of its view by a flag of
  * its own: whichever changes first, a child is drawn only where the app has it shown and the scroll has it in view, and
  * one out of view counts as not on the screen while it keeps its room. */
class ScrollVisibleSpec extends FxSpec {
  // forty rows of 50 in a view of 200: at the top the first six are drawn, at `far` those about the thirtieth
  private val far = 1400.0

  private def row(): Container = new Container {
    size.width @= 300.0
    size.height @= 50.0
    focusable @= true
  }

  private def scrolling[T](rows: => Vector[Container])(test: (ScrollContainer, Vector[Container]) => T): T = {
    val (scroll, made) = fx {
      Quality.forget()
      val made = rows
      val scroll = new ScrollContainer {
        size.width @= 300.0
        size.height @= 200.0
        content.layout @= Some(VerticalLayout(0.0))
      }
      scroll.content.children @= made
      ui.children.clear()
      ui.children += scroll
      LayoutPass.settle()
      (scroll, made)
    }
    try test(scroll, made) finally fx {
      Focus.focused @= None
      ui.children.clear()
      scroll.dispose()
    }
  }

  private def forty: Vector[Container] = Vector.fill(40)(row())

  private def to(scroll: ScrollContainer, at: Double): Unit = fx {
    scroll.scrollTo(at)
    LayoutPass.settle()
  }

  // drawn: as the shared layer has it, and as the platform's node does
  private def drawn(c: Component): Boolean = fx {
    c.node.fx.isVisible shouldBe c.notHidden
    c.notHidden
  }

  "A child of a scroll" should {
    "stay hidden where the app hid it, scrolled out of view and into it" in scrolling(forty) { (scroll, rows) =>
      fx(rows(1).visible @= false)
      fx(rows(30).visible @= false)
      drawn(rows(1)) shouldBe false
      to(scroll, far)
      drawn(rows(30)) shouldBe false
      drawn(rows(31)) shouldBe true
      to(scroll, 0.0)
      drawn(rows(1)) shouldBe false
      drawn(rows(2)) shouldBe true
      fx(rows(1).visible()) shouldBe false
      fx(rows(1).visible @= true)
      drawn(rows(1)) shouldBe true
    }
    "stay hidden where the app hid it before it was put in" in scrolling {
      val rows = forty
      rows(1).visible @= false
      rows
    } { (scroll, rows) =>
      drawn(rows(1)) shouldBe false
      to(scroll, far)
      to(scroll, 0.0)
      drawn(rows(1)) shouldBe false
    }
    "go on following what its `visible` is bound to, in view and out of it" in {
      val shown = Var(true)
      scrolling {
        val rows = forty
        rows(1).visible := shown()
        rows
      } { (scroll, rows) =>
        drawn(rows(1)) shouldBe true
        fx(shown @= false)
        drawn(rows(1)) shouldBe false
        fx(shown @= true)
        drawn(rows(1)) shouldBe true
        to(scroll, far)
        drawn(rows(1)) shouldBe false
        fx(rows(1).visible()) shouldBe true
        // changed out of view, both ways
        fx(shown @= false)
        fx(shown @= true)
        drawn(rows(1)) shouldBe false
        fx(shown @= false)
        to(scroll, 0.0)
        drawn(rows(1)) shouldBe false
        fx(shown @= true)
        drawn(rows(1)) shouldBe true
      }
    }
    "be drawn once in view where the app showed it out of view" in scrolling(forty) { (scroll, rows) =>
      fx(rows(30).visible @= false)
      fx(rows(30).visible @= true)
      drawn(rows(30)) shouldBe false
      to(scroll, far)
      drawn(rows(30)) shouldBe true
    }
    "be drawn where it is put next, taken out while out of view" in scrolling(forty) { (scroll, rows) =>
      fx(rows(31).visible @= false)
      val holder = fx(new Container)
      fx {
        ui.children += holder
        scroll.content.children @= rows.take(30)
        holder.children ++= List(rows(30), rows(31))
      }
      drawn(rows(30)) shouldBe true
      // but for what the app hid
      drawn(rows(31)) shouldBe false
      fx(rows(31).visible @= true)
      drawn(rows(31)) shouldBe true
      // moved straight from the one to the other
      fx(holder.children += rows(29))
      drawn(rows(29)) shouldBe true
      fx(holder.dispose())
    }
    "keep its room out of view, collapsing or not, and give it up only as the app hides it" in scrolling {
      val rows = forty
      rows.foreach(_.collapses @= true)
      rows
    } { (scroll, rows) =>
      fx(scroll.content.size.height()) shouldBe 2000.0
      fx(rows(39).position.top()) shouldBe 1950.0
      to(scroll, far)
      drawn(rows(1)) shouldBe false
      fx(scroll.content.size.height()) shouldBe 2000.0
      fx(rows(39).position.top()) shouldBe 1950.0
      fx {
        rows(1).visible @= false
        LayoutPass.settle()
      }
      fx(scroll.content.size.height()) shouldBe 1950.0
      fx {
        rows(1).visible @= true
        LayoutPass.settle()
      }
      fx(scroll.content.size.height()) shouldBe 2000.0
    }
  }

  "A child out of its scroll's view" should {
    "not be on the screen, nor active" in scrolling(forty) { (scroll, rows) =>
      var told: List[Boolean] = Nil
      val on = fx(new OnScreen(rows(1), b => told = told :+ b))
      fx(on()) shouldBe true
      fx(rows(1).isActive()) shouldBe true
      to(scroll, far)
      fx(on()) shouldBe false
      fx(rows(1).isActive()) shouldBe false
      // hidden and shown by the app meanwhile: no nearer the screen
      fx(rows(1).visible @= false)
      fx(rows(1).visible @= true)
      fx(rows(1).isActive()) shouldBe false
      to(scroll, 0.0)
      fx(on()) shouldBe true
      fx(rows(1).isActive()) shouldBe true
      fx(told) shouldBe List(false, true)
      fx(on.stop())
    }
    "still be reached by the focus, but not where the app hid it" in scrolling(forty) { (_, rows) =>
      fx(rows(30).visible @= false)
      fx(Focus.navigable(rows(31))) shouldBe true
      fx(Focus.navigable(rows(30))) shouldBe false
      fx(rows(2).visible @= false)
      fx(Focus.navigable(rows(1))) shouldBe true
      fx(Focus.navigable(rows(2))) shouldBe false
    }
    "let its pictures go until it is drawn, by the scroll and the app alike" in {
      try {
        fx(ImageBudget.megabytes @= 0.0)
        val picture = fx(new ImageView)
        scrolling {
          picture.sizedByPicture @= false
          picture.size.width @= 40.0
          picture.size.height @= 40.0
          picture.image @= new Image("/images/row-1.png", 40.0, 40.0)
          val rows = forty
          rows(1).children += picture
          rows
        } { (scroll, rows) =>
          eventually(picture.drawnSource.nonEmpty) shouldBe true
          to(scroll, far)
          fx(picture.drawnSource) shouldBe ""
          to(scroll, 0.0)
          eventually(picture.drawnSource.nonEmpty) shouldBe true
          fx(rows(1).visible @= false)
          fx(picture.drawnSource) shouldBe ""
          to(scroll, far)
          to(scroll, 0.0)
          fx(picture.drawnSource) shouldBe ""
          fx(rows(1).visible @= true)
          eventually(picture.drawnSource.nonEmpty) shouldBe true
        }
      }
      finally fx(ImageBudget.megabytes @= ImageBudget.byDevice())
    }
  }
}

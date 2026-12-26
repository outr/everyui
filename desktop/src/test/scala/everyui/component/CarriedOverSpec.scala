package everyui.component

import everyui.{FxSpec, ui}

/** A view carried over from a row taken apart to the one made in its place (`CarriedOver`). */
class CarriedOverSpec extends FxSpec {
  // a row with the view for `key` two containers down
  private def row(key: String, again: Container => Unit = _ => ()): (Container, Container) = {
    val outer = new Container
    val inner = new Container
    val view = CarriedOver(key, again)(new Container)
    inner.children += view
    outer.children += inner
    ui.children += outer
    (outer, view)
  }
  private def away(row: Container): Unit = {
    ui.children -= row
    row.dispose()
  }

  "A view carried over" should {
    "be the same in the row made after its own was taken apart, and live on in it" in {
      val (first, view) = fx(row("a"))
      var asked = 0
      val (second, same) = fx {
        away(first)
        row("a", _ => asked += 1)
      }
      (same eq view) shouldBe true
      asked shouldBe 1
      // longer than it is kept for: it is in a row again
      Thread.sleep((CarriedOver.moment * 1000).toLong + 300)
      fx(view.takenApart) shouldBe false
      fx(first.takenApart) shouldBe true
      fx(away(second))
      eventually(view.takenApart) shouldBe true
    }
    "go to a row made before its own is taken apart" in {
      val (first, view) = fx(row("b"))
      val (second, same) = fx(row("b"))
      (same eq view) shouldBe true
      fx(away(first))
      fx(view.takenApart) shouldBe false
      fx(view.parent().nonEmpty) shouldBe true
      fx(away(second))
      eventually(view.takenApart) shouldBe true
    }
    "be taken apart where nothing asks for it, and made anew for its key after" in {
      val alive = fx(CarriedOver.alive)
      val (first, view) = fx(row("c"))
      fx(away(first))
      fx(view.takenApart) shouldBe false
      eventually(view.takenApart) shouldBe true
      fx(CarriedOver.alive) shouldBe alive
      val (second, other) = fx(row("c"))
      (other eq view) shouldBe false
      fx(away(second))
      eventually(other.takenApart) shouldBe true
    }
    "be kept from a screen taken apart a slice at a time" in {
      val (first, view) = fx(row("d"))
      fx {
        ui.children -= first
        Component.disposeGradually(List(first))
      }
      eventually(first.takenApart) shouldBe true
      val (second, same) = fx(row("d"))
      (same eq view) shouldBe true
      fx(away(second))
      eventually(view.takenApart) shouldBe true
    }
  }
}

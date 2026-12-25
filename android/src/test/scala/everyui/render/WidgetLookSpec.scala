package everyui.render

import everyui.widget.WidgetSize
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** The looks a placed widget is drawn in: one a size class, and two for a cell, upright and on its side. */
class WidgetLookSpec extends AnyWordSpec with Matchers {
  "a cell" should {
    "have a look of its own wider than high, kept beside the other" in {
      val upright = WidgetLook.of(WidgetSize.Cell, 82.0, 100.0)
      val aside = WidgetLook.of(WidgetSize.Cell, 127.0, 51.0)
      upright should not be aside
      upright.name should not be aside.name
      Seq(upright, aside).map(_.size).distinct shouldBe Seq(WidgetSize.Cell)
    }
  }

  "any other size" should {
    "have one look, kept under the name it always was" in {
      Seq(WidgetSize.Compact, WidgetSize.Medium, WidgetSize.Large).foreach { size =>
        WidgetLook.of(size, 300.0, 100.0) shouldBe WidgetLook.of(size, 100.0, 300.0)
        WidgetLook.of(size, 300.0, 100.0).name shouldBe size.toString
      }
    }
  }
}

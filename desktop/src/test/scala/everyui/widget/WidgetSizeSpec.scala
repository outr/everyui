package everyui.widget

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** A widget's size class from the size its launcher gives it, and as a kind that draws only some sizes has it. */
class WidgetSizeSpec extends AnyWordSpec with Matchers {
  "A widget's size" should {
    "be compact while narrow, medium wide and short, and large wide and tall" in {
      WidgetSize.of(110.0, 110.0) shouldBe WidgetSize.Compact
      WidgetSize.of(140.0, 400.0) shouldBe WidgetSize.Compact
      WidgetSize.of(0.0, 0.0) shouldBe WidgetSize.Compact
      WidgetSize.of(250.0, 110.0) shouldBe WidgetSize.Medium
      WidgetSize.of(200.0, 199.0) shouldBe WidgetSize.Medium
      WidgetSize.of(250.0, 250.0) shouldBe WidgetSize.Large
      WidgetSize.of(200.0, 200.0) shouldBe WidgetSize.Large
    }
    "be the largest a kind draws that is not larger, or its smallest" in {
      val all = Set(WidgetSize.Compact, WidgetSize.Medium, WidgetSize.Large)
      WidgetSize.within(WidgetSize.Medium, all) shouldBe WidgetSize.Medium
      WidgetSize.within(WidgetSize.Medium, Set.empty) shouldBe WidgetSize.Medium
      WidgetSize.within(WidgetSize.Large, Set(WidgetSize.Compact, WidgetSize.Medium)) shouldBe WidgetSize.Medium
      WidgetSize.within(WidgetSize.Large, Set(WidgetSize.Compact)) shouldBe WidgetSize.Compact
      WidgetSize.within(WidgetSize.Compact, Set(WidgetSize.Medium, WidgetSize.Large)) shouldBe WidgetSize.Medium
      WidgetSize.within(WidgetSize.Medium, Set(WidgetSize.Large)) shouldBe WidgetSize.Large
    }
  }

  "A widget of one cell" should {
    "be one as launchers' cells are, upright and on its side" in {
      WidgetSize.of(57.0, 102.0) shouldBe WidgetSize.Cell
      WidgetSize.of(80.0, 96.0) shouldBe WidgetSize.Cell
      WidgetSize.of(127.0, 51.0) shouldBe WidgetSize.Cell
      WidgetSize.of(109.0, 129.0) shouldBe WidgetSize.Cell
    }
    "be compact at two cells either way, and where the launcher has not said" in {
      WidgetSize.of(80.0, 210.0) shouldBe WidgetSize.Compact
      WidgetSize.of(160.0, 96.0) shouldBe WidgetSize.Compact
      WidgetSize.of(110.0, 110.0) shouldBe WidgetSize.Compact
      WidgetSize.of(0.0, 0.0) shouldBe WidgetSize.Compact
    }
    "be drawn as before by a kind that does not list it" in {
      WidgetSize.within(WidgetSize.Cell, Set(WidgetSize.Compact, WidgetSize.Medium, WidgetSize.Large)) shouldBe
        WidgetSize.Compact
      WidgetSize.within(WidgetSize.Cell, Set(WidgetSize.Medium, WidgetSize.Large)) shouldBe WidgetSize.Medium
      WidgetSize.within(WidgetSize.Cell, Set.empty) shouldBe WidgetSize.Compact
    }
    "be every size of a kind that lists it alone" in {
      WidgetSize.values.toList.map(s => WidgetSize.within(s, Set(WidgetSize.Cell))).distinct shouldBe
        List(WidgetSize.Cell)
      WidgetSize.within(WidgetSize.Large, Set(WidgetSize.Cell, WidgetSize.Compact)) shouldBe WidgetSize.Compact
    }
    "have a margin of its own, the others' as it was" in {
      WidgetRequest.marginOf(WidgetSize.Cell) shouldBe 4.0
      List(WidgetSize.Compact, WidgetSize.Medium, WidgetSize.Large).map(WidgetRequest.marginOf).distinct shouldBe
        List(12.0)
    }
  }
}

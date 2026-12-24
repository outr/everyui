package everyui.widget

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** Where the parts of a column with least heights begin (`WidgetStep`): a heading of 44 dp, and rows of 62 with a line of 1
  * over each, in whole pixels on every density a phone has. */
class WidgetStepSpec extends AnyWordSpec with Matchers {
  private val heading = WidgetNode.Heightened(44.0, WidgetNode.Text("Email", WidgetText.Title))
  private def row(n: Int): WidgetNode = WidgetNode.Heightened(61.0, WidgetNode.Text("Row " + n.toString))
  private val rows = (0 until 8).toVector.map(row)
  private val densities = List(1.0, 1.5, 2.0, 2.5, 2.625, 2.75, 3.0, 3.375, 3.5, 4.0)

  // the pixels a line takes, as Android rounds a layout's dp
  private def line(density: Double): Int = math.max(1, math.round(density).toInt)

  "A row's line" should {
    "be where its dp say, within a pixel, however many are above it" in {
      densities.foreach { density =>
        val parts = heading +: rows.flatMap(r => Vector(WidgetNode.Divider, r))
        val steps = WidgetStep.of(parts, 0.0, density)
        // each part's top, in pixels
        val tops = parts.zip(steps).scanLeft(0) { case (top, (part, step)) =>
          top + (if (part == WidgetNode.Divider) line(density) else step.least)
        }
        rows.indices.foreach(i => withClue(density.toString + ", line " + i.toString)(
          tops(1 + 2 * i).toDouble shouldBe (44.0 + 62.0 * i) * density +- 0.5))
      }
    }
    "be there too where a row and its line are one part, which move as one" in {
      densities.foreach { density =>
        val parts = heading +: rows.map(r => WidgetNode.Column(Vector(WidgetNode.Divider, r), 0.0))
        val steps = WidgetStep.of(parts, 0.0, density)
        var top = steps.head.least
        rows.indices.foreach { i =>
          withClue(density.toString + ", line " + i.toString)(
            top.toDouble shouldBe (44.0 + 62.0 * i) * density +- 0.5)
          top += line(density) + WidgetStep.of(Vector(WidgetNode.Divider, rows(i)), 0.0, density, steps(i + 1).off)(1).least
        }
      }
    }
  }

  "The reckoning" should {
    "count the gaps, each as it is drawn" in {
      // 4 dp at 3.375 are 13.5 pixels, drawn as 14: the row after gives the half back
      WidgetStep.of(Vector(row(0), row(1)), 5.0, 3.375).map(_.least) shouldBe Vector(206, 205)
      WidgetStep.of(Vector(row(0), row(1)), 1.0, 3.375).map(_.least) shouldBe Vector(206, 206)
    }
    "begin again below a part as high as its words" in {
      WidgetStep.of(Vector(row(0), WidgetNode.Text("a"), row(1)), 0.0, 2.625) shouldBe
        Vector(WidgetStep(160, 0.0), WidgetStep(0, 0.125), WidgetStep(160, 0.0))
    }
  }

  "A least height" should {
    "be the most of those around a part, and none where it is no number" in {
      WidgetStep.tall(WidgetNode.Heightened(10.0, WidgetNode.Scaled(1.2, WidgetNode.Heightened(20.0, WidgetNode.Spacer)))) shouldBe 20.0
      WidgetStep.tall(WidgetNode.Heightened(Double.NaN, WidgetNode.Spacer)) shouldBe 0.0
      WidgetStep.tall(WidgetNode.Heightened(-4.0, WidgetNode.Spacer)) shouldBe 0.0
      WidgetStep.tall(WidgetNode.Divider) shouldBe 0.0
    }
  }

  "A line in a row" should {
    "be nothing" in {
      WidgetNode.beside(Vector(WidgetNode.Divider, row(0), WidgetNode.Scaled(1.2, WidgetNode.Divider))) shouldBe Vector(row(0))
    }
  }
}

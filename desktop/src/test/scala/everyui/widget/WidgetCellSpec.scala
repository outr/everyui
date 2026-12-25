package everyui.widget

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** What a widget of one cell shows: a round picture as large as fits, its label where there is room for both, and the
  * whole of it one press. */
class WidgetCellSpec extends AnyWordSpec with Matchers {
  private val face = WidgetPicture.Url("https://example.com/ada.png")

  private def asked(width: Double, height: Double, textScale: Double = 1.0): WidgetRequest =
    WidgetRequest(7, "chat", WidgetSize.Cell, Set("ada"), countsOnly = false, dark = false, width, height,
      textScale = textScale)

  private def drawn(request: WidgetRequest, label: String = "Ada"): WidgetNode =
    WidgetCell(request, face, "/chat/new/ada", label)

  // the parts a cell shows, out of the rows that hold each in the middle
  private def parts(node: WidgetNode): Vector[WidgetNode] = node match {
    case WidgetNode.Column(rows, _, _, _) => rows.collect { case WidgetNode.Row(inner, _, _, _, _) => inner }.flatten
      .filter(_ != WidgetNode.Spacer)
    case other => fail("no column: " + other)
  }

  "A cell" should {
    "be one press that opens the app at its path" in {
      drawn(asked(65.0, 80.0)) match {
        case WidgetNode.Column(rows, _, tap, ground) =>
          tap shouldBe Some(WidgetTap.Open("/chat/new/ada"))
          ground shouldBe None
          rows.head shouldBe WidgetNode.Spacer
          rows.last shouldBe WidgetNode.Spacer
        case other => fail("no column: " + other)
      }
    }
    "have its label on one line under the picture where there is room for both" in {
      parts(drawn(asked(65.0, 100.0))) shouldBe Vector(WidgetNode.Picture(WidgetPicture.Round(face), 65.0),
        WidgetNode.Text("Ada", WidgetText.Caption, WidgetColour.Text))
    }
    "leave the label out where the picture would be too small, the picture named by it" in {
      parts(drawn(asked(119.0, 43.0))) shouldBe Vector(WidgetNode.Picture(WidgetPicture.Round(face), 43.0, "Ada"))
      parts(drawn(asked(65.0, 100.0), " ")) shouldBe Vector(WidgetNode.Picture(WidgetPicture.Round(face), 65.0))
    }
    "allow for a larger text size" in {
      WidgetCell.labelled(asked(65.0, 60.0)) shouldBe true
      WidgetCell.labelled(asked(65.0, 60.0, textScale = 2.0)) shouldBe false
    }
    "draw a small picture alone where the launcher has not said its room" in {
      parts(drawn(asked(0.0, 0.0))) shouldBe
        Vector(WidgetNode.Picture(WidgetPicture.Round(face), WidgetCell.leastPicture, "Ada"))
    }
    "be no larger than its most, and round once" in {
      parts(WidgetCell(asked(300.0, 300.0), WidgetPicture.Round(face), "/")) shouldBe
        Vector(WidgetNode.Picture(WidgetPicture.Round(face), WidgetCell.mostPicture))
    }
  }
}

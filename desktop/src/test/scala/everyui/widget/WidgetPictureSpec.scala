package everyui.widget

import everyui.Color
import everyui.access.Access
import everyui.font.MaterialIcon
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** A widget's picture given whole and had back; what is within a round one; and the addresses a tree's pictures are
  * fetched from, which say which are still kept on the device. */
class WidgetPictureSpec extends AnyWordSpec with Matchers {
  private val ada = WidgetPicture.Url("https://example.com/ada.png")
  private val grace = WidgetPicture.Url("https://example.com/grace.png")

  "A picture given whole" should {
    "have its bytes back, at any length, and be the same as another of them" in {
      List(1, 2, 3, 4, 257).foreach { n =>
        val bytes = Array.tabulate[Byte](n)(i => (255 - i).toByte)
        WidgetPicture.of(bytes) match {
          case data: WidgetPicture.Data => WidgetPicture.bytes(data).map(_.toList) shouldBe Some(bytes.toList)
          case other => fail("not given whole: " + other)
        }
        WidgetPicture.of(bytes) shouldBe WidgetPicture.of(bytes.clone())
      }
    }
    "have none where there are none" in {
      WidgetPicture.bytes(new WidgetPicture.Data("")) shouldBe None
    }
  }

  "A round picture" should {
    "be the picture in it, however many times it is made round" in {
      WidgetPicture.core(ada) shouldBe ada
      WidgetPicture.core(WidgetPicture.Round(WidgetPicture.Round(ada))) shouldBe ada
    }
  }

  "A letter" should {
    "be the name's first, and a question mark where there is no name" in {
      WidgetPicture.initial(new WidgetPicture.Letter("zoë", Color.White)) shouldBe "Z"
      WidgetPicture.initial(new WidgetPicture.Letter(" ", Color.White)) shouldBe "?"
    }
    "be white or black, whichever reads on its colour, unless it is given one" in {
      List("ffffff", "ffeb3b", "0ea5e9", "db2777", "121212").map(Color.fromHex).foreach { colour =>
        val ink = WidgetPicture.ink(new WidgetPicture.Letter("Ada", colour))
        List(Color.White, Color.Black) should contain (ink)
        withClue(colour.toHex)(Access.contrast(ink, colour) should be >= 4.5)
      }
      WidgetPicture.ink(new WidgetPicture.Letter("Ada", Color.White, Some(Color.Red))) shouldBe Color.Red
    }
  }

  "A tree's addresses" should {
    "be those of every picture in it, wherever it is" in {
      val tree = WidgetNode.Column(Vector(
        WidgetNode.Scaled(1.2, WidgetNode.Shadowed(WidgetNode.Row(Vector(
          WidgetNode.Picture(WidgetPicture.Round(ada), 24.0))))),
        WidgetNode.Picture(WidgetPicture.Letter("https://example.com/name.png", Color.White), 24.0),
        WidgetNode.Items(Vector(WidgetNode.Heightened(40.0, WidgetNode.Picture(grace, 24.0))), "None"),
        WidgetNode.Picture(WidgetPicture.Asset("images/icon.png"), 24.0),
        WidgetNode.Picture(WidgetPicture.Disc(MaterialIcon.Mail, Color.White), 24.0),
        WidgetNode.Text("https://example.com/words.png")))
      WidgetPicture.addresses(tree) shouldBe Set("https://example.com/ada.png", "https://example.com/grace.png")
    }
  }
}

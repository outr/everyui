package everyui.widget

import everyui.Color
import everyui.font.MaterialIcon
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** A widget's tree and its setup kept as text and read back as they went in, whatever words they hold; text that is
  * not one read as None, which draws as nothing kept. */
class WidgetCodecSpec extends AnyWordSpec with Matchers {
  private val tree: WidgetNode = WidgetNode.Column(Vector(
    WidgetNode.Row(Vector(
      WidgetNode.Picture(WidgetPicture.Icon(MaterialIcon.Mail), 24.0, "Mail"),
      WidgetNode.Text("Inbox", WidgetText.Title),
      WidgetNode.Text("12", WidgetText.Count, WidgetColour.Accent, label = "12 unread"),
      WidgetNode.Spacer,
      WidgetNode.Button("Refresh", Some(MaterialIcon.Refresh),
        WidgetTap.Action("refresh", Map("all" -> "1", "b" -> "")))),
      gap = 6.5, tap = Some(WidgetTap.Open("/inbox"))),
    WidgetNode.Items(Vector(
      WidgetNode.Row(Vector(WidgetNode.Text("Ada: 3:1; ratio", lines = 2),
        WidgetNode.Picture(WidgetPicture.Url("https://example.com/a.png?x=1;y=2"), 32.0))),
      WidgetNode.Picture(WidgetPicture.Asset("images/icon.png"), 16.0),
      WidgetNode.Button("Open", None, WidgetTap.Open(""))), "No mail: none at all"),
    WidgetNode.Text("", WidgetText.Caption, WidgetColour.Danger, lines = 0)), gap = 0.0)

  "A widget's tree" should {
    "read back as it was kept" in {
      WidgetCodec.decode(WidgetCodec.encode(tree)) shouldBe Some(tree)
    }
    "keep how a row's parts stand, and a row kept before they could stand otherwise as it was" in {
      val top = WidgetNode.Row(Vector(WidgetNode.Text("Ada")), tap = Some(WidgetTap.Open("/")),
        ground = Some(WidgetGround()), align = WidgetAlign.Top)
      val within = WidgetNode.Column(Vector(top, top.copy(ground = None), WidgetNode.Spacer))
      WidgetCodec.decode(WidgetCodec.encode(within)) shouldBe Some(within)
      val plain = "w1|r1;t3:Ada0;0;1;0:8.0;0"
      WidgetCodec.decode(plain).map { case r: WidgetNode.Row => r.align; case other => fail("no row: " + other) } shouldBe
        Some(WidgetAlign.Centre)
      WidgetCodec.decode(plain).map(WidgetCodec.encode) shouldBe Some(plain)
      WidgetCodec.decode("w1|y1;s") shouldBe None
      WidgetCodec.decode("w1|y9;r0;8.0;0") shouldBe None
    }
    "keep an icon on a circle of its own colour" in {
      val disc = WidgetNode.Picture(WidgetPicture.Disc(MaterialIcon.Mail, Color.fromHex("0ea5e980")), 28.0, "Mail")
      WidgetCodec.decode(WidgetCodec.encode(disc)) shouldBe Some(disc)
    }
    "keep a picture given whole, and one cut to a circle, whatever it is" in {
      val bytes = Array.tabulate[Byte](300)(i => (i * 7).toByte)
      val whole = WidgetPicture.of(bytes)
      val pictures = Vector(whole, WidgetPicture.Round(whole), WidgetPicture.Round(WidgetPicture.Url("https://a.io/x.png")),
        WidgetPicture.Round(WidgetPicture.Icon(MaterialIcon.Mail)), WidgetPicture.Round(WidgetPicture.Asset("a.png")),
        WidgetPicture.Round(WidgetPicture.Round(WidgetPicture.Disc(MaterialIcon.Mail, Color.White))))
      val row = WidgetNode.Row(pictures.map(p => WidgetNode.Picture(p, 24.0, "Ada")))
      WidgetCodec.decode(WidgetCodec.encode(row)) shouldBe Some(row)
      WidgetCodec.encode(WidgetNode.Picture(WidgetPicture.Round(WidgetPicture.Url("u")), 24.0)) shouldBe "w1|pou1:u24.0;0:"
      WidgetCodec.decode("w1|po") shouldBe None
    }
    "keep a shadow, an exact colour and a letter, and the roles in the text they always had" in {
      val white = WidgetColour.Exact(Color.fromHex("ffffff80"))
      val icon = WidgetNode.Shadowed(WidgetNode.Column(Vector(
        WidgetNode.Picture(WidgetPicture.Round(WidgetPicture.Letter("Zoë 1:2;", Color.fromHex("db2777"))), 48.0),
        WidgetNode.Picture(WidgetPicture.Letter("", Color.White, Some(Color.fromHex("33669980"))), 48.0),
        WidgetNode.Text("Zoë", WidgetText.Caption, white)), ground = Some(WidgetGround(white, 0.5, sides = Some(7.0)))))
      WidgetCodec.decode(WidgetCodec.encode(icon)) shouldBe Some(icon)
      WidgetCodec.encode(WidgetNode.Shadowed(WidgetNode.Spacer)) shouldBe "w1|xs"
      WidgetCodec.encode(WidgetNode.Text("a", colour = WidgetColour.Exact(Color.White))) shouldBe "w1|t1:a1;7;9:#ffffffff1;0:"
      WidgetColour.values.zipWithIndex.foreach { (role, i) =>
        WidgetCodec.encode(WidgetNode.Text("a", colour = role)) shouldBe "w1|t1:a1;" + i.toString + ";1;0:"
        WidgetCodec.decode("w1|t1:a1;" + i.toString + ";1;0:") shouldBe Some(WidgetNode.Text("a", colour = role))
      }
      List("w1|t1:a1;7;1;0:", "w1|t1:a1;8;1;0:", "w1|x", "w1|pl1:a").foreach(t => WidgetCodec.decode(t) shouldBe None)
    }
    "keep what moves in a notice as it stands, in the text it always was" in {
      val moving = WidgetNode.Column(Vector(WidgetNode.Animated(WidgetMotion.Pop, tree)))
      WidgetCodec.encode(moving) shouldBe WidgetCodec.encode(WidgetNode.Column(Vector(tree)))
      WidgetCodec.decode(WidgetCodec.encode(moving)) shouldBe Some(WidgetNode.Column(Vector(tree)))
    }
    "keep a line and a least height, in letters a tree without them never has" in {
      val ruled = WidgetNode.Column(Vector(WidgetNode.Heightened(44.0, WidgetNode.Text("Email")), WidgetNode.Divider,
        WidgetNode.Heightened(61.5, WidgetNode.Row(Vector(tree, WidgetNode.Divider)))), gap = 0.0)
      WidgetCodec.decode(WidgetCodec.encode(ruled)) shouldBe Some(ruled)
      WidgetCodec.encode(WidgetNode.Column(Vector(WidgetNode.Divider), gap = 0.0)) shouldBe "w1|c1;d0.0;0"
      WidgetCodec.encode(WidgetNode.Heightened(44.0, WidgetNode.Spacer)) shouldBe "w1|h44.0;s"
      WidgetCodec.decode("w1|h44.0;") shouldBe None
    }
    "keep words with the codec's own marks in them, and every language's" in {
      val words = WidgetNode.Text("5:hello; 1;0 t\u0000 مرحبا 📨 \n", label = ":;")
      WidgetCodec.decode(WidgetCodec.encode(words)) shouldBe Some(words)
    }
    "read as None from text that is not one" in {
      val kept = WidgetCodec.encode(tree)
      WidgetCodec.decode("") shouldBe None
      WidgetCodec.decode(null) shouldBe None
      WidgetCodec.decode("garbage") shouldBe None
      WidgetCodec.decode(kept.dropRight(1)) shouldBe None
      WidgetCodec.decode(kept + "s") shouldBe None
      WidgetCodec.decode(kept.substring(3)) shouldBe None
    }
  }

  "A widget's setup" should {
    "read back as it was kept" in {
      val setup = WidgetSetup("mail", Set("work", "home: matt@example.com", ""), countsOnly = true)
      WidgetCodec.decodeSetup(WidgetCodec.encode(setup)) shouldBe Some(setup)
      val none = WidgetSetup("calendar", Set.empty, countsOnly = false)
      WidgetCodec.decodeSetup(WidgetCodec.encode(none)) shouldBe Some(none)
    }
    "read as None from text that is not one" in {
      WidgetCodec.decodeSetup("w1|4:mail2;4:work") shouldBe None
      WidgetCodec.decodeSetup(WidgetCodec.encode(tree)) shouldBe None
    }
  }
}

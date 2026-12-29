package everyui.push

import everyui.Color
import everyui.font.MaterialIcon
import everyui.widget.{WidgetAlign, WidgetColour, WidgetGround, WidgetNode, WidgetPicture, WidgetTap, WidgetText}
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** A notice's own look made ready for the room Android gives it (`NoticeFit`): five pressed rows at the usual text size,
  * whole rows alone at twice it, a lesser version where there is one that fits; and whatever a view is given held to
  * what a notification can carry. */
class NoticeFitSpec extends AnyWordSpec with Matchers {
  private val usual: Double => Double = p => p
  private val twice: Double => Double = p => p * 2.0

  private def section(name: String): WidgetNode = WidgetNode.Row(Vector(
    WidgetNode.Picture(WidgetPicture.Disc(MaterialIcon.Mail, Color.fromHex("0ea5e9")), 28.0),
    WidgetNode.Column(Vector(
      WidgetNode.Row(Vector(WidgetNode.Text(name, WidgetText.Title),
        WidgetNode.Row(Vector(WidgetNode.Text("2", WidgetText.Caption)),
          ground = Some(WidgetGround(WidgetColour.Raised, radius = 8.0, padding = 4.0))), WidgetNode.Spacer)),
      WidgetNode.Text("Ann, Ben and 10 more", colour = WidgetColour.Muted)), gap = 0.0)),
    gap = 12.0, tap = Some(WidgetTap.Open("/" + name)))

  private val sections = Vector("Needs you", "People", "Email", "Agents", "Computer").map(section)
  private val five = WidgetNode.Column(sections, gap = 0.0)
  private val view = NoticeView(WidgetNode.Text("5 things"), five)

  private def rows(node: Option[WidgetNode]): Vector[WidgetNode] = node match {
    case Some(WidgetNode.Column(parts, _, _, _)) => parts
    case other => fail("not a column: " + other)
  }

  /** How many views deep `node` is drawn: one a part, one more on a ground, one more where it is pressed, and one more
    * for a row whose first parts are kept together. */
  private def deep(node: WidgetNode): Int = node match {
    case WidgetNode.Row(parts, _, tap, ground, _) =>
      1 + tap.size + ground.size + (if (NoticeFit.leading(parts) > 0) 1 else 0) + parts.map(deep).maxOption.getOrElse(0)
    case WidgetNode.Column(parts, _, tap, ground) => 1 + tap.size + ground.size + parts.map(deep).maxOption.getOrElse(0)
    case WidgetNode.Scaled(_, inner) => deep(inner)
    case _ => 1
  }

  "An opened view" should {
    "have room for five pressed rows, each a finger's height, as they were given" in {
      NoticeFit.height(five, usual) shouldBe 240.0
      NoticeFit.expanded(view, usual) shouldBe Some(five)
    }
    "keep whole rows alone at twice the text size, the first of them" in {
      val shown = rows(NoticeFit.expanded(view, twice))
      shown.size should (be >= 2 and be < 5)
      shown shouldBe sections.take(shown.size)
      NoticeFit.height(WidgetNode.Column(shown, 0.0), twice) should be <= NoticeFit.expandedHeight
      NoticeFit.height(WidgetNode.Column(sections.take(shown.size + 1), 0.0), twice) should be > NoticeFit.expandedHeight
    }
    "be the first lesser version that fits, where there is one" in {
      val two = WidgetNode.Column(Vector(section("Needs you"), section("and 4 more")), gap = 0.0)
      val one = WidgetNode.Column(Vector(section("5 things")), gap = 0.0)
      NoticeFit.expanded(view.copy(smaller = Vector(two, one)), twice) shouldBe Some(two)
      NoticeFit.expanded(view.copy(smaller = Vector(two, one)), usual) shouldBe Some(five)
    }
    "keep fewer rows where the whole is scaled" in {
      val large = view.copy(expanded = WidgetNode.Scaled(2.0, five))
      NoticeFit.expanded(large, usual) match {
        case Some(WidgetNode.Scaled(by, WidgetNode.Column(parts, _, _, _))) =>
          by shouldBe 2.0
          parts.size should be < 5
        case other => fail("not scaled: " + other)
      }
    }
  }

  "A section of a heading and three lines" should {
    val lines = WidgetNode.Row(Vector(
      WidgetNode.Picture(WidgetPicture.Disc(MaterialIcon.Mail, Color.fromHex("0ea5e9")), 28.0),
      WidgetNode.Column(Vector(
        WidgetNode.Row(Vector(WidgetNode.Text("Email", WidgetText.Title),
          WidgetNode.Row(Vector(WidgetNode.Text("12", WidgetText.Caption)),
            ground = Some(WidgetGround(WidgetColour.Raised, padding = 0.0, sides = Some(7.0)))), WidgetNode.Spacer)),
        WidgetNode.Text("Tile Barn: Your order of three glazed samples is on its way", colour = WidgetColour.Muted),
        WidgetNode.Text("Ana: Kitchen measurements", colour = WidgetColour.Muted),
        WidgetNode.Text("Rowan and 9 more", colour = WidgetColour.Muted)), gap = 0.0)),
      gap = 12.0, tap = Some(WidgetTap.Open("/email")), align = WidgetAlign.Top)

    "be as high as its four lines, with no font padding, no gap and nothing for the count's sides" in {
      NoticeFit.height(lines, usual) shouldBe ((16.0 + 3 * 14.0) * 1.2) +- 0.01
    }
    "be given as it is, deep as it goes" in {
      NoticeFit.drawn(WidgetNode.Column(Vector(lines), gap = 0.0)) shouldBe Some(WidgetNode.Column(Vector(lines), gap = 0.0))
    }
    "have no shadow, which is for a wallpaper, and a letter as any bundled icon" in {
      val letter = WidgetNode.Picture(WidgetPicture.Round(WidgetPicture.Letter("Ada", Color.fromHex("0ea5e9"))), 28.0)
      NoticeFit.drawn(WidgetNode.Shadowed(WidgetNode.Row(Vector(letter, WidgetNode.Shadowed(WidgetNode.Text("Ada")))))) shouldBe
        Some(WidgetNode.Row(Vector(letter, WidgetNode.Text("Ada"))))
      NoticeFit.height(WidgetNode.Shadowed(lines), usual) shouldBe NoticeFit.height(lines, usual)
    }
    "need more for a script whose font is higher" in {
      NoticeFit.height(WidgetNode.Text("\u0e2a\u0e27\u0e31\u0e2a\u0e14\u0e35"), usual) should be >
        NoticeFit.height(WidgetNode.Text("Hello"), usual)
      NoticeFit.height(WidgetNode.Text("\u1ebe\u00e7 \u0416 \u2026"), usual) shouldBe
        NoticeFit.height(WidgetNode.Text("Hello"), usual)
    }
    "have each line one line, whatever breaks its words had" in {
      NoticeFit.drawn(WidgetNode.Text("one\r\n\n two\n")) shouldBe Some(WidgetNode.Text("one two"))
      NoticeFit.drawn(WidgetNode.Text("one\ntwo", lines = 2)) shouldBe Some(WidgetNode.Text("one\ntwo", lines = 2))
    }
  }

  "The room a phone gives" should {
    val two = WidgetNode.Column(Vector(section("Needs you"), section("and 4 more")), gap = 0.0)
    val both = view.copy(smaller = Vector(two))

    "be filled but for a little, the first version that fits taken" in {
      // five rows, 240 high
      NoticeFit.expanded(both, usual, most = 240.0 + NoticeFit.spare) shouldBe Some(five)
      NoticeFit.expanded(both, usual, most = 239.0 + NoticeFit.spare) shouldBe Some(two)
      NoticeFit.expanded(both, twice, most = 600.0) shouldBe Some(five)
    }
    "be measured by what is drawn, where it can be" in {
      NoticeFit.expanded(both, usual, real = n => if (n == five) Some(300.0) else Some(90.0)) shouldBe Some(two)
      NoticeFit.expanded(both, usual, real = _ => None) shouldBe Some(five)
    }
    "keep as many whole rows as are drawn within it, measured few times" in {
      var asked = 0
      val many = view.copy(expanded = WidgetNode.Column(Vector.tabulate(40)(i => section(i.toString)), gap = 0.0))
      val shown = rows(NoticeFit.expanded(many, usual, real = {
        case WidgetNode.Column(parts, _, _, _) =>
          asked += 1
          Some(parts.size * 30.0)
        case _ => None
      }))
      shown.size shouldBe 8
      asked should be < 12
    }
  }

  "A row's first parts" should {
    val name = WidgetNode.Text("Computer and today", WidgetText.Title)
    val pill = WidgetNode.Row(Vector(WidgetNode.Text("2", WidgetText.Caption)), ground = Some(WidgetGround()))

    "be kept together before the room left, so long words are cut and not the rest pushed out" in {
      NoticeFit.leading(Vector(name, pill, WidgetNode.Spacer)) shouldBe 2
      NoticeFit.leading(Vector(WidgetNode.Scaled(1.2, name), WidgetNode.Spacer, WidgetNode.Text("9:41"))) shouldBe 1
    }
    "be as they are where nothing can be pushed out, or something else takes the room" in {
      NoticeFit.leading(Vector(name, WidgetNode.Spacer)) shouldBe 0
      NoticeFit.leading(Vector(name, pill)) shouldBe 0
      NoticeFit.leading(Vector(pill, WidgetNode.Spacer, pill)) shouldBe 0
      NoticeFit.leading(Vector(name, WidgetNode.Column(Vector(name)), WidgetNode.Spacer)) shouldBe 0
      NoticeFit.leading(Vector(WidgetNode.Spacer, name, WidgetNode.Spacer)) shouldBe 0
      NoticeFit.leading(Vector.empty) shouldBe 0
    }
  }

  "A closed view" should {
    "keep its first lines within 48 dp, one at least" in {
      val lines = Vector(WidgetNode.Text("5 things", WidgetText.Title), WidgetNode.Text("Ann, Ben"))
      val two = WidgetNode.Column(lines, gap = 0.0)
      NoticeFit.collapsed(view.copy(collapsed = two), usual) shouldBe Some(two)
      rows(NoticeFit.collapsed(view.copy(collapsed = two), twice)) shouldBe lines.take(1)
      rows(NoticeFit.collapsed(view.copy(collapsed = two), p => p * 9.0)) shouldBe lines.take(1)
    }
  }

  "What a view is given" should {
    "show a list's first rows, or its words where it has none" in {
      val lines = Vector.tabulate(40)(i => WidgetNode.Text("row " + i.toString))
      rows(NoticeFit.drawn(WidgetNode.Items(lines, "None"))) shouldBe lines.take(NoticeFit.firstRows)
      rows(NoticeFit.drawn(WidgetNode.Items(Vector.empty, "None"))).map {
        case WidgetNode.Text(words, _, _, _, _) => words
        case other => fail("not words: " + other)
      } shouldBe Vector("None")
    }
    "leave out a picture that is no bundled icon" in {
      NoticeFit.drawn(WidgetNode.Picture(WidgetPicture.Url("https://x.io/a.png"), 24.0)) shouldBe None
      NoticeFit.drawn(WidgetNode.Picture(WidgetPicture.Asset("images/a.png"), 24.0)) shouldBe None
      NoticeFit.drawn(WidgetNode.Picture(WidgetPicture.of(Array[Byte](1, 2)), 24.0)) shouldBe None
      NoticeFit.drawn(WidgetNode.Picture(WidgetPicture.Round(WidgetPicture.Url("https://x.io/a.png")), 24.0)) shouldBe None
      val round = WidgetNode.Picture(WidgetPicture.Round(WidgetPicture.Icon(MaterialIcon.Mail)), 24.0)
      NoticeFit.drawn(round) shouldBe Some(round)
      val icon = WidgetNode.Picture(WidgetPicture.Icon(MaterialIcon.Mail), 24.0, "Mail")
      NoticeFit.drawn(icon) shouldBe Some(icon)
    }
    "be held in words, pictures, parts and size" in {
      NoticeFit.drawn(WidgetNode.Text("x" * 100000)) match {
        case Some(WidgetNode.Text(words, _, _, _, _)) => words.length shouldBe NoticeFit.mostWords
        case other => fail("not words: " + other)
      }
      val icon = MaterialIcon.Mail
      NoticeFit.drawn(WidgetNode.Picture(WidgetPicture.Icon(icon), 1e9)) shouldBe
        Some(WidgetNode.Picture(WidgetPicture.Icon(icon), NoticeFit.mostPicture))
      NoticeFit.drawn(WidgetNode.Picture(WidgetPicture.Icon(icon), Double.NaN)) shouldBe
        Some(WidgetNode.Picture(WidgetPicture.Icon(icon), 24.0))
      val pictures = Vector.fill(50)(WidgetNode.Picture(WidgetPicture.Icon(icon), 8.0))
      rows(NoticeFit.drawn(WidgetNode.Column(pictures))).size shouldBe NoticeFit.mostPictures
      val words = Vector.fill(5000)(WidgetNode.Text("x"))
      rows(NoticeFit.drawn(WidgetNode.Column(words))).size should be < NoticeFit.mostParts
    }
    "go no deeper than Android draws, its words kept" in {
      deep(five) should be <= NoticeFit.mostDepth
      val nested = (1 to 40).foldLeft[WidgetNode](WidgetNode.Text("far down"))((inner, _) =>
        WidgetNode.Row(Vector(inner), tap = Some(WidgetTap.Open("/")), ground = Some(WidgetGround())))
      val shown = NoticeFit.drawn(nested).getOrElse(fail("nothing drawn"))
      deep(shown) should be <= NoticeFit.mostDepth
      shown.toString should include("far down")
    }
  }
}

package everyui.push

import everyui.widget.{WidgetAlign, WidgetGround, WidgetMotion, WidgetNode, WidgetTap, WidgetText}
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** Rows of one height with lines between them in a notice's own look (`WidgetNode.Heightened`, `Divider`) made ready for
  * Android (`NoticeFit`): how high they are, what is left out first, and whether an effect meant for them falls on them. */
class NoticeRowsSpec extends AnyWordSpec with Matchers {
  private val usual: Double => Double = p => p
  private val twice: Double => Double = p => p * 2.0
  private val open = Some(WidgetTap.Open("/"))

  private val heading = WidgetNode.Heightened(44.0, WidgetNode.Text("Email", WidgetText.Title))
  private def lines(name: String): WidgetNode = WidgetNode.Column(Vector(WidgetNode.Text(name, WidgetText.Title),
    WidgetNode.Text("Your order")), gap = 0.0, tap = open)
  private def row(name: String): WidgetNode = WidgetNode.Heightened(61.0, lines(name))
  private val rows = Vector("Ann", "Ben", "Cat").map(row)
  private val ruled = WidgetNode.Column(heading +: rows.flatMap(r => Vector(WidgetNode.Divider, r)), gap = 0.0)
  private val view = NoticeView(heading, ruled, effect = Some("lines"), effectOnRows = true)

  private def high(node: WidgetNode, points: Double => Double = usual): Double = NoticeFit.height(node, points)

  "A least height" should {
    "have a tap's 48 dp and a card's room in it, not on it" in {
      high(row("Ann")) shouldBe 61.0
      high(WidgetNode.Heightened(61.0, WidgetNode.Row(Vector(WidgetNode.Text("a")), tap = open,
        ground = Some(WidgetGround(padding = 10.0))))) shouldBe 61.0
    }
    "be no less than a pressed row's own, and give way to larger words" in {
      high(WidgetNode.Heightened(40.0, lines("Ann"))) shouldBe 48.0
      high(row("Ann"), twice) should be > 61.0
    }
    "put each line where the sum of what is above it says" in {
      val parts = ruled match {
        case WidgetNode.Column(all, _, _, _) => all
        case other => fail("no column: " + other)
      }
      val tops = parts.indices.collect { case i if parts(i) == WidgetNode.Divider =>
        high(WidgetNode.Column(parts.take(i), gap = 0.0)) }
      tops shouldBe Vector(44.0, 106.0, 168.0)
      high(ruled) shouldBe 230.0
    }
    "be drawn as it was given, within what sizes it and around what moves" in {
      NoticeFit.drawn(ruled) shouldBe Some(ruled)
      NoticeFit.drawn(WidgetNode.Animated(WidgetMotion.Leave, row("Ann"))) shouldBe
        Some(WidgetNode.Heightened(61.0, WidgetNode.Animated(WidgetMotion.Leave, lines("Ann"))))
      NoticeFit.drawn(WidgetNode.Heightened(61.0, WidgetNode.Scaled(1.2, lines("Ann")))) shouldBe
        Some(WidgetNode.Scaled(1.2, row("Ann")))
      NoticeFit.drawn(WidgetNode.Heightened(50.0, row("Ann"))) shouldBe Some(row("Ann"))
      NoticeFit.drawn(WidgetNode.Heightened(Double.NaN, lines("Ann"))) shouldBe Some(lines("Ann"))
    }
    "be left out before any of what it holds, where that would go too deep" in {
      def deep(words: WidgetNode): WidgetNode = WidgetNode.Column(Vector((1 to 2).foldLeft[WidgetNode](
        WidgetNode.Column(Vector(words)))((inner, _) =>
        WidgetNode.Row(Vector(inner), tap = open, ground = Some(WidgetGround())))))
      val words = WidgetNode.Text("far down")
      NoticeFit.drawn(deep(WidgetNode.Heightened(20.0, words))) shouldBe Some(deep(words))
    }
    "need a row to stand in where its parts are level by their tops" in {
      WidgetNode.heightens(WidgetNode.Row(Vector(heading))) shouldBe true
      WidgetNode.heightens(WidgetNode.Row(Vector(heading), align = WidgetAlign.Top)) shouldBe false
      WidgetNode.heightens(WidgetNode.Animated(WidgetMotion.Pop, lines("Ann"))) shouldBe true
      WidgetNode.heightens(WidgetNode.Text("a")) shouldBe false
    }
  }

  "A line" should {
    "never be the last of a view whose end is left out" in {
      // room for the heading, a row and the line under it
      NoticeFit.expanded(view, usual, most = 107.0 + 8.0) shouldBe
        Some(WidgetNode.Column(Vector(heading, WidgetNode.Divider, rows.head), gap = 0.0))
      NoticeFit.expanded(view, usual, most = 45.0 + 8.0) shouldBe Some(WidgetNode.Column(Vector(heading), gap = 0.0))
    }
    "be nothing in a row" in {
      val beside = WidgetNode.Row(Vector(WidgetNode.Text("a"), WidgetNode.Divider, WidgetNode.Text("b")))
      NoticeFit.drawn(beside) shouldBe Some(WidgetNode.Row(Vector(WidgetNode.Text("a"), WidgetNode.Text("b"))))
    }
  }

  "An effect meant for the rows" should {
    "fall on them where each is as high as it was to be" in {
      NoticeFit.onRows(view, ruled, Some(false), usual) shouldBe true
      NoticeFit.onRows(view, ruled, None, usual) shouldBe true
      val moving = view.copy(expanded = WidgetNode.Animated(WidgetMotion.Close(1, rows.head), ruled))
      NoticeFit.onRows(moving, moving.expanded, Some(false), usual) shouldBe true
    }
    "not where one came out higher, as measured or else as estimated" in {
      NoticeFit.onRows(view, ruled, Some(true), usual) shouldBe false
      NoticeFit.onRows(view, ruled, None, twice) shouldBe false
      NoticeFit.onRows(view, ruled, Some(false), twice) shouldBe true
    }
    "not where a pressed row was to be lower than a finger" in {
      val low = WidgetNode.Column(Vector(heading, WidgetNode.Heightened(40.0, lines("Ann"))), gap = 0.0)
      NoticeFit.onRows(view.copy(expanded = low), low, Some(false), usual) shouldBe false
    }
    "not where rows were left out, or a lesser version is shown" in {
      val fewer = WidgetNode.Column(Vector(heading, WidgetNode.Divider, rows.head), gap = 0.0)
      NoticeFit.onRows(view, fewer, Some(false), usual) shouldBe false
      NoticeFit.onRows(view.copy(smaller = Vector(fewer)), fewer, Some(false), usual) shouldBe false
    }
  }
}

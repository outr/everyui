package everyui.push

import everyui.Color
import everyui.font.MaterialIcon
import everyui.widget.{WidgetGround, WidgetMotion, WidgetNode, WidgetPicture, WidgetTap, WidgetText}
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** What moves in a notice's own look (`WidgetNode.Animated`) made ready for Android (`NoticeFit`): it takes no height and
  * costs nothing of what is shown, being left out itself where its views would go too deep; and with animations off
  * nothing moves and no effect plays. */
class NoticeMotionSpec extends AnyWordSpec with Matchers {
  private val usual: Double => Double = p => p

  private def row(name: String): WidgetNode = WidgetNode.Row(Vector(
    WidgetNode.Picture(WidgetPicture.Disc(MaterialIcon.Mail, Color.fromHex("0ea5e9")), 28.0),
    WidgetNode.Text(name, WidgetText.Title)), tap = Some(WidgetTap.Open("/" + name)))

  private val rows = Vector("Ann", "Ben", "Cat", "Dan", "Eve").map(row)
  private val column = WidgetNode.Column(rows, gap = 0.0)
  private val every = List(WidgetMotion.FromStart, WidgetMotion.FromEnd, WidgetMotion.FromBelow, WidgetMotion.Pop,
    WidgetMotion.Leave, WidgetMotion.Close(1, row("Gone")))

  "What moves" should {
    "be as high as it is standing still" in {
      every.foreach(m => withClue(m)(
        NoticeFit.height(WidgetNode.Animated(m, column), usual) shouldBe NoticeFit.height(column, usual)))
    }
    "be drawn as it was given" in {
      every.foreach { m =>
        val node = WidgetNode.Animated(m, column)
        withClue(m)(NoticeFit.drawn(node) shouldBe Some(node))
      }
      val popped = WidgetNode.Column(Vector(WidgetNode.Animated(WidgetMotion.Pop, rows.head)))
      NoticeFit.drawn(popped) shouldBe Some(popped)
    }
    "still move where its last rows do not fit, and give way to a lesser version as it would still" in {
      val moving = WidgetNode.Animated(WidgetMotion.FromEnd, column)
      NoticeFit.expanded(NoticeView(row("a"), moving), usual, most = 108.0) shouldBe
        Some(WidgetNode.Animated(WidgetMotion.FromEnd, WidgetNode.Column(rows.take(2), gap = 0.0)))
      val less = WidgetNode.Animated(WidgetMotion.FromEnd, WidgetNode.Column(rows.take(1), gap = 0.0))
      NoticeFit.expanded(NoticeView(row("a"), moving, Vector(less)), usual, most = 108.0) shouldBe Some(less)
    }
    "be measured as it is drawn" in {
      val moving = WidgetNode.Animated(WidgetMotion.FromEnd, column)
      var asked = Vector.empty[WidgetNode]
      NoticeFit.expanded(NoticeView(row("a"), moving), usual, real = n => {
        asked = asked :+ n
        Some(100.0)
      }) shouldBe Some(moving)
      asked shouldBe Vector(moving)
    }
    "be sized within what sizes it, and a list be the column it is drawn as" in {
      NoticeFit.drawn(WidgetNode.Animated(WidgetMotion.FromEnd, WidgetNode.Scaled(1.2, column))) shouldBe
        Some(WidgetNode.Scaled(1.2, WidgetNode.Animated(WidgetMotion.FromEnd, column)))
      NoticeFit.drawn(WidgetNode.Animated(WidgetMotion.FromEnd, WidgetNode.Items(rows, ""))) shouldBe
        Some(WidgetNode.Animated(WidgetMotion.FromEnd, WidgetNode.Column(rows, 8.0)))
    }
    "move in one way alone, the outer" in {
      NoticeFit.drawn(WidgetNode.Animated(WidgetMotion.Pop, WidgetNode.Animated(WidgetMotion.Leave, column))) shouldBe
        Some(WidgetNode.Animated(WidgetMotion.Pop, column))
    }
    "let the row it is in be laid out as without it" in {
      val name = WidgetNode.Text("Ann")
      val time = WidgetNode.Text("9:41")
      val pop = WidgetNode.Animated(WidgetMotion.Pop, name)
      NoticeFit.leading(Vector(pop, WidgetNode.Spacer, time)) shouldBe 1
      WidgetNode.stretches(Vector(WidgetNode.Animated(WidgetMotion.Pop, column))) shouldBe true
      WidgetNode.stretches(Vector(pop)) shouldBe false
    }
    "keep a least height, and move in it" in {
      val held = WidgetNode.Heightened(61.0, WidgetNode.Text("a"))
      WidgetNode.still(WidgetNode.Heightened(61.0, WidgetNode.Animated(WidgetMotion.Pop, WidgetNode.Text("a")))) shouldBe held
      WidgetNode.stretches(Vector(WidgetNode.Heightened(61.0, column))) shouldBe true
      WidgetNode.stretches(Vector(held)) shouldBe false
    }
    "be left out, and nothing it moves with it, where it would go deeper than Android draws" in {
      // as deep as a view goes: each a row pressed on a ground, three views
      val deep = (1 to 2).foldLeft[WidgetNode](WidgetNode.Column(Vector(WidgetNode.Text("far down"))))((inner, _) =>
        WidgetNode.Row(Vector(inner), tap = Some(WidgetTap.Open("/")), ground = Some(WidgetGround())))
      val shown = WidgetNode.Column(Vector(deep))
      NoticeFit.drawn(shown) shouldBe Some(shown)
      NoticeFit.drawn(WidgetNode.Column(Vector(WidgetNode.Animated(WidgetMotion.Pop, deep)))) shouldBe Some(shown)
      // but the whole of it has the room that Android leaves over
      NoticeFit.drawn(WidgetNode.Animated(WidgetMotion.FromEnd, shown)) shouldBe
        Some(WidgetNode.Animated(WidgetMotion.FromEnd, shown))
    }
  }

  "A column that closes up" should {
    "have what went ready to be drawn too, and still" in {
      val gone = WidgetNode.Row(Vector(WidgetNode.Animated(WidgetMotion.Pop, WidgetNode.Text("one\ntwo"))))
      NoticeFit.drawn(WidgetNode.Animated(WidgetMotion.Close(1, gone), column)) shouldBe Some(
        WidgetNode.Animated(WidgetMotion.Close(1, WidgetNode.Row(Vector(WidgetNode.Text("one two")))), column))
    }
    "close over nothing where what went cannot be shown" in {
      val fetched = WidgetNode.Picture(WidgetPicture.Url("https://x.io/a.png"), 24.0)
      NoticeFit.drawn(WidgetNode.Animated(WidgetMotion.Close(1, fetched), column)) shouldBe
        Some(WidgetNode.Animated(WidgetMotion.Close(1, WidgetNode.Spacer), column))
    }
    "be a column alone" in {
      NoticeFit.drawn(WidgetNode.Animated(WidgetMotion.Close(0, row("Gone")), rows.head)) shouldBe Some(rows.head)
    }
  }

  "With animations off, a view" should {
    "have nothing moving, wherever it is, and no effect" in {
      val moving = WidgetNode.Animated(WidgetMotion.FromBelow, WidgetNode.Column(Vector(
        WidgetNode.Row(Vector(WidgetNode.Animated(WidgetMotion.Pop, WidgetNode.Text("a")), WidgetNode.Spacer)),
        WidgetNode.Scaled(1.2, WidgetNode.Animated(WidgetMotion.Leave, WidgetNode.Text("b"))),
        WidgetNode.Items(Vector(WidgetNode.Animated(WidgetMotion.Pop, WidgetNode.Text("c"))), "None"))))
      val plain = WidgetNode.Column(Vector(WidgetNode.Row(Vector(WidgetNode.Text("a"), WidgetNode.Spacer)),
        WidgetNode.Scaled(1.2, WidgetNode.Text("b")), WidgetNode.Items(Vector(WidgetNode.Text("c")), "None")))
      NoticeFit.still(NoticeView(moving, moving, Vector(moving), Some("confetti"))) shouldBe
        NoticeView(plain, plain, Vector(plain))
    }
  }
}

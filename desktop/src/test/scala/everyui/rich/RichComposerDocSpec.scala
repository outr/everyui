package everyui.rich

import everyui.rich.BlockKind.*
import everyui.rich.RichInline.Text
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** What the rich composer sends and reads back: each mark and block as the typed Markdown a chat's message is, and read
  * again as the same document; places in the document and in its Markdown, each to the other; a kind over all of what
  * is chosen; and Enter in a code block a new line of the code until it is pressed on an empty last line. */
class RichComposerDocSpec extends AnyWordSpec with Matchers {
  private def t(s: String, m: Mark*): Text = Text(s, m.toSet)
  private def b(kind: BlockKind, pieces: RichInline*): RichBlock = RichBlock(kind, pieces.toVector)
  private def doc(blocks: RichBlock*): RichDoc = RichDoc(blocks.toVector)
  private def p(block: Int, offset: Int): RichPos = RichPos(block, offset)

  private val each: List[(String, RichDoc, String)] = List(
    ("bold", doc(b(Paragraph, t("x", Mark.Bold))), "**x**"),
    ("italic", doc(b(Paragraph, t("x", Mark.Italic))), "*x*"),
    ("underline", doc(b(Paragraph, t("x", Mark.Underline))), "<u>x</u>"),
    ("strikethrough", doc(b(Paragraph, t("x", Mark.Strike))), "~~x~~"),
    ("inline code", doc(b(Paragraph, t("x", Mark.Code))), "`x`"),
    ("a link", doc(b(Paragraph, t("x", Mark.Link("https://example.com")))), "[x](https://example.com)"),
    ("a block quote", doc(b(Quote, t("x"))), "> x"),
    ("a code block", doc(b(Code(), t("x\ny"))), "```\nx\ny\n```"),
    ("a numbered list", doc(b(Numbered(0), t("x")), b(Numbered(0), t("y"))), "1. x\n2. y"),
    ("a bulleted list", doc(b(Bullet(0), t("x")), b(Bullet(0), t("y"))), "- x\n- y")
  )

  "The rich composer's Markdown" should {
    each.foreach { e =>
      ("write " + e._1 + " and read it back") in {
        e._2.typed shouldBe e._3
        RichDoc.fromTyped(e._3) shouldBe e._2
      }
    }
    "combine marks, and keep an underline across a bold inside it" in {
      val d = doc(b(Paragraph, t("a", Mark.Bold, Mark.Underline), t("b", Mark.Underline)))
      RichDoc.fromTyped(d.typed) shouldBe d
      d.typed should include("<u>")
    }
    "write a new line in a paragraph as a bare new line" in {
      doc(b(Paragraph, t("one\ntwo"))).typed shouldBe "one\ntwo"
    }
  }

  "Places in the document and its Markdown" should {
    "go each to the other, over the marks' signs" in {
      val d = doc(b(Paragraph, t("one "), t("two", Mark.Bold)))
      d.typed shouldBe "one **two**"
      d.typedOffset(p(0, 4)) should (be(4) or be(6))
      d.typedOffset(p(0, 7)) should (be(9) or be(11))
      d.typedPlace(0) shouldBe p(0, 0)
      d.typedPlace(11) shouldBe p(0, 7)
      d.typedPlace(d.typedOffset(p(0, 5))) shouldBe p(0, 5)
    }
  }

  "A kind over what is chosen" should {
    "be all of it only where every block is of it, at any depth" in {
      val d = doc(b(Bullet(0), t("a")), b(Bullet(1), t("b")), b(Paragraph, t("c")))
      d.allKinds(RichRange(p(0, 0), p(1, 1)), Bullet()) shouldBe true
      d.allKinds(RichRange(p(0, 0), p(2, 1)), Bullet()) shouldBe false
      BlockKind.same(Bullet(0), Bullet(2)) shouldBe true
      BlockKind.same(Code("js"), Code()) shouldBe true
      BlockKind.same(Heading(1), Heading(2)) shouldBe false
    }
  }

  "Enter" should {
    "in a code block be a new line, and on an empty last line end it" in {
      val d = doc(b(Code(), t("x")))
      val (one, at) = d.split(RichRange.at(p(0, 1)))
      one shouldBe doc(b(Code(), t("x\n")))
      at shouldBe p(0, 2)
      val (ended, after) = one.split(RichRange.at(at))
      ended shouldBe doc(b(Code(), t("x")), b(Paragraph))
      after shouldBe p(1, 0)
      val (none, _) = doc(b(Code(), t("\n"))).split(RichRange.at(p(0, 1)))
      none shouldBe doc(b(Paragraph))
    }
    "in an empty list item or quote end it" in {
      doc(b(Numbered(0))).split(RichRange.at(p(0, 0)))._1 shouldBe doc(b(Paragraph))
      doc(b(Quote)).split(RichRange.at(p(0, 0)))._1 shouldBe doc(b(Paragraph))
      doc(b(Bullet(0), t("a"))).split(RichRange.at(p(0, 1)))._1 shouldBe doc(b(Bullet(0), t("a")), b(Bullet(0)))
    }
  }
}

package everyui.markdown

import everyui.component.{Component, Container, RichText, ScrollContainer}
import everyui.text.TextRun
import everyui.{FxSpec, ui}

/** `<u>…</u>` in a message, as the rich composer writes an underline: drawn underlined, the mark kept across bold
  * inside it and across a stretch made at a time, the one tag taken as more than words; dropped from the plain words
  * and kept as the tag in HTML; any other tag still shown as it is written. */
class MarkdownUnderlineSpec extends FxSpec {
  private def all(c: Component): List[Component] = c :: (c match {
    case s: ScrollContainer => s.children().toList.flatMap(all) ++ all(s.content)
    case k: Container => k.children().toList.flatMap(all)
    case _ => Nil
  })

  private def inlines(text: String): List[MdInline] = Markdown.parse(text).collectFirst {
    case MdBlock.Paragraph(content) => content
  }.get

  private def runs(text: String): List[TextRun] =
    fx(MarkdownRuns.parts(inlines(text), 14.0, 400).flatMap(_.runs))

  private def under(rs: List[TextRun]): String = rs.filter(_.underline).map(_.text).mkString

  "An underline in Markdown" should {
    "draw the words between <u> and </u> underlined, and nothing else" in {
      val rs = runs("a <u>b **c**</u> d")
      under(rs) shouldBe "b c"
      rs.map(_.text).mkString shouldBe "a b c d"
      rs.find(_.text == "c").exists(r => r.underline && r.weight >= 700) shouldBe true
    }
    "show any other tag as it is written, and a stray </u> as nothing" in {
      runs("a <b>x</b>").map(_.text).mkString shouldBe "a <b>x</b>"
      under(runs("a </u> b")) shouldBe ""
    }
    "carry an open underline from one stretch of a paragraph to the next" in {
      val content = inlines("<u>one **two** three</u> four")
      val first = content.take(1)
      val open = MarkdownRuns.underlinedAfter(first, 0)
      open shouldBe 1
      val rest = fx(MarkdownRuns.parts(content.drop(1), 14.0, 400, underlined = open).flatMap(_.runs))
      under(rest) should include("three")
      under(rest) should not include "four"
    }
    "be underlined in a MarkdownView" in {
      val view = fx {
        ui.children.clear()
        val v = new MarkdownView("Hello <u>there</u> friend", MarkdownStyle.compact)
        v.size.width @= 400.0
        ui.children += v
        v
      }
      eventually(all(view).collect { case r: RichText => r.runs() }.flatten.exists(r => r.underline &&
        r.text.contains("there"))) shouldBe true
      val underlined = fx(all(view).collect { case r: RichText => r.runs() }.flatten.filter(_.underline).map(_.text))
      underlined.mkString.trim shouldBe "there"
      fx {
        ui.children.clear()
        view.dispose()
      }
    }
    "be dropped from the plain words and kept as the tag in HTML" in {
      MarkdownPlain("Hello <u>there</u>") shouldBe "Hello there"
      MarkdownHtml("Hello <u>there</u> <b>x</b>") should include("<u>there</u>")
      MarkdownHtml("Hello <u>there</u> <b>x</b>") should include("&lt;b&gt;")
    }
  }
}

package everyui.markdown

import everyui.component.Container
import everyui.push.PushText
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** A fence the app draws itself, read as plain text (`Markdown.blocks`' `spoken`, Voidcraft's charts, tables and KPIs):
  * what the app says of it wherever a document's plain text is made (a copy's words and HTML, what a screen reader is
  * given, a notification), and its code where the app says nothing or has taken its fence away. */
class MarkdownSpokenSpec extends AnyWordSpec with Matchers {
  private val doc: String = "Revenue:\n\n```chart-spoken\n{\"rows\": 3}\n```\n\nDone."

  // "chart-spoken" registered, saying its months, as a chart of the app's would
  private def register(): () => Unit =
    Markdown.blocks.register("chart-spoken", spoken = code => "Bar chart: " + code.filter(_.isDigit) + " months")(
      _ => new Container)

  // `test` with "chart-spoken" registered, and taken away after
  private def said[T](test: => T): T = {
    val undo = register()
    try test finally undo()
  }

  "Markdown.blocks' spoken" should {
    "be a registered fence's plain text" in said {
      MarkdownPlain(doc) shouldBe "Revenue:\n\nBar chart: 3 months\n\nDone."
      MarkdownPlain.spoken(doc) shouldBe "Revenue:\n\nBar chart: 3 months\n\nDone."
      MarkdownPlain.fence("chart-spoken", "{\"rows\": 3}") shouldBe "Bar chart: 3 months"
    }

    "be its words when it is copied and shown in a notification" in said {
      MarkdownHtml(doc) shouldBe "<p>Revenue:</p>\n<p>Bar chart: 3 months</p>\n<p>Done.</p>"
      new MarkdownBlock(BlockKind.Code, Nil, () => Markdown.parse(doc)(1), false).plain shouldBe "Bar chart: 3 months"
      PushText.plain(doc) shouldBe "Revenue:\n\nBar chart: 3 months\n\nDone."
    }

    "leave the code where a fence is registered without it, or taken away" in {
      val undo = Markdown.blocks.register("chart-spoken")(_ => new Container)
      try {
        Markdown.blocks("chart-spoken") should not be empty
        Markdown.blocks.spoken("chart-spoken") shouldBe None
        MarkdownPlain(doc) shouldBe "Revenue:\n\n{\"rows\": 3}\n\nDone."
      } finally undo()
      register()()
      Markdown.blocks("chart-spoken") shouldBe None
      MarkdownPlain(doc) shouldBe "Revenue:\n\n{\"rows\": 3}\n\nDone."
      MarkdownHtml(doc) shouldBe "<p>Revenue:</p>\n<pre><code>{&quot;rows&quot;: 3}</code></pre>\n<p>Done.</p>"
    }
  }
}

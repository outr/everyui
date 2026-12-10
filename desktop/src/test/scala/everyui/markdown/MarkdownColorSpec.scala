package everyui.markdown

import everyui.Color
import everyui.component.{Component, Container, RichText, ScrollContainer, TextView}
import everyui.focus.Focus
import everyui.render.RichFlow
import everyui.theme.Theme
import everyui.{FxSpec, ui}

/** A Markdown view's words in the app's colours (`MarkdownStyle.textColor`, `MarkdownStyle.codeSpanColor`), so an app
  * can dim them without an opacity, which Android draws soft: every word but a link's in the text colour, a paragraph's,
  * a list's and its mark's, a quote's and a table's cells alike, a code span's in the code colour; and, given neither,
  * every word in the theme's colours exactly as they were drawn before. */
class MarkdownColorSpec extends FxSpec {
  private val markdown: String = "Some words and `a span` and [a link](https://x.io).\n\n- an item\n\n> quoted words\n\n" +
    "| head |\n|---|\n| cell |"
  private val red: Color = Color.fromHex("#c03030")
  private val blue: Color = Color.fromHex("#3050c0")

  private def all(c: Component): List[Component] = c :: (c match {
    case s: ScrollContainer => s.children().toList.flatMap(all) ++ all(s.content)
    case k: Container => k.children().toList.flatMap(all)
    case _ => Nil
  })

  // the colour each piece of words drawn under `view` is filled in, by its words (on the FX thread)
  private def drawn(view: MarkdownView): List[(String, javafx.scene.paint.Paint)] =
    all(view).collect { case r: RichText if r.visible() => r }.flatMap { r =>
      val flow = r.node.fx.asInstanceOf[RichFlow]
      (0 until flow.getChildren.size).map(flow.getChildren.get).collect {
        case t: javafx.scene.text.Text => t.getText -> t.getFill
      }
    }

  // the colour of the drawn piece of words holding `word` (on the FX thread), none where none is drawn yet
  private def fill(view: MarkdownView, word: String): Option[javafx.scene.paint.Paint] =
    drawn(view).find(_._1.contains(word)).map(_._2)

  private def paint(c: Color): javafx.scene.paint.Paint = javafx.scene.paint.Color.web(c.toHex)

  // the list's mark, drawn as a TextView of its own
  private def mark(view: MarkdownView): Color =
    all(view).collectFirst { case t: TextView if t.content() == "•" => t.color() }.get

  private def onScreen[T](view: MarkdownView)(test: => T): T = {
    fx {
      view.size.width @= 500.0
      // the table drawn as it is, its cells as a Markdown view draws them
      view.richTables @= false
      ui.children.clear()
      ui.children += view
    }
    try test finally fx {
      ui.children.clear()
      view.dispose()
      Focus.focused @= None
    }
  }

  "A Markdown view given no colours" should {
    "draw its words in the theme's, exactly as before" in {
      val view = fx(new MarkdownView(markdown))
      onScreen(view) {
        eventually(fill(view, "cell").nonEmpty) shouldBe true
        val text = fx(paint(Theme.text()))
        val quiet = fx(paint(Theme.muted()))
        val link = fx(paint(MarkdownView.link()))
        fx(fill(view, "Some")) shouldBe Some(text)
        // a code span in the words' own colour around it, on its wash
        fx(fill(view, "span")) shouldBe Some(text)
        fx(fill(view, "link")) shouldBe Some(link)
        fx(fill(view, "item")) shouldBe Some(text)
        fx(fill(view, "quoted")) shouldBe Some(quiet)
        fx(fill(view, "cell")) shouldBe Some(text)
        val theme = fx(Theme.text())
        fx(mark(view)) shouldBe theme
        // no run of its own colour where the app gave none
        fx(all(view).collect { case r: RichText => r.runs() }.flatten.filter(_.text == "a span").map(_.color)) shouldBe
          List("")
      }
    }
  }

  "A Markdown view given its colours" should {
    "draw every word but a link's in its text colour, and code spans in its code colour" in {
      val view = fx(new MarkdownView(markdown, MarkdownStyle(textColor = Some(red), codeSpanColor = Some(blue))))
      onScreen(view) {
        eventually(fill(view, "cell").nonEmpty) shouldBe true
        val link = fx(paint(MarkdownView.link()))
        fx(fill(view, "Some")) shouldBe Some(paint(red))
        fx(fill(view, "span")) shouldBe Some(paint(blue))
        fx(fill(view, "link")) shouldBe Some(link)
        fx(fill(view, "item")) shouldBe Some(paint(red))
        // a quote's words too, which are otherwise the theme's quieter colour
        fx(fill(view, "quoted")) shouldBe Some(paint(red))
        fx(fill(view, "head")) shouldBe Some(paint(red))
        fx(fill(view, "cell")) shouldBe Some(paint(red))
        fx(mark(view)) shouldBe red
      }
    }

    "draw code spans in the text colour where it gives no code colour" in {
      val view = fx(new MarkdownView(markdown, MarkdownStyle(textColor = Some(red))))
      onScreen(view) {
        eventually(fill(view, "cell").nonEmpty) shouldBe true
        fx(fill(view, "Some")) shouldBe Some(paint(red))
        fx(fill(view, "span")) shouldBe Some(paint(red))
      }
    }

    "draw in its new colours when its style changes" in {
      val view = fx(new MarkdownView(markdown))
      onScreen(view) {
        eventually(fill(view, "cell").nonEmpty) shouldBe true
        fx(view.styled @= MarkdownStyle(textColor = Some(red), codeSpanColor = Some(blue)))
        eventually(fill(view, "Some").contains(paint(red))) shouldBe true
        fx(fill(view, "span")) shouldBe Some(paint(blue))
      }
    }
  }

  "A Markdown style's colours" should {
    "default to none, the theme's, so existing styles are unchanged" in {
      val style = fx(MarkdownStyle())
      style.textColor shouldBe None
      style.codeSpanColor shouldBe None
      fx(style.wordsColor(quiet = false)) shouldBe fx(Theme.text())
      fx(style.wordsColor(quiet = true)) shouldBe fx(Theme.muted())
      fx(MarkdownStyle.compact.textColor) shouldBe None
      MarkdownRuns.codeColor(style) shouldBe ""
      MarkdownRuns.codeColor(style.copy(codeSpanColor = Some(blue))) shouldBe blue.toHex
    }
  }
}

package everyui.chat

import everyui.component.{Component, Container, RichText}
import everyui.focus.Focus
import everyui.markdown.{MarkdownStyle, MarkdownView}
import everyui.theme.Tone
import everyui.{FxSpec, ui}
import reactify.*

/** A transcript whose app draws a message's words its own way (`Transcript.render`) keeps the mentions and a message's
  * highlights wherever those words hold Markdown: a `MessageMarkdown` inside the app's own container (a file-link
  * overlay over it), a `MarkdownView` of the app's own, or one it names by mixing in `MessageWords`. */
class RenderedWordsSpec extends FxSpec {
  private val ada = Participant("u-ada", "Ada Lovelace")

  private def texts(c: Component): List[RichText] = c match {
    case _ if !c.visible() => Nil
    case r: RichText => List(r)
    case _ => c.childComponents.toList.flatMap(texts)
  }
  private def mentioned(c: Component): List[String] = {
    val colour = MarkdownView.mention().toHex
    texts(c).flatMap(_.runs()).filter(r => r.color == colour && r.background.nonEmpty).map(_.text)
  }
  private def views(c: Component): List[MarkdownView] = c match {
    case v: MarkdownView => List(v)
    case _ => c.childComponents.toList.flatMap(views)
  }
  private def marked(c: Component): List[String] =
    texts(c).map(_.runs().filter(_.mark.nonEmpty).map(_.text).mkString).filter(_.nonEmpty)

  private def onScreen[T](c: Component)(test: => T): T = {
    fx {
      ui.children.clear()
      ui.children += c
    }
    try test finally fx {
      ui.children.clear()
      c.dispose()
      Focus.focused @= None
    }
  }

  // the app's words: the default's Markdown inside a container of its own
  private def wrapped(text: Val[String], widest: Val[Double]): Component = new Container {
    private val inner = new MessageMarkdown(text, widest)
    size.width := inner.size.width()
    size.height := inner.size.height()
    children += inner
  }
  // a Markdown view of the app's own style, its words as they come
  private def own(text: Val[String], widest: Val[Double]): Component = new MarkdownView(text(), MarkdownStyle.compact) {
    content := text()
    size.width := widest()
  }
  // words that hold their Markdown out of the way until later, naming it
  private class Named(text: Val[String], widest: Val[Double]) extends Container with MessageWords {
    val view: MarkdownView = new MarkdownView(text(), MarkdownStyle.compact) {
      content := text()
      size.width := widest()
    }
    def markdown: Option[MarkdownView] = Some(view)
    size.width := view.size.width()
    size.height := view.size.height()
    everyui.render.Platform.later(() => children += view)
  }

  private def transcript(render: (Val[String], Val[Double]) => Component): (Var[Vector[ChatEntry]], Transcript) = {
    val entries = Var(Vector[ChatEntry](ChatEntry.message("m0", ada, self = false,
      "@Helix, shall I start with group 1? It is smaller.")))
    val t = fx(new Transcript(entries, render = render))
    fx {
      t.size.width @= 600.0
      t.size.height @= 400.0
    }
    (entries, t)
  }

  private def keeps(render: (Val[String], Val[Double]) => Component): Unit = {
    val (entries, t) = transcript(render)
    fx {
      t.mentions @= Set("Helix")
      t.onMention @= Some((_: MentionPressed) => ())
    }
    onScreen(t) {
      (1 to 5).foreach(_ => fx(t.list.refresh()))
      eventually(mentioned(t) == List("@Helix")) shouldBe true
      val m = fx(entries().head.asInstanceOf[ChatEntry.Message])
      fx(m.highlights @= Vector(MessageHighlight("shall I start with group 1?", Tone.Warning)))
      eventually(marked(t) == List("shall I start with group 1?")) shouldBe true
      // and a press on the mention is the app's to hear
      fx(views(t).map(v => (v.mentions(), v.onMention().nonEmpty))) shouldBe List((Set("Helix"), true))
    }
  }

  "A transcript drawing words its own way" should {
    "keep mentions and highlights in the default's Markdown inside a container of the app's" in {
      keeps(wrapped)
    }
    "keep them in a Markdown view of the app's own" in {
      keeps(own)
    }
    "keep them in the Markdown words name as theirs, held where they choose" in {
      keeps((text, widest) => new Named(text, widest))
    }
  }

  "Words that are not Markdown" should {
    "hold none to mark" in {
      fx(MessageWords.markdownOf(MessageText.plain(Val("plain words"), Val(300.0)))) shouldBe None
    }
  }
}

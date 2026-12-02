package everyui.app

import everyui.component.{Component, Container, TextView}
import everyui.kit.Highlight
import everyui.markdown.{BlockAction, Markdown, MarkdownView}
import everyui.text.{TextArea, TextRun}
import everyui.theme.Theme
import reactify.*

/** Markdown's seams used as an app uses them, for `demo=seam` (`SeamDemo`): a block's actions, a fence and a language
  * of the app's, and the code face. Each check is `check`'s. */
object ChatSeamProbe {
  private def words(text: String): Component = {
    val t = new TextView
    t.content @= text
    t
  }

  // every word under `c`, in order
  private def said(c: Component): List[String] = c match {
    case t: TextView => List(t.content())
    case box: Container => box.children().toList.flatMap(said)
    case _ => Nil
  }

  def run(owner: Container, check: (String, Boolean) => Unit): Unit = {
    // a block's actions, as Actions and as the older functions
    Markdown.blockActions.remove("copy.quote")
    val removed = MarkdownView.blockActions.get == List(BlockAction.copyCode)
    Markdown.blockActions.providers.reset()
    check("markdown actions", removed && MarkdownView.blockActions.get == BlockAction.defaults &&
      Markdown.blockActions.providers().map(_.id) == List("copy.code", "copy.quote"))

    // a fence and a language of the app's, and the code face
    val unfence = Markdown.blocks.register("probe")(f => words("fence " + f.code()))
    val md = MarkdownView("```probe\nx\n```", 300.0)
    owner.children += md
    check("markdown fence", said(md).contains("fence x"))
    unfence()
    val uncolour = Highlight.languages.register("probe")(c => List(TextRun(c, color = "#ff0000")))
    val coloured = Highlight.runs("y", "probe") == List(TextRun("y", color = "#ff0000"))
    uncolour()
    check("highlight language", coloured && Highlight.languages("probe").isEmpty && Highlight.languages("diff").nonEmpty)
    Theme.monoFamily @= "Probe Mono"
    val face = TextArea.codeFace
    Theme.monoFamily.reset()
    check("mono family", face == "Probe Mono" && TextArea.codeFace == "Roboto Mono")
  }
}

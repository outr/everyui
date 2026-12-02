package everyui.markdown

import everyui.component.{Component, Container, RichText, ScrollContainer, TextView}
import everyui.focus.Focus
import everyui.font.MaterialIcon
import everyui.kit.Highlight
import everyui.log.LogView
import everyui.seam.{Action, ActionProvider}
import everyui.text.{TextArea, TextRun}
import everyui.theme.Theme
import everyui.{FxSpec, ui}
import reactify.*

/** Markdown's seams, done app-side on the desktop's real nodes: a block's actions as `Actions` (`Markdown.blockActions`,
  * "copy.code" and "copy.quote", the older `MarkdownView.blockActions` the same list as functions), an app's action
  * put before Copy and Copy quote taken away for every view and for one; a fence of the app's language drawn the app's
  * way as it streams in (`Markdown.blocks`, the request for a terminal block and a diff block that took core changes,
  * 644fa582 and c7dfe155); a language's colouring the app's (`Highlight.languages`, "diff" and "ansi" EveryUI's own);
  * and code set in the app's monospaced face (`Theme.monoFamily`). EveryUI's own come back after each. */
class MarkdownSeamSpec extends FxSpec {
  // `f` on the FX thread, where it is not on it already
  private def onFx[T](f: => T): T = if (javafx.application.Platform.isFxApplicationThread) f else fx(f)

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

  // the app's changes undone, whatever a test did
  private def restored[T](test: => T): T =
    try test finally fx {
      Markdown.blockActions.providers.reset()
      Markdown.blocks.reset()
      Highlight.languages.reset()
      Theme.monoFamily.reset()
    }

  private def all(c: Component): List[Component] = c :: (c match {
    case s: ScrollContainer => s.children().toList.flatMap(all) ++ all(s.content)
    case k: Container => k.children().toList.flatMap(all)
    case _ => Nil
  })

  private def labels(c: Component): List[String] =
    onFx(all(c).collect { case b: BlockActionButton => b.semantics().label })

  private def code(view: MarkdownView): CodeBlockView =
    onFx(view.children().collectFirst { case c: CodeBlockView => c }.get)

  private def quote(view: MarkdownView): QuoteView = onFx(view.children().collectFirst { case q: QuoteView => q }.get)

  private def view(text: String, width: Double = 600.0): MarkdownView = fx(MarkdownView(text, width))

  // "Run" on a Scala block, as an app adds it
  private var ran: List[String] = Nil
  private val run: ActionProvider[MarkdownBlock] = ActionProvider("run", b => b.block match {
    case MdBlock.CodeBlock("scala", source, _) =>
      List(Action.now("run", "Run", MaterialIcon.PlayArrow)(() => ran = ran :+ source))
    case _ => Nil
  })

  "Markdown.blockActions" should {
    "start with a code block's Copy and a quote's Copy quote, the same list as MarkdownView.blockActions" in restored {
      fx(Markdown.blockActions.providers().map(_.id)) shouldBe List("copy.code", "copy.quote")
      fx(MarkdownView.blockActions.get) shouldBe BlockAction.defaults
      val v = view("> Quoted.\n\n```scala\nval a = 1\n```")
      onScreen(v)(labels(v) shouldBe List("Copy quote", "Copy"))
    }

    "put an app's Run before Copy and take Copy quote away, for every view made after" in restored {
      fx {
        Markdown.blockActions.add(run, before = "copy.code")
        Markdown.blockActions.remove("copy.quote")
      }
      // (the older form follows it: the app's as a function of its own, Copy quote gone)
      fx(MarkdownView.blockActions.get.length) shouldBe 2
      fx(MarkdownView.blockActions.get.contains(BlockAction.copyCode)) shouldBe true
      fx(MarkdownView.blockActions.get.contains(BlockAction.copyQuote)) shouldBe false
      val v = view("> Quoted.\n\n```scala\nval a = 1\n```")
      onScreen(v) {
        labels(quote(v)) shouldBe Nil
        labels(code(v)) shouldBe List("Run", "Copy")
        ran = Nil
        fx(all(code(v)).collectFirst { case b: BlockActionButton if b.semantics().label == "Run" => b }.get.press())
        ran shouldBe List("val a = 1")
      }
      // and EveryUI's own again
      fx(Markdown.blockActions.providers.reset())
      fx(MarkdownView.blockActions.get) shouldBe BlockAction.defaults
      val again = view("> Quoted.")
      onScreen(again)(labels(again) shouldBe List("Copy quote"))
    }

    "follow a list set through MarkdownView.blockActions, as an app set it before" in restored {
      fx(MarkdownView.blockActions @= List(BlockAction.copyQuote))
      fx(Markdown.blockActions.providers().map(_.id)) shouldBe List("copy.quote")
      val v = view("> Quoted.\n\n```\ncode\n```")
      onScreen(v)(labels(v) shouldBe List("Copy quote"))
    }

    "be given its own for one view, which is drawn again, the others keeping the app's" in restored {
      val v = view("> Quoted.\n\n```\ncode\n```")
      onScreen(v) {
        labels(v) shouldBe List("Copy quote", "Copy")
        fx(v.actions.remove("copy.code"))
        labels(v) shouldBe List("Copy quote")
        // (the older form of this view's follows it)
        fx(v.blockActions.get) shouldBe List(BlockAction.copyQuote)
        labels(fx(MarkdownView("```\nelsewhere\n```", 400.0))) shouldBe List("Copy")
      }
    }
  }

  "Markdown.blocks" should {
    "draw a fence of the app's language its own way, as it streams in, keeping its Copy" in restored {
      val undo = fx(Markdown.blocks.register("mermaid")(f => TextView.bound("diagram: " + f.code(), 14.0)))
      val v = view("Before.\n\n```mermaid\ngraph A\n```")
      onScreen(v) {
        def fence: FenceView = onFx(all(v).collectFirst { case f: FenceView => f }.get)
        def drawn: String = onFx(fence.drawn match {
          case t: TextView => t.content()
          case _ => ""
        })
        val first = fence
        drawn shouldBe "diagram: graph A"
        labels(v) shouldBe List("Copy")
        fx(all(v).exists(_.isInstanceOf[CodeBlockView])) shouldBe false
        // more of it arrives: drawn again in place
        fx(v.content @= "Before.\n\n```mermaid\ngraph A\n  A --> B\n```")
        (fence eq first) shouldBe true
        drawn shouldBe "diagram: graph A\n  A --> B"
      }
      // taken away, EveryUI draws it as code again
      fx(undo())
      val again = view("```mermaid\ngraph A\n```")
      onScreen(again)(fx(all(again).exists(_.isInstanceOf[CodeBlockView])) shouldBe true)
    }
  }

  "Highlight.languages" should {
    "colour a language the app registers, and one of EveryUI's own its way while it is registered" in restored {
      fx(Highlight.languages("diff").nonEmpty) shouldBe true
      fx(Highlight.languages("ansi").nonEmpty) shouldBe true
      fx(Highlight.languages("prql")) shouldBe None
      val undo = fx(Highlight.languages.register("prql")(c => List(TextRun(c, color = "#ff0000"))))
      fx(Highlight.runs("from t", "prql")) shouldBe List(TextRun("from t", color = "#ff0000"))
      // (a fence's word in another case is the same language)
      fx(Highlight.runs("from t", "PRQL")) shouldBe List(TextRun("from t", color = "#ff0000"))
      fx(undo())
      fx(Highlight.languages("prql")) shouldBe None
      // a diff the app colours itself, in a Markdown code block too
      val diff = fx(Highlight.runs("+a\n-b\n", "diff"))
      fx(Highlight.languages.register("diff")(c => List(TextRun(c))))
      fx(CodeBlockView.runs("+a\n-b\n", "diff")) shouldBe List(TextRun("+a\n-b\n"))
      fx(Highlight.languages.reset())
      fx(Highlight.runs("+a\n-b\n", "diff")) shouldBe diff
    }

    "colour a terminal's escapes as the registered ansi colourer does, whatever the block's language" in restored {
      val escaped = "\u001b[31mred\u001b[0m"
      fx(CodeBlockView.runs(escaped, "console").map(_.text).mkString) shouldBe "red"
      fx(Highlight.languages.register("ansi")(c => List(TextRun("[" + c.length.toString + "]"))))
      fx(CodeBlockView.runs(escaped, "console")) shouldBe List(TextRun("[" + escaped.length.toString + "]"))
    }
  }

  "Theme.monoFamily" should {
    "set code in the app's monospaced face: a code block, a code span, a code field and a log" in restored {
      fx(Theme.monoFamily @= "DejaVu Sans Mono")
      val v = view("Some `code` here.\n\n```\nblock\n```")
      onScreen(v) {
        fx(all(code(v)).collectFirst { case r: RichText => r.font.family() }) shouldBe Some("DejaVu Sans Mono")
        fx(all(v).collect { case r: RichText => r.runs() }.flatten.filter(_.text == "code").map(_.family)) shouldBe
          List("DejaVu Sans Mono")
      }
      fx(TextArea.codeFace) shouldBe "DejaVu Sans Mono"
      fx(LogView.face) shouldBe "DejaVu Sans Mono"
      fx(Theme.monoFamily.reset())
      fx(TextArea.codeFace) shouldBe "Roboto Mono"
    }
  }
}

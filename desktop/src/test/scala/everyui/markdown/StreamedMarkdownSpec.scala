package everyui.markdown

import everyui.component.{Component, Container, RichText, TextView}
import everyui.component.types.TextDirection
import everyui.focus.Focus
import everyui.{FxSpec, ui}

/** Markdown streamed in is what the same words give at once: parsed (`MarkdownStream`, which parses only the last block
  * again and a paragraph's words only from their last settled line end, `Inlines.resume`) as `Markdown.parse` parses
  * every prefix of the words, a character at a time and in tokens of every size; and drawn (`MarkdownView`, whose blocks
  * take their new words in place) as a view made with the words whole draws them, block for block, run for run and size
  * for size. Words with the cases a cut can fall in: a code fence still open and its language arriving a letter at a
  * time, a list going on and gaining items and levels, a table's row arriving in parts, a link and its target split,
  * emphasis and code running over line ends, an autolink and its closing bracket, a quote growing, and words that read
  * right to left. */
class StreamedMarkdownSpec extends FxSpec {
  private val samples = List(
    "The build is green on every platform. I read the failing spec first, then the change that broke it.\n\n" +
      "- `Frames.request` asks only while the window is shown\n- the spec runs on every backend\n\n" +
      "```scala\nif (shown) Platform.nextFrame(step)\n```\n",
    "Some *emphasis that runs\nover a line end* and **strong\nacross** lines, `code that\nwraps` too.\n" +
      "Then a [link that is\nsplit](https://example.com/a \"its\ntitle\") and <https://example.com/b> and " +
      "www.example.com/c.\nAn unclosed `tick and a lone < here\nand *one left open\nto the end",
    "1. first\n2. second\n   - nested one\n   - nested two\n3. third with **bold**\n\n- [ ] a task\n- [x] done\n",
    "| Item | Status |\n| --- | ---: |\n| Changelog | **done** |\n| Release | `pending` |\n| Last | row |\n\nAfter.",
    "> a quote\n> that grows\n>\n> - with a list\n\n# Heading\n\nmore\n\n```\nplain code\n  indented\n",
    "Text with a\nline break, a ~~strike~~ and _under_scores_ and a [ref] link.\n\n[ref]: https://example.com\n",
    "مرحبا بكم في **المحادثة**\nوهذا سطر أطول قليلا\n\nAnd English after.",
    "A paragraph *with* many\nlines\nthat **go**\non and `on`\nand on\n" * 4)

  private def streamed(text: String, size: Int): Vector[Vector[MdBlock]] = {
    val stream = new MarkdownStream
    (size to text.length by size).toVector.appended(text.length).distinct.map { at =>
      stream.update(text.substring(0, at))
      stream.blocks
    }
  }

  "Markdown streamed in" should {
    "parse every prefix as the same words parsed at once, a character at a time and in tokens" in {
      samples.foreach { text =>
        List(1, 3, 6, 17).foreach { size =>
          val cuts = (size to text.length by size).toVector.appended(text.length).distinct
          streamed(text, size).zip(cuts).foreach { case (blocks, at) =>
            withClue(s"cut at $at of ${text.take(30)}... in tokens of $size: ") {
              blocks.toList shouldBe Markdown.parse(text.substring(0, at))
            }
          }
        }
      }
    }

    "draw each block as the same words drawn at once" in {
      samples.foreach { text =>
        List(1, 7).foreach { size =>
          val live = fx(view())
          val whole = fx(view())
          fx {
            ui.children.clear()
            ui.children ++= List(live, whole)
          }
          try {
            var at = 0
            while (at < text.length) {
              at = math.min(text.length, at + size)
              val now = text.substring(0, at)
              fx(live.content @= now)
            }
            fx(whole.content @= text)
            // laid out and measured, as wide and tall as each other, every block and every line
            eventually(drawn(live) == drawn(whole) && live.natural() == whole.natural()) shouldBe true
            withClue(text.take(30) + "... in tokens of " + size + ": ")(fx(drawn(live)) shouldBe fx(drawn(whole)))
          } finally fx {
            ui.children.clear()
            live.dispose()
            whole.dispose()
            Focus.focused @= None
          }
        }
      }
    }
  }

  private def view(): MarkdownView = {
    val v = new MarkdownView("", MarkdownStyle.compact, direction = TextDirection.Auto, measures = true, breaks = true)
    v.size.width @= 520.0
    v
  }

  // what a view draws: each component's kind, place and size, a line's runs and a label's words, in order
  private def drawn(c: Component): List[String] = {
    val own = c match {
      case r: RichText => r.runs().map(_.toString).mkString("|")
      case t: TextView => t.content()
      case _ => ""
    }
    val line = c.kind + " " + c.position.left() + "," + c.position.top() + " " + c.size.width() + "x" +
      c.size.height() + " " + c.visible() + " " + own
    line :: (c match {
      case k: Container => k.children().toList.flatMap(drawn)
      case _ => Nil
    })
  }
}

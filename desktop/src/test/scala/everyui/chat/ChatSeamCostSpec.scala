package everyui.chat

import everyui.FxSpec
import everyui.kit.Highlight
import everyui.markdown.{BlockAction, BlockKind, MarkdownBlock, MdBlock, MdInline}
import reactify.*

/** What the chat's and Markdown's seams cost a transcript, a composer and a Markdown view where the app sets nothing:
  * what each asks of them as it draws a message (its part's decorators, the places over and under its bubble, its
  * tone, how long its component lives), a block (its actions where none apply) and code (its language's colourer), and
  * a composer its row of chips, allocates nothing. */
class ChatSeamCostSpec extends FxSpec {
  private def allocated(f: => Unit): Long = fx {
    val bean = java.lang.management.ManagementFactory.getThreadMXBean.asInstanceOf[com.sun.management.ThreadMXBean]
    val before = bean.getCurrentThreadAllocatedBytes
    f
    bean.getCurrentThreadAllocatedBytes - before
  }

  "The chat's and Markdown's seams with nothing set" should {
    "allocate nothing as they are asked, 200,000 times each" in {
      val (t, c) = fx((new Transcript(Var(Vector.empty[ChatEntry])), new Composer(_ => (), touch = false)))
      val paragraph = new MarkdownBlock(BlockKind.Paragraph, Nil, () => MdBlock.Paragraph(List(MdInline.Text("x"))),
        false)
      var kept = false
      val asks: List[(String, () => Unit)] = List(
        "a message's decorators" -> (() => t.parts.message.all),
        "the places over and under a bubble" -> (() => {
          t.over.items()
          t.under.items()
        }),
        "a bubble's tone" -> (() => kept = t.bubbleTone() eq MessageView.toneOf),
        "an entry's lifecycle" -> (() => kept = t.entryLifecycle().version eq EntryLifecycle.once),
        "a paragraph's actions" -> (() => {
          BlockAction.buttonsOf(BlockAction.codeProvider, paragraph)
          BlockAction.buttonsOf(BlockAction.quoteProvider, paragraph)
        }),
        "a language's colourer" -> (() => Highlight.languages("scala")),
        "a composer's chips" -> (() => c.chips.items()))
      asks.foreach { case (name, ask) =>
        def asked(): Unit = {
          var i = 0
          while (i < 200000) {
            ask()
            i += 1
          }
        }
        // warmed first, and the least of three runs, as SeamCostSpec does
        allocated(asked())
        val bytes = math.min(allocated(asked()), math.min(allocated(asked()), allocated(asked())))
        info(name + ", asked 200,000 times: " + bytes.toString + " bytes allocated")
        withClue(name + ": ")(bytes should be < 512L)
      }
      fx {
        t.dispose()
        c.dispose()
      }
    }
  }
}

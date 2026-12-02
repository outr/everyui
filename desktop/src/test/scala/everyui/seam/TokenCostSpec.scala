package everyui.seam

import everyui.chat.{ActivityView, MessageView, QueueChip, QuickReplies, Transcript, WorkingView}
import everyui.component.{Button, SectionCard}
import everyui.dialog.DialogPanel
import everyui.kit.SearchField
import everyui.list.{RichRow, VirtualList}
import everyui.menu.Menu
import everyui.table.{DataTable, VirtualTable}
import everyui.theme.{Icons, Theme}
import everyui.{Color, FxSpec, Shadow}

/** What the tokens and the kinds' looks cost an app that sets none of them: what a component asks of them as it is made
  * (a corner by role, a padding, a type size, a shadow, an out-of-use opacity, a glyph, a kind's look or a button's
  * style) allocates nothing. */
class TokenCostSpec extends FxSpec {
  private def allocated(f: => Unit): Long = fx {
    val bean = java.lang.management.ManagementFactory.getThreadMXBean.asInstanceOf[com.sun.management.ThreadMXBean]
    val before = bean.getCurrentThreadAllocatedBytes
    f
    bean.getCurrentThreadAllocatedBytes - before
  }

  "The tokens and the looks, with nothing set" should {
    "allocate nothing as they are asked, 200,000 times each" in {
      val shadow = Shadow(0.0, 6.0, 24.0, Color.Black.withAlpha(0.45))
      var sum = 0.0
      val asks: List[(String, () => Unit)] = List(
        "a corner by role" -> (() => sum += Theme.shape().corner(Theme.shape().card, 10.0)),
        "a corner of no role" -> (() => sum += Theme.shape().of(4.0)),
        "a padding" -> (() => sum += Theme.density().of(12.0)),
        "a type size" -> (() => sum += Theme.typeScale().size(Theme.typeScale().small, 13.0)),
        "an out-of-use opacity" -> (() => sum += Theme.dim().of(Theme.dim().disabled, 0.38)),
        "a shadow" -> (() => sum += Theme.elevation().of(shadow).blur),
        "a glyph" -> (() => sum += Icons.close().glyph.length),
        "a button's style" -> (() => sum += Button.defaults.style().ordinal),
        "the kinds' looks" -> (() => sum += SectionCard.defaults.look().pad + Menu.defaults.look().inset +
          DialogPanel.defaults.look().margin + VirtualList.defaults.look().rowHeight +
          VirtualTable.defaults.look().inset + RichRow.defaults.look().blockCorner +
          DataTable.defaults.look().editHeight + SearchField.defaults.look().height),
        "the chat's looks" -> (() => sum += Transcript.defaults.look().side + MessageView.defaults.look().namePoints +
          ActivityView.defaults.look().summaryPoints + WorkingView.defaults.look().namePoints +
          QueueChip.defaults.look().points + QuickReplies.defaults.look().points))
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
      sum should be > 0.0
    }
  }
}

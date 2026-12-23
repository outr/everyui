package everyui.callpage

import everyui.chat.{ChatEntry, MessageHighlight, MessageWords, Participant, Transcript}
import everyui.markdown.MarkdownView
import everyui.render.Platform
import everyui.theme.{Tone, UiScale}
import everyui.ui
import org.scalajs.dom

import scala.scalajs.js

/** `?case=passage` on the call page, for webcheck's PassageCheck: a transcript as wide as a phone (390) of one message
  * with two passages highlighted, the first wrapped over lines with a code span in it, the second in a list. Logs, once
  * it is drawn, each passage's boxes in the page's pixels (`passage boxes <index> <x>,<y>,<width>,<height> ...`), the
  * passage found in the middle of each box (`passage at <index> <found> ...`) and one found beside the words (`passage
  * beside <found>`), then `passage page ready`. `passageWash()` on the window gives the first passage another tone and
  * back, as a hover would. */
object PassagePage {
  private val marks = Vector(
    MessageHighlight("Shall I move the old rows with `migrate --all` before the release goes out to everyone?"),
    MessageHighlight("Keep the flag?", Tone.Info))

  def run(): Unit = {
    val m = ChatEntry.message("m1", Participant("u-ada", "Ada"), self = false, "The tables are ready. " +
      marks(0).text + " It takes an hour, and nobody is stopped meanwhile.\n\n- One more thing\n- Keep the flag? I would.")
    m.highlights @= marks
    val t = new Transcript(reactify.Var(Vector[ChatEntry](m)))
    t.size.width @= 390.0
    t.size.height @= 500.0
    ui.children += t
    val wash: js.Function0[Unit] = () => m.highlights @= m.highlights().updated(0, marks(0).copy(
      tone = if (m.highlights()(0).tone == Tone.Warning) Tone.Success else Tone.Warning))
    dom.window.asInstanceOf[js.Dynamic].passageWash = wash
    find(t, 40)
  }

  // told once the message is drawn: tried again a moment later until it is, `left` more times
  private def find(t: Transcript, left: Int): Unit = Platform.after(0.25, () => {
    val view = MessageWords.markdownOf(t)
    val drawn = view.exists(v => marks.indices.forall(i => v.passageBoxes(i).nonEmpty))
    if (drawn) view.foreach(tell)
    if (drawn || left == 0) Platform.log("passage page ready")
    else find(t, left - 1)
  })

  private def tell(v: MarkdownView): Unit = {
    marks.indices.foreach { i =>
      val boxes = v.passageBoxes(i)
      Platform.log("passage boxes " + i + " " + boxes.map(b => List((v.absoluteLeft + b.x) * UiScale(),
        (v.absoluteTop + b.y) * UiScale(), b.width * UiScale(), b.height * UiScale()).mkString(",")).mkString(" "))
      Platform.log("passage at " + i + " " + boxes.map(b => v.passageAt(b.x + b.width / 2.0, b.y + b.height / 2.0)
        .map(_.toString).getOrElse("none")).mkString(" "))
    }
    Platform.log("passage beside " + v.passageAt(1.0, 1.0).map(_.toString).getOrElse("none"))
  }
}

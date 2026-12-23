package everyui.chat

import everyui.component.{Button, Container}
import everyui.component.types.Semantics
import everyui.event.Pointer
import everyui.focus.Focus
import everyui.markdown.PassageBox
import everyui.theme.Tone
import javafx.scene.input.KeyCode
import reactify.*

/** A message's highlighted passages by their places in its `highlights`, as wide as a phone and in every look: where each
  * is drawn and which is under a point, in EveryUI's Markdown words (`MessageWords.markdownOf`) and in words drawn plain
  * (`MessagePieces.marked`); and something of the app's hung at a passage's end by a words piece, reached by the keys
  * through the message's focus chain (`PieceCtx.stop`). */
class MessagePassageSpec extends LookSpecSupport {
  private val reply: String = "Groups are ready. Shall I start with group 1, the smaller one, before the others are " +
    "looked at? Then the rest. Do you want the old flag kept?"
  // the one that is not there keeps its place, and the last comes first in the words
  private val marks = Vector("Do you want the old flag kept?", "Nowhere to be found",
    "Shall I start with group 1, the smaller one, before the others are looked at?").map(MessageHighlight(_))

  // each passage's boxes, and that the middle of each of its boxes finds it
  private def places(boxes: Int => Vector[PassageBox], at: (Double, Double) => Option[Int]): Unit = {
    boxes(1) shouldBe Vector.empty
    boxes(2).size should be > 1
    boxes(2).head.y should be < boxes(0).head.y + 1.0
    List(0, 2).foreach(i => boxes(i).foreach(b => at(b.x + b.width / 2.0, b.y + b.height / 2.0) shouldBe Some(i)))
    at(1.0, 2.0) shouldBe None
  }

  looks.foreach { case (name, look) =>
    s"A message's passages in $name, as wide as a phone" should {
      "be placed and found by their index in EveryUI's words, and in words drawn plain" in {
        val m = ChatEntry.message("h1", bo, self = false, reply, time = Some(t0))
        fx(m.highlights @= marks)
        val t = transcript(Var[Vector[ChatEntry]](Vector(m)), Some(look), width = phone)
        onScreen(t) {
          settle(t)
          def markdown = MessageWords.markdownOf(view(t, "h1").bubble).get
          eventually(markdown.passageBoxes(0).nonEmpty) shouldBe true
          fx(places(markdown.passageBoxes(_), markdown.passageAt(_, _)))
          fx(MessageView.parts.words.render @= (w => MessagePieces.marked(w)))
          settle(t)
          def plain: Option[MarkedWords] = all(view(t, "h1")).collectFirst { case w: MarkedWords => w }
          eventually(plain.exists(_.passageBoxes(0).nonEmpty)) shouldBe true
          fx(places(plain.get.passageBoxes(_), plain.get.passageAt(_, _)))
        }
      }
    }
  }

  "Something of the app's at a passage's end" should {
    "be hung there by a words piece, reached by the keys and pressed, through the message's focus chain" in {
      var opened = 0
      fx(MessageView.parts.words.decorate("goal") { (w, drawn) =>
        val open = new Button("Open goal", () => opened += 1)
        open.semantics @= Semantics.button("Open goal: keep the old flag")
        val held = new Container
        held.children ++= List(drawn, open)
        held.size.width := drawn.size.width()
        held.size.height := drawn.size.height()
        MessageWords.markdownOf(drawn).foreach { v =>
          val hang = () => v.passageBoxes(0).lastOption.foreach { b =>
            open.position.left @= b.end
            open.position.top @= b.y
          }
          v.passagesFound.attach(_ => hang())
          v.size.height.attach(_ => hang())
          v.size.width.attach(_ => hang())
        }
        w.piece.stop(open)
        held
      })
      val m = ChatEntry.message("h1", bo, self = false, reply, time = Some(t0))
      fx(m.highlights @= marks)
      val t = transcript(Var[Vector[ChatEntry]](Vector(m)), Some(Transcript.looks.bubbles), width = phone)
      try onScreen(t) {
        settle(t)
        val open = onFx(all(view(t, "h1")).collectFirst { case b: Button if words(b).contains("Open goal") => b }.get)
        val markdown = fx(MessageWords.markdownOf(view(t, "h1").bubble).get)
        eventually(markdown.passageBoxes(0).lastOption.exists(b => math.abs(b.end - open.position.left()) < 1.0 &&
          math.abs(b.y - open.position.top()) < 1.0)) shouldBe true
        fx(Pointer.usedAt = -1.0e9)
        fx(t.focus())
        fx(t.list.current @= Some("h1"))
        press(KeyCode.RIGHT)
        eventually(Focus.focused().exists(_ eq open)) shouldBe true
        press(KeyCode.ENTER)
        eventually(opened == 1) shouldBe true
        // another wash for the passage changes nothing of it
        fx(m.highlights @= marks.updated(0, marks(0).copy(tone = Tone.Success)))
        fx(Focus.focused().exists(_ eq open)) shouldBe true
      } finally fx(MessageView.parts.words.reset())
    }
  }
}

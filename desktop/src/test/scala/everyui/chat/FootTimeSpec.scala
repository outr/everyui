package everyui.chat

import everyui.component.Component
import everyui.focus.Focus
import everyui.{FxSpec, ui}
import reactify.*

/** A grouped message's own time at its bubble's trailing foot (`Transcript.footTimes`), on the desktop's real nodes:
  * shown as the group's first shows its time (here dated, the days unnamed), its exact time in a tip, and in its row's
  * name once; not while its words are still arriving, and there once they are whole; in the room its last line leaves
  * or beside its words with no more height, on a line of its own where neither has room; none with the setting off. */
class FootTimeSpec extends FxSpec {
  private val ada = Participant("u-ada", "Ada")
  private val minute = 60000L
  // a time long past: every time is then shown the same however long the spec takes
  private val t0 = 1700000000000L
  private val long = (1 to 60).map(i => "word" + i).mkString(" ")

  private def said(id: String, at: Long, text: String, streaming: Boolean = false): ChatEntry.Message =
    ChatEntry.message(id, ada, self = false, text, time = Some(at), streaming = streaming)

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

  private def settle(t: Transcript): Unit = (1 to 5).foreach(_ => fx(t.list.refresh()))

  private def row(t: Transcript, id: String): ChatRow = t.list.rowAt(t.list.indexOf(id)).get.asInstanceOf[ChatRow]
  private def view(t: Transcript, id: String): MessageView = fx(row(t, id).message.get)
  private def name(t: Transcript, id: String): String = fx(row(t, id).semantics().label)
  private def times(in: String, of: String): Int = in.split(java.util.regex.Pattern.quote(of), -1).length - 1

  "A grouped message" should {
    "show its own time at its bubble's foot, its exact time in a tip and in its name once" in {
      val first = said("a1", t0, "Hello")
      val next = said("a2", t0 + minute, "Short")
      val entries = Var[Vector[ChatEntry]](Vector(first, next))
      val t = fx(new Transcript(entries))
      fx {
        t.dayMarkers @= false
        t.size.width @= 700.0
        t.size.height @= 900.0
      }
      onScreen(t) {
        settle(t)
        // the group's first has its time in its header, and none at its foot
        fx(view(t, "a1").footStamp) shouldBe None
        val v = view(t, "a2")
        val stamp = fx(v.footStamp).get
        eventually(stamp.size.width() > 0.0) shouldBe true
        fx(stamp.content()) shouldBe fx(ChatTime.relative(t0 + minute, t.ticker.now(), dated = true))
        fx(stamp.tooltip()) shouldBe everyui.util.Format.time(t0 + minute)
        fx(stamp.visible()) shouldBe true
        // in the bubble, at its trailing edge, within it
        fx(stamp.parent()).contains(v.bubble) shouldBe true
        fx(stamp.position.left() + stamp.size.width()) should be <= fx(v.bubble.size.width())
        fx(stamp.position.top() + stamp.size.height()) should be <= fx(v.bubble.size.height())
        // a one-line message: beside its words, as tall as a bubble with none
        fx(v.footAt()) shouldBe MessageView.FootBeside
        fx(v.bubble.size.height()) shouldBe fx(view(t, "a1").bubble.size.height()) +- 0.5
        // its time in its name, once (and the first's in its own)
        val spoken = ChatTime.said(t0 + minute, Transcript.clock())
        times(name(t, "a2"), spoken) shouldBe 1
        times(name(t, "a1"), ChatTime.said(t0, Transcript.clock())) shouldBe 1

        // the setting off: no time at the foot, nothing else moved
        fx(t.footTimes @= false)
        settle(t)
        fx(view(t, "a2").footStamp) shouldBe None
        fx(t.footTimes @= true)
        settle(t)
        fx(view(t, "a2").footStamp).nonEmpty shouldBe true
      }
    }

    "not show its time while its words are still arriving, and show it once they are whole" in {
      val first = said("a1", t0, "Hello")
      val reply = said("a2", t0 + minute, "Thinking it", streaming = true)
      val t = fx(new Transcript(Var[Vector[ChatEntry]](Vector(first, reply))))
      fx {
        t.dayMarkers @= false
        t.size.width @= 700.0
        t.size.height @= 900.0
      }
      onScreen(t) {
        settle(t)
        val v = view(t, "a2")
        val stamp = fx(v.footStamp).get
        fx(stamp.visible()) shouldBe false
        fx(v.footAt()) shouldBe MessageView.FootNone
        times(name(t, "a2"), ChatTime.said(t0 + minute, Transcript.clock())) shouldBe 0
        fx {
          reply.text @= "Thinking it over: done."
          reply.streaming @= false
        }
        settle(t)
        eventually(stamp.visible()) shouldBe true
        fx(v.footAt()) should not be MessageView.FootNone
        val spoken = ChatTime.said(t0 + minute, Transcript.clock())
        eventually(times(row(t, "a2").semantics().label, spoken) == 1) shouldBe true
      }
    }

    "take no more height where its last line leaves room, and a line more where it does not" in {
      val first = said("a1", t0, "Hello")
      // wrapped to the bubble's widest, then a short last line: the time in the room it leaves
      val roomy = said("a2", t0 + minute, long + "\n\nThanks")
      // wrapped to the widest to its last line: under it, on a line of its own
      val full = said("a3", t0 + 2 * minute, long + " " + long)
      val t = fx(new Transcript(Var[Vector[ChatEntry]](Vector(first, roomy, full))))
      fx {
        t.dayMarkers @= false
        t.size.width @= 700.0
        t.size.height @= 1400.0
      }
      onScreen(t) {
        settle(t)
        val in = view(t, "a2")
        val under = view(t, "a3")
        eventually(in.footAt() == MessageView.FootIn) shouldBe true
        eventually(under.footAt() == MessageView.FootUnder) shouldBe true
        val (inTall, inWide) = fx((in.bubble.size.height(), in.bubble.size.width()))
        val underTall = fx(under.bubble.size.height())
        val underStamp = fx(under.footStamp.get)
        val line = fx(underStamp.size.height())
        // the stamp under the words' last line, at the trailing edge
        fx(underStamp.position.top() + underStamp.size.height()) should be <= fx(under.bubble.size.height())
        // without the times: the roomy one as tall and as wide, the full one a line shorter
        fx(t.footTimes @= false)
        settle(t)
        fx(view(t, "a2").bubble.size.height()) shouldBe inTall +- 0.5
        fx(view(t, "a2").bubble.size.width()) shouldBe inWide +- 0.5
        val bare = fx(view(t, "a3").bubble.size.height())
        underTall - bare should be >= line
        underTall - bare should be <= line + fx(MessageView.defaults.look().gap) + 0.5
      }
    }
  }
}

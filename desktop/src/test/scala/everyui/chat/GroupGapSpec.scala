package everyui.chat

import everyui.async.Task
import everyui.component.Component
import everyui.focus.Focus
import everyui.{FxSpec, ui}
import reactify.*
import scala.concurrent.duration.DurationInt

/** Which messages lead a group (`Transcript.grouping`, EveryUI's `Grouping.standard` by default): a message by the
  * same author more than the gap after the one straight before it (`Transcript.groupGap`, 5 minutes) leads again, the
  * gap measured between neighbours, never from the group's first; None never parts a run by time; the person's own
  * messages the same. In a transcript on the desktop's real nodes, the rows are grouped again as one is put in between
  * and as earlier ones come in above, and as the rule or its gap changes while shown: a rule of the app's (every
  * message its own group) swapped in, and out again, live. */
class GroupGapSpec extends FxSpec {
  private val ada = Participant("u-ada", "Ada")
  private val me = Participant("u-me", "Me")
  private val minute = 60000L
  // a time long past: every time is then said and shown the same however long the spec takes
  private val t0 = 1700000000000L

  private def said(id: String, who: Participant, at: Long, self: Boolean = false): ChatEntry.Message =
    ChatEntry.message(id, who, self = self, "Words of " + id, time = Some(at))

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

  private def transcript(entries: Var[Vector[ChatEntry]],
                         older: Option[() => Task[Vector[ChatEntry]]] = None): Transcript = {
    val t = fx(new Transcript(entries, older))
    fx {
      // (no day separators: a time near midnight where the spec runs would put one between two messages)
      t.dayMarkers @= false
      t.size.width @= 700.0
      t.size.height @= 900.0
    }
    t
  }

  // whether the entry `id` leads by the transcript, and whether its row's view was drawn leading
  private def leads(t: Transcript, id: String): Boolean = fx {
    val i = t.list.indexOf(id)
    t.leads(i, t.list(i))
  }
  private def drawnLeading(t: Transcript, id: String): Boolean =
    fx(t.list.rowAt(t.list.indexOf(id)).get.asInstanceOf[ChatRow].message.get.ctx.leads)
  // both, for each of `ids`
  private def grouped(t: Transcript, ids: String*): List[Boolean] = {
    val led = ids.toList.map(leads(t, _))
    ids.toList.map(drawnLeading(t, _)) shouldBe led
    led
  }

  "EveryUI's grouping" should {
    "lead again more than the gap after the message before, measured between neighbours" in {
      val gap = Some(5.minutes)
      val a = said("a", ada, t0)
      fx(Grouping.leads(Some(a), said("b", ada, t0 + 6 * minute), gap)) shouldBe true
      fx(Grouping.leads(Some(a), said("c", ada, t0 + 4 * minute), gap)) shouldBe false
      // a chain of 4-minute steps, 20 minutes from its first, is one group
      val chain = (0 to 5).map(i => said("s" + i, ada, t0 + i * 4L * minute))
      chain.sliding(2).foreach(p => fx(Grouping.leads(Some(p(0)), p(1), gap)) shouldBe false)
      // none never parts them by time, and another author always does
      fx(Grouping.leads(Some(a), said("d", ada, t0 + 600 * minute), None)) shouldBe false
      fx(Grouping.leads(Some(a), said("e", me, t0 + minute), gap)) shouldBe true
      // the person's own messages the same
      val mine = said("m", me, t0, self = true)
      fx(Grouping.leads(Some(mine), said("m2", me, t0 + 6 * minute, self = true), gap)) shouldBe true
      fx(Grouping.leads(Some(mine), said("m3", me, t0 + 4 * minute, self = true), gap)) shouldBe false
      // a message with no time is grouped as before
      val untimed = ChatEntry.message("u", ada, self = false, "no time")
      fx(Grouping.leads(Some(a), untimed, gap)) shouldBe false
      // and the standard rule reads every transcript's gap: 5 minutes
      fx(Transcript.defaults.groupGap()) shouldBe Some(5.minutes)
      fx(Grouping.standard(Some(a), said("f", ada, t0 + 6 * minute))) shouldBe true
      fx(Grouping.standard(Some(a), said("g", ada, t0 + 4 * minute))) shouldBe false
    }
  }

  "A transcript" should {
    "part a run by its gap, for everybody else's messages and the person's own" in {
      val entries = Var[Vector[ChatEntry]](Vector(
        said("a1", ada, t0), said("a2", ada, t0 + 4 * minute), said("a3", ada, t0 + 10 * minute),
        said("a4", ada, t0 + 14 * minute), said("a5", ada, t0 + 18 * minute),
        said("m1", me, t0 + 19 * minute, self = true), said("m2", me, t0 + 20 * minute, self = true),
        said("m3", me, t0 + 30 * minute, self = true)))
      val t = transcript(entries)
      onScreen(t) {
        settle(t)
        grouped(t, "a1", "a2", "a3", "a4", "a5", "m1", "m2", "m3") shouldBe
          List(true, false, true, false, false, true, false, true)

        // the gap changed while shown: grouped again
        fx(t.groupGap @= None)
        settle(t)
        grouped(t, "a1", "a2", "a3", "a4", "a5", "m1", "m2", "m3") shouldBe
          List(true, false, false, false, false, true, false, false)
        fx(t.groupGap @= Some(3.minutes))
        settle(t)
        grouped(t, "a1", "a2", "a3", "a4", "a5", "m1", "m2", "m3") shouldBe
          List(true, true, true, true, true, true, false, true)
      }
    }

    "group again the neighbours of a message put in between" in {
      val a1 = said("a1", ada, t0)
      val a2 = said("a2", ada, t0 + 8 * minute)
      val entries = Var[Vector[ChatEntry]](Vector(a1, a2))
      val t = transcript(entries)
      onScreen(t) {
        settle(t)
        grouped(t, "a1", "a2") shouldBe List(true, true)
        // one of hers 4 minutes after the first, and 4 before the second: one group of three
        fx(entries @= Vector(a1, said("b", ada, t0 + 4 * minute), a2))
        settle(t)
        grouped(t, "a1", "b", "a2") shouldBe List(true, false, false)
        // somebody else's in between parts it again
        fx(entries @= Vector(a1, entries()(1), said("x", me, t0 + 5 * minute, self = true), a2))
        settle(t)
        grouped(t, "a1", "b", "x", "a2") shouldBe List(true, false, true, true)
        // and taken out, joined again
        fx(entries @= entries().filterNot(_.id == "x"))
        settle(t)
        grouped(t, "a1", "b", "a2") shouldBe List(true, false, false)
      }
    }

    "group earlier messages come in above by their gaps, the first there was keeping its header" in {
      val entries = Var[Vector[ChatEntry]](Vector(said("n0", ada, t0), said("n1", ada, t0 + minute)))
      var answer: Option[Vector[ChatEntry] => Unit] = None
      val older = () => Task.async[Vector[ChatEntry]](done => answer = Some(done))
      val t = transcript(entries, Some(older))
      onScreen(t) {
        settle(t)
        eventually(answer.nonEmpty) shouldBe true
        // two 4 minutes apart, one 20 minutes after them, and the last 4 minutes after it and 2 before what was first,
        // which keeps its header all the same (nothing that showed moves as history arrives)
        fx(answer.get(Vector(said("o0", ada, t0 - 30 * minute), said("o1", ada, t0 - 26 * minute),
          said("o2", ada, t0 - 6 * minute), said("o3", ada, t0 - 2 * minute))))
        settle(t)
        fx(t.list.indexOf("n0")) shouldBe 4
        grouped(t, "o0", "o1", "o2", "o3", "n0", "n1") shouldBe List(true, false, true, false, true, false)
      }
    }

    "take the app's rule, swapped in and out while shown, by transcript and for every transcript" in {
      val entries = Var[Vector[ChatEntry]](Vector(said("a1", ada, t0), said("a2", ada, t0 + minute),
        said("a3", ada, t0 + 2 * minute)))
      val t = transcript(entries)
      onScreen(t) {
        settle(t)
        grouped(t, "a1", "a2", "a3") shouldBe List(true, false, false)
        // never grouped: every message with its name and time
        val apart: (Option[ChatEntry], ChatEntry) => Boolean = (_, _) => true
        fx(t.grouping @= apart)
        settle(t)
        grouped(t, "a1", "a2", "a3") shouldBe List(true, true, true)
        // the app's rule handed the entry before and the entry, with the app's own data through them
        var asked = List.empty[(Option[String], String)]
        fx(t.grouping @= ((before, entry) => {
          asked = (before.map(_.id), entry.id) :: asked
          entry.id == "a3" || before.isEmpty
        }))
        settle(t)
        grouped(t, "a1", "a2", "a3") shouldBe List(true, false, true)
        asked should contain((Some("a1"), "a2"))
        asked should contain((Some("a2"), "a3"))
        // EveryUI's again
        fx(t.grouping.reset())
        settle(t)
        grouped(t, "a1", "a2", "a3") shouldBe List(true, false, false)
        // every transcript's rule, followed by this one's while it has none of its own
        try {
          fx(Transcript.defaults.grouping @= apart)
          settle(t)
          grouped(t, "a1", "a2", "a3") shouldBe List(true, true, true)
        } finally fx(Transcript.defaults.grouping.reset())
        settle(t)
        grouped(t, "a1", "a2", "a3") shouldBe List(true, false, false)
      }
    }
  }
}

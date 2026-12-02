package everyui.chat

import everyui.component.{Component, Container}
import everyui.focus.Focus
import everyui.render.Platform
import everyui.{FxSpec, ui}
import reactify.*

import scala.concurrent.duration.*

/** How long what a transcript makes for an entry lives (`entryLifecycle`), done app-side as Voidcraft asked, on the
  * desktop's real nodes and a clock the spec keeps: a card put in again under the same id with new content made again
  * where the app says what each was made for (Voidcraft's `ChatState.keyed`, which gave a card a fresh id `<id>~r<n>`
  * to force it), or at once (`remake`); and a card the person typed in kept past `evictAfter` where the app says it is
  * not to be let go (Voidcraft's `InputHolder`, which took its component out before the transcript disposed it), the
  * rest let go as before. Made once per id and let go after `evictAfter`, EveryUI's own, by default. */
class TranscriptLifecycleSpec extends FxSpec {
  private val ada = Participant("u-ada", "Ada")
  @volatile private var time = 1790000000000L
  @volatile private var waits: Vector[(Long, () => Unit)] = Vector.empty

  private def timed[T](test: => T): T = {
    time = 1790000000000L
    waits = Vector.empty
    fx {
      Transcript.clock = () => time
      Transcript.after = (s, f) => waits = waits :+ ((time + math.round(s * 1000.0), f))
    }
    try test finally fx {
      Transcript.clock = () => everyui.util.Clock.real()
      Transcript.after = (s, f) => Platform.after(s, f)
      ui.children.clear()
      Focus.focused @= None
      Transcript.entryLifecycle.reset()
    }
  }

  /** `ms` passed, and each wait due by then run, as its timer would. */
  private def pass(ms: Long): Unit = fx {
    time += ms
    var due = waits.filter(_._1 <= time)
    while (due.nonEmpty) {
      waits = waits.filterNot(w => due.exists(_ eq w))
      due.foreach(_._2())
      due = waits.filter(_._1 <= time)
    }
  }

  /** The cards made, each by what it says, and those let go. */
  private class Made {
    var made: List[(String, Component)] = Nil
    var disposed: List[String] = Nil
    def make(k: String): Component = {
      val c = new Container
      c.size.width @= 300.0
      c.size.height @= 80.0
      made = made :+ (k -> c)
      c.onDispose(() => disposed = disposed :+ k)
      c
    }
    def count(k: String): Int = made.count(_._1 == k)
    def last(k: String): Component = made.filter(_._1 == k).last._2
  }

  private def talk(n: Int): Vector[ChatEntry] =
    (0 until n).toVector.map(i => ChatEntry.message("m" + i, ada, self = false, "Message " + i + " of the conversation."))

  private def transcript(entries: Var[Vector[ChatEntry]]): Transcript = {
    val t = new Transcript(entries)
    t.dayMarkers @= false
    t.size.width @= 700.0
    t.size.height @= 400.0
    t
  }

  private def settle(t: Transcript): Unit = (1 to 5).foreach(_ => fx(t.list.refresh()))
  private def toTop(t: Transcript): Unit = {
    fx(t.list.scrollTop(0.0))
    settle(t)
  }
  private def toBottom(t: Transcript): Unit = {
    fx(t.list.scrollTop(t.list.total))
    settle(t)
  }

  // whether the card `c` shows in its row
  private def shows(t: Transcript, c: Component): Boolean = fx {
    t.list.rowAt(t.list.indexOf("card")) match {
      case Some(r: ChatRow) => r.shown.exists {
        case v: CustomView => v.component eq c
        case _ => false
      }
      case _ => false
    }
  }

  "A transcript's entry lifecycle" should {
    "keep a card made once per id by default, put in again under its id or not" in timed {
      val m = new Made
      val entries = Var(Vector[ChatEntry](ChatEntry.custom("card", () => m.make("first"))))
      val t = fx(transcript(entries))
      fx(ui.children += t)
      settle(t)
      eventually(m.count("first") == 1) shouldBe true
      fx(entries @= Vector(ChatEntry.custom("card", () => m.make("second"))))
      settle(t)
      m.count("second") shouldBe 0
      shows(t, m.last("first")) shouldBe true
    }

    "make a card again, in place, once it is put in again for something else, as the app says (Voidcraft's keyed)" in
      timed {
        val m = new Made
        val entries = Var(Vector[ChatEntry](ChatEntry.custom("card", () => m.make("asked"))) ++ talk(3))
        val t = fx(transcript(entries))
        // what a card was made for: the entry itself, so one put in again under its id is made again
        fx(t.entryLifecycle @= EntryLifecycle(version = e => e))
        fx(ui.children += t)
        settle(t)
        eventually(m.count("asked") == 1) shouldBe true
        // the question answered on another device: the card under the same id, with what it now says
        fx(entries @= Vector[ChatEntry](ChatEntry.custom("card", () => m.make("answered"))) ++ entries().tail)
        settle(t)
        m.count("answered") shouldBe 1
        m.disposed shouldBe List("asked")
        shows(t, m.last("answered")) shouldBe true
        // the same entry again: kept
        fx(entries @= entries() :+ ChatEntry.message("m9", ada, self = false, "And on."))
        settle(t)
        m.count("answered") shouldBe 1
        // and at once, whatever it was made for
        fx(t.remake("card"))
        settle(t)
        m.count("answered") shouldBe 2
        shows(t, m.last("answered")) shouldBe true
        m.disposed shouldBe List("asked", "answered")
      }

    "keep a card the person typed in past evictAfter, the rest let go (Voidcraft's InputHolder)" in timed {
      val m = new Made
      val entries = Var(Vector[ChatEntry](ChatEntry.custom("typed", () => m.make("typed")),
        ChatEntry.custom("card", () => m.make("card"))) ++ talk(40))
      val t = fx(transcript(entries))
      fx {
        t.evictAfter @= Some(10.seconds)
        t.entryLifecycle @= EntryLifecycle(evictable = e => e.id != "typed")
        ui.children += t
      }
      toTop(t)
      eventually(m.count("typed") == 1 && m.count("card") == 1) shouldBe true
      toBottom(t)
      pass(10000L)
      m.disposed shouldBe List("card")
      fx(t.keptNow.keySet) shouldBe Set("typed")
      // back again: the typed card as it was, the other made again
      toTop(t)
      eventually(m.count("card") == 2) shouldBe true
      m.count("typed") shouldBe 1
      // let go once its entry leaves
      fx(entries @= entries().filterNot(_.id == "typed"))
      m.disposed shouldBe List("card", "typed")
    }
  }
}

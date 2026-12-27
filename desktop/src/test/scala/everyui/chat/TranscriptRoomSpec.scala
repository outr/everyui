package everyui.chat

import everyui.component.{Container, TextInput}
import everyui.focus.Focus
import everyui.{FxSpec, ui}
import reactify.*

/** The room of a row at work that went, kept under the last entry where the app says so
  * (`Transcript.keepsWorkingRoom`), on the desktop's real nodes: nothing above moves as the row goes,
  * looked at in the very turn it goes in; what comes or grows there next takes from the room, moving
  * the rest only by what does not fit; a scroll up lets go of the part out of sight; it goes
  * with its entry, with the policy's yes and with the conversation; and by default, everything comes down as the
  * row goes, as it always did. */
class TranscriptRoomSpec extends FxSpec {
  private val ada = Participant("u-ada", "Ada")
  private val helix = Participant("u-helix", "Helix")
  private val near = 0.01

  private def talk(n: Int, prefix: String = "m"): Vector[ChatEntry] =
    (0 until n).toVector.map(i => ChatEntry.message(prefix + i, ada, self = false, "Message " + i + " of it."))

  private def box(height: Double): Container = {
    val c = new Container
    c.size.width @= 300.0
    c.size.height @= height
    c
  }
  private def card(id: String, height: Double = 90.0): ChatEntry = {
    val c = fx(box(height))
    ChatEntry.custom(id, () => c)
  }

  private val short = Working("w", helix, "thinking", 1790000000000L)
  private val tall = short.copy(detail = Some("Reading the build files, then the notes"))
  private val other = Working("v", helix, "reviewing", 1790000000000L)

  /** A conversation of twenty messages and `last`, `working` at work under it, on the screen at its bottom. */
  private def shown(last: ChatEntry, working: Vector[Working] = Vector(short),
                    keeps: Option[ChatEntry => Boolean] = Some(_.id.startsWith("card")))
                   (test: Transcript => Unit): Unit = {
    val t = fx {
      val t = new Transcript(Var(talk(20) :+ last))
      t.dayMarkers @= false
      t.size.width @= 700.0
      t.size.height @= 500.0
      keeps.foreach(k => t.keepsWorkingRoom @= k)
      t.working @= working
      ui.children.clear()
      ui.children += t
      t
    }
    try {
      settle(t)
      eventually(working.forall(w => drawn(t, Grouping.workKey(w.id))) && drawn(t, last.id) && atEnd(t)) shouldBe true
      test(t)
    } finally fx {
      ui.children.clear()
      t.dispose()
      Focus.focused @= None
    }
  }

  // a few turns for the rows to be measured and laid out
  private def settle(t: Transcript): Unit = (1 to 5).foreach(_ => fx(t.list.refresh()))

  private def furthest(t: Transcript): Double = math.max(0.0, t.list.total - t.list.size.height())
  private def atEnd(t: Transcript): Boolean = math.abs(t.list.offset() - furthest(t)) < near
  private def height(t: Transcript, id: String): Double = t.list.heightAt(t.list.indexOf(id))
  private def workHeight(t: Transcript, id: String = "w"): Double = fx(height(t, Grouping.workKey(id)))
  // whether the row for `id` has drawn itself, at the height the list has for it
  private def drawn(t: Transcript, id: String): Boolean = {
    val i = t.list.indexOf(id)
    i >= 0 && t.list.rowAt(i).exists(r => r.size.height() > 0.0 &&
      math.abs(r.size.height() - t.list.heightAt(i)) < near)
  }
  // where the row for `id` is drawn on the screen, down from the transcript's top
  private def place(t: Transcript, id: String): Double =
    t.list.rowAt(t.list.indexOf(id)).map(_.position.top()).getOrElse(Double.NaN)

  /** Where the card is before `change`, straight after it in the same turn, and once all has settled. */
  private def moving(t: Transcript, id: String = "card")(change: => Unit): (Double, Double, Double) = {
    val (before, after) = fx {
      val b = place(t, id)
      change
      (b, place(t, id))
    }
    settle(t)
    (before, after, fx(place(t, id)))
  }
  private def still(t: Transcript, id: String = "card")(change: => Unit): Unit = {
    val (before, after, settled) = moving(t, id)(change)
    after shouldBe before +- near
    settled shouldBe before +- near
  }
  private def room(t: Transcript): Double = fx(t.list.roomBelow)

  "The room of a row at work that went" should {
    "not be kept by default: everything comes down by the row, as it always did" in
      shown(card("card"), keeps = None) { t =>
      val row = workHeight(t)
      val (before, after, settled) = moving(t)(t.working @= Vector.empty)
      after shouldBe before + row +- near
      settled shouldBe before + row +- near
      room(t) shouldBe 0.0
      fx(atEnd(t)) shouldBe true
      fx(t.pin.pinned()) shouldBe true
    }

    "not be kept under an entry the policy says no to" in shown(card("plain")) { t =>
      val row = workHeight(t)
      val (before, _, settled) = moving(t, "plain")(t.working @= Vector.empty)
      settled shouldBe before + row +- near
      room(t) shouldBe 0.0
    }

    "be kept as every transcript's policy says, until one is given its own" in {
      fx(Transcript.defaults.keepsWorkingRoom @= ((_: ChatEntry) => true))
      try shown(card("card"), keeps = None) { t =>
        still(t)(t.working @= Vector.empty)
        room(t) should be > 0.0
      } finally fx(Transcript.defaults.keepsWorkingRoom.reset())
    }

    "be kept under the last entry, nothing moving in the turn it goes, and be no row or new entry" in
      shown(card("card")) { t =>
        val row = workHeight(t)
        val total = fx(t.list.total)
        still(t)(t.working @= Vector.empty)
        room(t) shouldBe row +- near
        fx(t.list.total) shouldBe total +- near
        fx(t.list.count) shouldBe 21
        fx(t.list.keyAt(t.list.count - 1)) shouldBe "card"
        fx(t.pin.unseen()) shouldBe 0
        fx(t.pin.pinned()) shouldBe true
        // the bottom is the end of it, and the jump goes there
        fx(t.list.scrollBy(-300.0))
        fx(t.pin.pinned()) shouldBe false
        fx(t.toLatest())
        fx(atEnd(t)) shouldBe true
      }

    "be where the jump to the newest goes" in shown(card("card")) { t =>
      still(t)(t.working @= Vector.empty)
      val offset = fx(t.list.offset())
      fx(t.toLatest())
      settle(t)
      fx(t.list.offset()) shouldBe offset +- near
      fx(t.list.current()) shouldBe Some("card")
    }

    "be kept, as much of it as shows, near the end and not pinned" in shown(card("card")) { t =>
      val row = workHeight(t)
      fx(t.list.scrollBy(-20.0))
      fx(t.pin.pinned()) shouldBe false
      still(t)(t.working @= Vector.empty)
      room(t) shouldBe (row - 20.0) +- near
      // at the bottom now, as it is where the rows come down to meet it
      fx(t.pin.pinned()) shouldBe true
    }

    "be kept while a field in the last entry is typed into" in {
      val field = fx(new TextInput("Email"))
      val c = fx {
        val c = box(120.0)
        field.position.top @= 40.0
        c.children += field
        c
      }
      shown(ChatEntry.custom("card", () => c)) { t =>
        fx(field.focus())
        fx(t.typing()) shouldBe true
        still(t)(t.working @= Vector.empty)
        room(t) should be > 0.0
      }
    }

    "not be kept where the row was out of sight" in shown(card("card")) { t =>
      fx(t.list.scrollBy(-400.0))
      val offset = fx(t.list.offset())
      fx(t.working @= Vector.empty)
      settle(t)
      room(t) shouldBe 0.0
      fx(t.list.offset()) shouldBe offset +- near
    }

    "be kept for one of several rows, and then for the rest" in shown(card("card"), Vector(short, other)) { t =>
      val first = workHeight(t, "w")
      val second = workHeight(t, "v")
      still(t)(t.working @= Vector(other))
      room(t) shouldBe first +- near
      still(t)(t.working @= Vector.empty)
      room(t) shouldBe (first + second) +- near
    }
  }

  "What comes under the last entry" should {
    "take the room as a row at work comes back as tall as it was" in shown(card("card")) { t =>
      still(t)(t.working @= Vector.empty)
      still(t)(t.working @= Vector(short))
      room(t) shouldBe 0.0 +- near
      still(t)(t.working @= Vector.empty)
      room(t) should be > 0.0
    }

    "move the rest only by what does not fit as a row comes back taller" in shown(card("card")) { t =>
      val row = workHeight(t)
      still(t)(t.working @= Vector.empty)
      val (before, after, settled) = moving(t)(t.working @= Vector(tall))
      val taller = workHeight(t)
      taller should be > row
      after shouldBe before - (taller - row) +- near
      settled shouldBe before - (taller - row) +- near
      room(t) shouldBe 0.0 +- near
      fx(atEnd(t)) shouldBe true
    }

    "leave the rest of the room under a row that comes back shorter" in shown(card("card"), Vector(tall)) { t =>
      val row = workHeight(t)
      still(t)(t.working @= Vector.empty)
      // (nothing moved on the way either: the offset is never set to another)
      var offsets = List.empty[Double]
      val was = fx(t.list.offset())
      val heard = fx(t.list.offset.attach(o => offsets = o :: offsets))
      still(t)(t.working @= Vector(short))
      fx(t.list.offset.reactions -= heard)
      offsets.filter(o => math.abs(o - was) >= near) shouldBe Nil
      val shorter = workHeight(t)
      shorter should be < row
      room(t) shouldBe (row - shorter) +- near
      // and it goes again: all of the room is there
      still(t)(t.working @= Vector.empty)
      room(t) shouldBe row +- near
    }

    "take from the room as a new entry comes, moving nothing where it fits" in shown(card("card")) { t =>
      val row = workHeight(t)
      still(t)(t.working @= Vector.empty)
      val small = card("small", 10.0)
      still(t)(t.entries @= t.entries() :+ small)
      val taken = fx(height(t, "small"))
      taken should be < row
      room(t) shouldBe (row - taken) +- near
      // one that does not fit moves the rest by what is left over
      val large = card("large", 200.0)
      val (before, _, settled) = moving(t)(t.entries @= t.entries() :+ large)
      settled shouldBe before - (fx(height(t, "large")) + taken - row) +- near
      room(t) shouldBe 0.0 +- near
      fx(atEnd(t)) shouldBe true
    }

    "take from the room as the last entry grows" in {
      val c = fx(box(90.0))
      shown(ChatEntry.custom("card", () => c)) { t =>
        val row = workHeight(t)
        still(t)(t.working @= Vector.empty)
        still(t)(c.size.height @= 110.0)
        room(t) shouldBe (row - 20.0) +- near
        val (before, _, settled) = moving(t)(c.size.height @= 310.0)
        settled shouldBe before - (220.0 - row) +- near
        room(t) shouldBe 0.0 +- near
        fx(atEnd(t)) shouldBe true
      }
    }
  }

  "The room" should {
    "stay under an entry put in the last one's place where the policy says yes of it, and go where it says no" in
      shown(card("card")) { t =>
        val row = workHeight(t)
        still(t)(t.working @= Vector.empty)
        val top = fx(place(t, "card"))
        val next = card("card-2")
        fx(t.entries @= t.entries().init :+ next)
        fx(place(t, "card-2")) shouldBe top +- near
        settle(t)
        fx(place(t, "card-2")) shouldBe top +- near
        room(t) shouldBe row +- near
        val done = card("done")
        fx(t.entries @= t.entries().init :+ done)
        settle(t)
        room(t) shouldBe 0.0
        fx(place(t, "done")) shouldBe top + row +- near
        fx(atEnd(t)) shouldBe true
      }

    "go as the policy says no of the entry changed under its id" in {
      val asked = card("card")
      shown(asked, keeps = Some(e => e eq asked)) { t =>
        still(t)(t.working @= Vector.empty)
        room(t) should be > 0.0
        val answered = card("card")
        fx(t.entries @= t.entries().init :+ answered)
        settle(t)
        room(t) shouldBe 0.0
        fx(atEnd(t)) shouldBe true
      }
    }

    "go as what the policy reads says no" in {
      val waiting = fx(Var(true))
      shown(card("card"), keeps = Some(_ => waiting())) { t =>
        still(t)(t.working @= Vector.empty)
        room(t) should be > 0.0
        fx(waiting @= false)
        room(t) shouldBe 0.0
        fx(atEnd(t)) shouldBe true
      }
    }

    "be let go by a scroll up as far as it is out of sight, with no jump, and stop the scroll back at what is left" in
      shown(card("card")) { t =>
        val row = workHeight(t)
        still(t)(t.working @= Vector.empty)
        // (the card's place, not the offset, which a row above drawn at last at its own height changes unseen)
        val at = fx(place(t, "card"))
        fx(t.list.scrollBy(-30.0))
        fx(place(t, "card")) shouldBe (at + 30.0) +- near
        room(t) shouldBe (row - 30.0) +- near
        fx(t.pin.pinned()) shouldBe true
        fx(t.list.scrollBy(1000.0))
        settle(t)
        fx(place(t, "card")) shouldBe (at + 30.0) +- near
        room(t) shouldBe (row - 30.0) +- near
        // past it all: gone, and the transcript let go of the bottom
        fx(t.list.scrollBy(-200.0))
        room(t) shouldBe 0.0
        fx(t.pin.pinned()) shouldBe false
        fx(t.list.scrollBy(1000.0))
        settle(t)
        fx(place(t, "card")) shouldBe (at + row) +- near
        room(t) shouldBe 0.0
      }

    "be gone with the entries, and with another conversation's in their place" in {
      shown(card("card")) { t =>
        still(t)(t.working @= Vector.empty)
        fx(t.entries @= Vector.empty)
        settle(t)
        room(t) shouldBe 0.0
        fx(t.list.total) shouldBe 0.0
      }
      shown(card("card")) { t =>
        still(t)(t.working @= Vector.empty)
        val theirs = card("card-theirs")
        fx(t.entries @= talk(20, "n") :+ theirs)
        settle(t)
        room(t) shouldBe 0.0
        fx(atEnd(t)) shouldBe true
      }
    }

    "be let go as the width changes, and kept at the end as the height does" in shown(card("card")) { t =>
      val row = workHeight(t)
      still(t)(t.working @= Vector.empty)
      fx(t.size.height @= 420.0)
      settle(t)
      room(t) shouldBe row +- near
      fx(atEnd(t)) shouldBe true
      fx(t.size.height @= 560.0)
      settle(t)
      room(t) shouldBe row +- near
      fx(atEnd(t)) shouldBe true
      fx(t.size.width @= 520.0)
      settle(t)
      room(t) shouldBe 0.0
      eventually(atEnd(t)) shouldBe true
    }
  }
}

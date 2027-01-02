package everyui.chat

import everyui.async.Task
import everyui.focus.Focus
import everyui.list.{ListRow, VirtualList}
import everyui.{FxSpec, ui}
import reactify.*

/** What a page of earlier entries costs a long conversation: the page, not the conversation. How tall a row is guessed
  * to be and whether an entry starts a turn are asked of the entries that came and of no other, the separators that were
  * there are bound no more than once, and what shows stays where it is. Counted, never timed. */
class OlderPageSpec extends FxSpec {
  private val ada = Participant("u-ada", "Ada")

  "A page of items put in above a list's" should {
    "ask how tall only its own are guessed to be" in {
      val items = Var((0 until 1000).toVector.map(i => "n" + i))
      var asked = Vector.empty[String]
      val list = fx {
        ui.children.clear()
        val list = new VirtualList[String](items, (k: String) => k, (k: String) => k, 40.0, measuredRows = true)(() =>
          new ListRow[String] { size.height @= 40.0 })
        list.estimate = k => {
          asked = asked :+ k
          50.0
        }
        list.size.width @= 300.0
        list.size.height @= 200.0
        ui.children += list
        list.scrollTop(1000.0)
        list
      }
      try {
        fx(list.total) should be > 40000.0
        fx {
          asked = Vector.empty
          val first = list.keyAt(list.indexAt(list.offset()))
          val y = list.top(list.indexOf(first)) - list.offset()
          items @= (0 until 100).toVector.map(i => "e" + i) ++ items()
          list.top(list.indexOf(first)) - list.offset() shouldBe y +- 0.001
          list.indexOf(first) should be >= 100
        }
        fx(asked.filterNot(_.startsWith("e"))) shouldBe empty
        fx(asked.distinct.size) shouldBe fx(asked.size)
        // and each guess still its own item's: as tall as the rows drawn and those guessed are together
        fx(math.abs(list.total - (0 until list.count).map(i => list.heightAt(i)).sum)) should be < 0.01
      } finally fx {
        ui.children.clear()
        list.dispose()
        Focus.focused @= None
      }
    }
  }

  "A page of earlier entries" should {
    "be all that is asked whether it starts a turn, and leave the turns after it where they are" in {
      val day = 86400000L
      def said(id: String, i: Int): ChatEntry =
        ChatEntry.message(id + i, ada, self = false, "Said " + i, Some(1700000000000L + i * day / 10))
      var answer: Option[Vector[ChatEntry] => Unit] = None
      val entries = Var((1000 until 1300).toVector.map(said("n", _)))
      var asked = Vector.empty[String]
      val t = fx {
        ui.children.clear()
        val t = new Transcript(entries, Some(() => Task.async[Vector[ChatEntry]](done => answer = Some(done))))
        t.size.width @= 800.0
        t.size.height @= 600.0
        t.turnHeader @= Some((e: ChatEntry) => {
          asked = asked :+ e.id
          e match {
            case m: ChatEntry.Message if m.id.endsWith("0") => Some(TurnHeader.of(m))
            case _ => None
          }
        })
        ui.children += t
        t
      }
      try {
        // to the top, where the page is asked for, and back under the start of a turn
        fx(t.list.scrollTop(0.0))
        eventually(answer.nonEmpty) shouldBe true
        fx(t.list.scrollTop(t.list.top(t.list.indexOf("n1013"))))
        fx(t.turn().map(_.id)) shouldBe Some("n1010")
        fx { asked = Vector.empty }
        val reply = answer.get
        answer = None
        fx(reply((900 until 1000).toVector.map(said("o", _))))
        fx(asked.toSet) shouldBe (900 until 1000).map("o" + _).toSet
        fx(asked.size) shouldBe 100
        fx(t.turn().map(_.id)) shouldBe Some("n1010")
        // and a turn of the page's is found in it
        fx(t.list.scrollTop(t.list.top(t.list.indexOf("o955"))))
        fx(t.turn().map(_.id)) shouldBe Some("o950")
      } finally fx {
        ui.children.clear()
        t.dispose()
        Focus.focused @= None
      }
    }
  }
}

package everyui.chat

import everyui.component.Component
import everyui.focus.Focus
import everyui.{FxSpec, ui}
import reactify.*

/** A note with a time (`ChatEntry.Marker.time`), on the desktop's real nodes: its time after its words in the same
  * quiet style, joined by " · ", as a message's is shown and following the clock, its exact time in a tip and in its
  * row's name; a note with none, and a day's separator, as before; and none shown with `Transcript.markerTimes` off. */
class MarkerTimeSpec extends FxSpec {
  private val ada = Participant("u-ada", "Ada")
  // a time long past, and one an hour on: shown the same however long the spec takes
  private val t0 = 1700000000000L
  private val words = "Agent updated from 2.1.356 to 2.1.357 \u00B7 restarted while idle"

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

  "A note" should {
    "show its time after its words, its exact time in a tip, following the clock" in {
      val now = Var(t0 + 3600000L)
      val timed = fx(ChatEntry.marker("n1", words, time = Some(t0)))
      val plain = fx(ChatEntry.marker("n2", words))
      val a = fx(new MarkerView(timed, 600.0, Some(now), dated = true))
      val b = fx(new MarkerView(plain, 600.0, Some(now), dated = true))
      // without the clock, as before
      val c = fx(new MarkerView(timed, 600.0))
      fx(ui.children ++= List(a, b, c))
      try {
        fx(a.words.content()) shouldBe words + " \u00B7 " + ChatTime.relative(t0, now(), dated = true)
        fx(a.words.tooltip()) shouldBe everyui.util.Format.time(t0)
        fx(b.words.content()) shouldBe words
        fx(b.words.tooltip()) shouldBe ""
        fx(c.words.content()) shouldBe words
        // a few minutes after it: "3m", as a message's time is, and on as the clock moves
        fx(now @= t0 + 3L * 60000L)
        fx(a.words.content()) shouldBe words + " \u00B7 " + ChatTime.relative(t0, t0 + 3L * 60000L, dated = true)
        fx(a.words.content()) should endWith(" \u00B7 " + ChatWords.minutesAgo(3L))
      } finally fx {
        ui.children.clear()
        List(a, b, c).foreach(_.dispose())
      }
    }

    "be shown with its time in a transcript, said in its name, and without it with the setting off" in {
      val timed = ChatEntry.marker("n1", words, time = Some(t0 + 60000L))
      val plain = ChatEntry.marker("n2", "Topic renamed: Budget")
      val entries = Var[Vector[ChatEntry]](Vector(ChatEntry.message("m", ada, self = false, "Hi", time = Some(t0)),
        timed, plain))
      val t = fx(new Transcript(entries))
      fx {
        t.size.width @= 700.0
        t.size.height @= 900.0
      }
      onScreen(t) {
        settle(t)
        def shown(id: String): MarkerView = fx(t.list.rowAt(t.list.indexOf(id)).get.asInstanceOf[ChatRow].shown.get)
          .asInstanceOf[MarkerView]
        def name(id: String): String = fx(t.list.rowAt(t.list.indexOf(id)).get.asInstanceOf[ChatRow].semantics().label)
        // (the days named: its time of day alone)
        fx(shown("n1").words.content()) shouldBe words + " \u00B7 " + fx(ChatTime.relative(t0 + 60000L,
          t.ticker.now(), dated = false))
        fx(shown("n1").words.tooltip()) shouldBe everyui.util.Format.time(t0 + 60000L)
        name("n1") shouldBe words + ", " + ChatTime.said(t0 + 60000L, Transcript.clock())
        fx(shown("n2").words.content()) shouldBe "Topic renamed: Budget"
        name("n2") shouldBe "Topic renamed: Budget"
        // the day's separator, a note of the transcript's own with no time, as it was
        val day = fx(t.list(0))
        Grouping.isDay(day) shouldBe true
        fx(t.list.rowAt(0).get.asInstanceOf[ChatRow].shown.get.asInstanceOf[MarkerView].words.content()) shouldBe
          fx(day.asInstanceOf[ChatEntry.Marker].text())

        fx(t.markerTimes @= false)
        settle(t)
        fx(shown("n1").words.content()) shouldBe words
        name("n1") shouldBe words
      }
    }
  }
}

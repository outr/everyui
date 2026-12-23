package everyui.chat

import everyui.component.TextView
import everyui.theme.Theme
import reactify.*

/** The separator naming a day as a part of its own (`TranscriptParts.day`, handed a `DayCtx`), on the desktop's real
  * nodes: drawn the app's way for every day, its words as they stand ("Today", the date) and its day, while the notes
  * between entries stay the marker part's; and while it is left as EveryUI made it, a marker part of the app's still
  * handed the days' separators as before, so one that tests `Grouping.isDay` behaves as it did. */
class DayPartSpec extends LookSpecSupport {
  private val day = 86400000L

  private def talk(): Vector[ChatEntry] = Vector(
    ChatEntry.message("y1", ada, self = false, "Yesterday's words", time = Some(t0 - day)),
    ChatEntry.marker("n1", "Topic renamed", Some(t0 - day + minute)),
    ChatEntry.message("d1", ada, self = false, "Today's words", time = Some(t0)))

  private def days(t: Transcript): Vector[String] =
    fx((0 until t.list.count).flatMap(i => t.list.itemAt(i)).filter(Grouping.isDay).map(_.id).toVector)

  "The day's separator" should {
    "be drawn the app's way for every day, the notes left to the marker part" in {
      var markers: List[String] = Nil
      var handed: List[(String, String)] = Nil
      val t = transcript(Var(talk()), days = true)
      // the day part first: until it is the app's, a day goes to the marker part
      fx(t.parts.day.render @= { (d: DayCtx) =>
        handed = handed :+ (d.day -> d.entry.id)
        new TextView {
          content := "Day: " + d.said()
          color := Theme.text()
        }
      })
      fx(t.parts.marker.decorate("count") { (c, drawn) =>
        markers = markers :+ c.entry.id
        drawn
      })
      onScreen(t) {
        settle(t)
        val ids = days(t)
        ids.size shouldBe 2
        ids.foreach { id =>
          val drawn = words(row(t, id))
          drawn.exists(_.startsWith("Day: ")) shouldBe true
          drawn.find(_.startsWith("Day: ")).get shouldBe "Day: " + fx(t.list.itemAt(t.list.indexOf(id)).get
            .asInstanceOf[ChatEntry.Marker].text())
        }
        handed.map(_._2).toSet shouldBe ids.toSet
        handed.map(_._1).foreach(_ should fullyMatch regex "\\d{4}-\\d{2}-\\d{2}")
        // the note is the marker part's, and the days are not
        markers.toSet shouldBe Set("n1")
        words(row(t, "n1")).exists(_.contains("Topic renamed")) shouldBe true
        // given back, EveryUI's separator again
        fx(t.parts.day.reset())
        settle(t)
        ids.foreach(id => words(row(t, id)).exists(_.startsWith("Day: ")) shouldBe false)
      }
    }

    "go to an app's marker part as before while the day part is EveryUI's" in {
      var seen: List[String] = Nil
      val t = transcript(Var(talk()), days = true)
      fx(t.parts.marker.decorate("days") { (c, drawn) =>
        if (Grouping.isDay(c.entry)) seen = seen :+ c.entry.id
        drawn
      })
      onScreen(t) {
        settle(t)
        val ids = days(t)
        ids.size shouldBe 2
        seen.toSet shouldBe ids.toSet
      }
    }
  }
}

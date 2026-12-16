package everyui.chat

import everyui.{FxSpec, ui}
import reactify.*

/** A note in the transcript (`MarkerView`): on one line a pill, rounded by half its height, with the note's own room
  * about its words; wrapped, a box with a bubble's room (`TranscriptLook.padX`, `padY`) whose corners are a one-line
  * pill's, not half its height, so the first letters of its first and last lines are not cut; and each in turn as the
  * width changes. */
class MarkerWrapSpec extends FxSpec {
  private val long = "Voidcraft reconnected to the relay after the network changed, and the messages written while it " +
    "was away were sent in the order they were written; nothing was lost, and the ones that could not be delivered " +
    "were kept for the next time the relay answers."

  override def beforeAll(): Unit = {
    super.beforeAll()
    onStage()
  }

  override def afterAll(): Unit = {
    fx(ui.children.clear())
    offStage()
    super.afterAll()
  }

  private def note(id: String, text: String): ChatEntry.Marker = {
    val m = new ChatEntry.Marker(id)
    m.text @= text
    m
  }

  private def shown[T](views: MarkerView*)(test: => T): T = {
    fx(ui.children ++= views.toList)
    try test finally fx {
      ui.children.clear()
      views.foreach(_.dispose())
    }
  }

  "A note" should {
    "be a pill on one line, and a box with a bubble's room and a one-line pill's corners once it wraps" in {
      val look = fx(Transcript.defaults.look())
      val width = Var(390.0)
      val short = fx(new MarkerView(note("m-short", "Yesterday"), width()))
      val tall = fx(new MarkerView(note("m-long", long), width()))
      shown(short, tall) {
        eventually(short.pill.size.height() > 0.0 && tall.wraps()) shouldBe true
        // one line: as it was, a pill rounded by half its height with the note's own room
        fx(short.wraps()) shouldBe false
        fx(short.pill.radius()) shouldBe fx(short.pill.size.height() / 2.0) +- 0.01
        fx(short.words.position.left()) shouldBe look.markerPadX
        fx(short.words.position.top()) shouldBe look.markerPadY
        fx(short.pill.size.height()) shouldBe fx(short.words.size.height() + look.markerPadY * 2.0) +- 0.01
        val pillRadius = fx(short.pill.radius())

        // wrapped onto several lines in a phone's width: no rounder than the pill, a bubble's room about the words
        fx(tall.words.size.height()) should be > fx(short.words.size.height() * 2.5)
        fx(tall.pill.radius()) shouldBe pillRadius +- 0.01
        fx(tall.pill.radius()) should be < fx(tall.pill.size.height() / 2.0)
        fx(tall.words.position.left()) shouldBe look.padX
        fx(tall.words.position.top()) shouldBe look.padY
        fx(tall.pill.size.width()) shouldBe fx(tall.words.size.width() + look.padX * 2.0) +- 0.01
        fx(tall.pill.size.height()) shouldBe fx(tall.words.size.height() + look.padY * 2.0) +- 0.01
        // still within the row, centred
        fx(tall.pill.position.left()) should be >= 0.0
        fx(tall.pill.position.left() + tall.pill.size.width()) should be <= 390.0
        fx(tall.size.height()) shouldBe fx(tall.pill.size.height() + look.groupGap * 2.0) +- 0.01

        // wide enough for one line: a pill again
        fx(width @= 4000.0)
        eventually(!tall.wraps()) shouldBe true
        fx(tall.words.size.height()) shouldBe fx(short.words.size.height()) +- 0.5
        fx(tall.pill.radius()) shouldBe fx(tall.pill.size.height() / 2.0) +- 0.01
        fx(tall.words.position.left()) shouldBe look.markerPadX
        fx(tall.words.position.top()) shouldBe look.markerPadY

        // and narrow again: the box once more
        fx(width @= 390.0)
        eventually(tall.wraps()) shouldBe true
        fx(tall.pill.radius()) shouldBe pillRadius +- 0.01
        fx(tall.words.position.left()) shouldBe look.padX
        // the short note never wrapped
        fx(short.wraps()) shouldBe false
        fx(short.pill.radius()) shouldBe pillRadius +- 0.01
      }
    }
  }
}

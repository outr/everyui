package everyui.app

import everyui.Color
import everyui.component.{Container, TextView}
import everyui.kit.{Ring, Spinner}
import everyui.motion.{Keyframe, Track}
import everyui.render.Platform
import everyui.theme.Theme
import everyui.ui
import reactify.*

/** A desktop app's window while its agents work, for what its busy marks cost (`--idleAudit=1`): a rail of ten tiles,
  * `busy=<n>` (6) of them with a working ring over a corner (a 13 px Spinner on a 17 px disc, as Voidcraft's rail draws
  * it), a rounded panel of conversations, `rows=<n>` (3) of them with a 12 px spinner, a transcript in a rounded card,
  * and a bar at the foot with a spinner and "2 working". `ring=1` draws each tile's mark as a `Ring` lit a quarter of
  * the way, turning once a second, where the Spinner's glyph would be. Nothing else moves. */
object SpinnersDemo {
  private val turn: List[Track] = List(Track(Track.Rotation, 1.0, List(Keyframe(0.0, 0.0), Keyframe(1.0, 2.0 * math.Pi))))

  def run(): Unit = {
    def count(name: String, otherwise: Int): Int = Platform.launchArg(name).toIntOption.getOrElse(otherwise)
    val busy = count("busy", 6)
    val busyRows = count("rows", 3)
    val rings = Platform.launchArg("ring") == "1"
    ui.backgroundColor := Theme.background()

    def words(text: String, points: Double, x: Double, y: Double, colour: => Color = Theme.text()): TextView = new TextView {
      content @= text
      font.size @= points
      color := colour
      position.left @= x
      position.top @= y
    }

    // the rail: ten tiles down the window's left edge
    val rail = new Container {
      size.width @= 52.0
      size.height := ui.size.height()
      backgroundColor := Theme.surface()
    }
    for (i <- 0 until 10) {
      val tile = new Container {
        size.width @= 40.0
        size.height @= 40.0
        radius @= 10.0
        position.left @= 6.0
        position.top @= 12.0 + i * 50.0
        backgroundColor := Theme.raised()
        clipsToBox @= Some(false)
      }
      tile.children += words(('A' + i).toChar.toString, 16.0, 14.0, 10.0)
      if (i < busy) {
        val disc = new Container {
          size.width @= 17.0
          size.height @= 17.0
          radius @= 8.5
          backgroundColor := Theme.surface()
          position.left @= 26.0
          position.top @= 26.0
        }
        if (rings) {
          val ring = new Ring(13.0, 2.0, Val(0.25), () => Theme.accent(), () => Theme.muted().withAlpha(0.25))
          ring.position.left @= 2.0
          ring.position.top @= 2.0
          ring.motion @= turn
          disc.children += ring
        }
        else {
          val spin = new Spinner(13.0, () => Theme.accent())
          spin.position.left @= 2.0
          spin.position.top @= 2.0
          disc.children += spin
        }
        tile.children += disc
      }
      rail.children += tile
    }

    // the conversations: a rounded panel of rows, the first selected
    val list = new Container {
      position.left @= 60.0
      position.top @= 8.0
      size.width @= 280.0
      size.height := ui.size.height() - 64.0
      radius @= 12.0
      backgroundColor := Theme.surface()
    }
    for (i <- 0 until 14) {
      val row = new Container {
        position.left @= 8.0
        position.top @= 8.0 + i * 44.0
        size.width @= 264.0
        size.height @= 40.0
        radius @= 8.0
        if (i == 0) backgroundColor := Theme.raised()
      }
      row.children += words("Conversation " + (i + 1), 13.0, 30.0, 4.0)
      row.children += words("The last thing said in it, cut short", 11.0, 30.0, 21.0, Theme.muted())
      if (i < busyRows) {
        val spin = new Spinner(12.0, () => Theme.accent())
        spin.position.left @= 10.0
        spin.position.top @= 14.0
        row.children += spin
      }
      list.children += row
    }

    // the transcript, in a rounded card
    val card = new Container {
      position.left @= 348.0
      position.top @= 8.0
      size.width := ui.size.width() - 356.0
      size.height := ui.size.height() - 64.0
      radius @= 12.0
      backgroundColor := Theme.surface()
    }
    for (i <- 0 until 12)
      card.children += words("A paragraph of the agent's reply, line " + (i + 1) + ", that stands still while the marks turn.",
        14.0, 20.0, 20.0 + i * 28.0)

    // the bar at the foot: a spinner and what is working
    val bar = new Container {
      position.left @= 60.0
      position.top := ui.size.height() - 48.0
      size.width @= 220.0
      size.height @= 36.0
      radius @= 18.0
      backgroundColor := Theme.raised()
    }
    val barSpin = new Spinner(16.0, () => Theme.accent())
    barSpin.position.left @= 14.0
    barSpin.position.top @= 10.0
    bar.children ++= List(barSpin, words("2 working · 1 monitor", 13.0, 40.0, 9.0))

    ui.children ++= List(rail, list, card, bar)
  }
}

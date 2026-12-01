package everyui.app

import everyui.Color
import everyui.chat.{Avatar, ChatTime, Participant, Ticker}
import everyui.component.{Container, ImageView, TextView}
import everyui.component.types.Semantics
import everyui.kit.Spinner
import everyui.render.Platform
import everyui.theme.Theme
import everyui.ui
import reactify.*

/** Voidcraft's desktop window while an agent works, for what it costs to draw (`--idleAudit=1`, `EVERYUI_DEBUG`): a
  * picture filling the window under translucent panels (a rail, a rounded list of conversations, a rounded transcript),
  * a 12 px Spinner on a 14 px disc over a corner of the rail's tile ("An agent is working here"), the working agent's
  * row in the list with a turning ring round its face, and in the transcript the agent at work: its face ringed, its
  * name, how long it has been at it (a second's tick) and a 130 by 28 badge with a spinner; and in the transcript's far
  * corner a pill to jump to the newest message, turning as it loads. `ring=0` leaves the rings out, `far=0` the pill,
  * `tick=0` the ticking time, `busy=0` everything that moves (the window at rest). */
object AgentWorkDemo {
  def run(): Unit = {
    def on(name: String): Boolean = Platform.launchArg(name) != "0"
    val busy = on("busy")
    val rings = busy && on("ring")
    val ticking = busy && on("tick")
    val since = System.currentTimeMillis() - 12000L
    ui.backgroundColor := Theme.background()
    def glass(alpha: Double): Color = Theme.surface().withAlpha(alpha)

    def words(text: => String, points: Double, x: Double, y: Double, colour: => Color = Theme.text()): TextView = new TextView {
      content := text
      font.size @= points
      color := colour
      position.left @= x
      position.top @= y
    }

    // the theme's picture under it all, faded
    val backdrop = new ImageView {
      sizedByPicture @= false
      size.width := ui.size.width()
      size.height := ui.size.height()
      opacity @= 0.6
    }
    everyui.image.Image("/images/poster.jpg").map(loaded => backdrop.image @= loaded).startUnit()

    // the rail: workspace tiles, the first with the working mark over its corner
    val rail = new Container {
      size.width @= 52.0
      size.height := ui.size.height()
      backgroundColor := glass(0.7)
    }
    for (i <- 0 until 8) {
      val tile = new Container {
        size.width @= 36.0
        size.height @= 36.0
        radius @= 10.0
        position.left @= 8.0
        position.top @= 12.0 + i * 46.0
        backgroundColor := Theme.raised()
        clipsToBox @= Some(false)
      }
      tile.children += words(('A' + i).toChar.toString, 15.0, 12.0, 8.0)
      if (i == 0 && busy) {
        val here = new Container {
          size.width @= 14.0
          size.height @= 14.0
          radius @= 7.0
          backgroundColor := Theme.surface()
          position.left @= 27.0
          position.top @= -4.0
          tooltip @= "An agent is working here"
          semantics @= Semantics("status", label = "An agent is working here")
        }
        val spin = new Spinner(12.0, () => Theme.accent())
        spin.position.left @= 1.0
        spin.position.top @= 1.0
        here.children += spin
        tile.children += here
      }
      rail.children += tile
    }

    // the conversations, in a rounded translucent panel: the first is the agent's, its face ringed while it works
    val list = new Container {
      position.left @= 60.0
      position.top @= 8.0
      size.width @= 280.0
      size.height := ui.size.height() - 16.0
      radius @= 12.0
      backgroundColor := glass(0.85)
    }
    val agent = Participant("p-agent", "Claire")
    for (i <- 0 until 14) {
      val row = new Container {
        position.left @= 8.0
        position.top @= 8.0 + i * 48.0
        size.width @= 264.0
        size.height @= 44.0
        radius @= 8.0
        if (i == 0) backgroundColor := Theme.raised()
        clipsToBox @= Some(false)
      }
      val face = new Avatar(if (i == 0) agent else Participant("p-" + i, "Person " + i), 28.0)
      face.position.left @= 8.0
      face.position.top @= 8.0
      if (i == 0 && rings) face.busy @= true
      row.children ++= List(face, words("Conversation " + (i + 1), 13.0, 46.0, 5.0),
        words("The last thing said in it, cut short", 11.0, 46.0, 24.0, Theme.muted()))
      list.children += row
    }

    // the transcript, in a rounded translucent panel, the agent at work at its end
    val card = new Container {
      position.left @= 348.0
      position.top @= 8.0
      size.width := ui.size.width() - 356.0
      size.height := ui.size.height() - 16.0
      radius @= 12.0
      backgroundColor := glass(0.8)
    }
    for (i <- 0 until 10)
      card.children += words("A paragraph of the agent's reply, line " + (i + 1) + ", that stands still while it works.",
        14.0, 20.0, 20.0 + i * 28.0)
    if (busy) {
      val ticker = Ticker.of(card)
      val took: () => String = () => if (ticking) ChatTime.span(ticker.now() - since) else "12s"
      val face = new Avatar(agent, 32.0)
      face.position.left @= 20.0
      face.position.top @= 320.0
      if (rings) face.busy @= true
      val name = words("Claire", 12.5, 64.0, 322.0)
      val time = words(took(), 11.5, 112.0, 323.0, Theme.muted())
      val badge = new Container {
        position.left @= 64.0
        position.top @= 344.0
        size.width @= 130.0
        size.height @= 28.0
        radius @= 14.0
        backgroundColor := Theme.raised().withAlpha(0.9)
      }
      val spin = new Spinner(12.0, () => Theme.accent())
      spin.position.left @= 10.0
      spin.position.top @= 8.0
      badge.children ++= List(spin, words("Working · " + took(), 12.0, 30.0, 6.0))
      card.children ++= List(face, name, time, badge)
      // at the transcript's foot, far from the rest: a pill to jump to the newest message, turning while it loads
      if (on("far")) {
        val jump = new Container {
          position.left := card.size.width() - 180.0
          position.top := card.size.height() - 48.0
          size.width @= 160.0
          size.height @= 32.0
          radius @= 16.0
          backgroundColor := Theme.raised().withAlpha(0.9)
          tooltip @= "Jump to message"
          semantics @= Semantics("button", label = "Jump to message")
        }
        val loading = new Spinner(14.0, () => Theme.accent())
        loading.position.left @= 10.0
        loading.position.top @= 9.0
        jump.children ++= List(loading, words("Jump to message", 12.0, 30.0, 8.0))
        card.children += jump
      }
    }

    ui.children ++= List(backdrop, rail, list, card)
  }
}

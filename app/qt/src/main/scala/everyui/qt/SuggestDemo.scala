package everyui.qt

import everyui.Color
import everyui.chat.{Composer, SendButton}
import everyui.component.{Button, Component, Container}
import everyui.dialog.Dialogs
import everyui.event.PointerEvent
import everyui.keymap.{Chord, Keymap}
import everyui.list.Pointers
import everyui.render.Platform
import everyui.ui

/** `--demo=suggest` (the Qt example only): a rich composer whose suggestion Right takes, for the check that it does
  * after each way the focus can move meanwhile (QtSuggestSpec). In a 900 by 640 window on grey, the composer, placed so
  * the middle of its Send is at `send`; a box that follows a drag as a scrollbar's thumb does, its middle at `thumb`;
  * and a button that opens a dialog with a field to type in, its corner at `opener`. It logs what comes of it, each line
  * `suggest <what>.`, those counted from 1:
  *
  *   `text <was>><is>`   what is written changed
  *   `sent <words>`      a message sent
  *   `took <words>`      a suggestion taken
  *   `front <n>`, `behind <n>`   the window with the system's focus, or without it
  *   `dragged <n>`       a drag of the box ended, and the turns after it
  *   `opened <n>`, `closed <n>`  the dialog up, or closed and the turns after it
  *
  * Its keys: F5 the reply begun (`busy <n>`) or done (`idle <n>`); F6 the next suggestion, "Next <n>", offered
  * (`offered <n>`); F7 the composer out of use for a turn, as a connection lost and found (`used <n>`). */
object SuggestDemo {
  val send: (Int, Int) = (700, 120)
  val thumb: (Int, Int) = (140, 420)
  val opener: (Int, Int) = (300, 400)

  private def made(): Composer = {
    val c = new Composer(d => say("sent " + d.text), onAcceptSuggestion = s => say("took " + s), touch = false, width = 500.0)
    c.emojiPicker @= false
    c.rich @= true
    c
  }

  private def say(what: String): Unit = Platform.log("suggest " + what + ".")

  // said once the turns what just happened left for later are done
  private def settled(what: String): Unit = Platform.later(() => Platform.later(() => say(what)))

  private def sendIn(c: Component): Option[Component] = c match {
    case s: SendButton => Some(s)
    case _ => c.childComponents.iterator.map(sendIn).collectFirst { case Some(s) => s }
  }

  // how far the middle of a composer's Send is from the composer's corner: read from one never in the window
  private def sendOffset(): (Double, Double) = {
    val ruler = made()
    val at = sendIn(ruler).map(s => (s.absoluteLeft + s.size.width() / 2.0, s.absoluteTop + s.size.height() / 2.0))
    ruler.dispose()
    at.getOrElse((0.0, 0.0))
  }

  def run(): Unit = {
    ui.backgroundColor @= Color.fromHex("#808080")
    val (dx, dy) = sendOffset()
    val composer = made()
    composer.position.left @= send._1 - dx
    composer.position.top @= send._2 - dy
    var was = ""
    composer.text.attach { now =>
      say("text " + was + ">" + now)
      was = now
    }

    var drags = 0
    val box = new Container
    box.size.width @= 40.0
    box.size.height @= 80.0
    box.position.left @= thumb._1 - 20.0
    box.position.top @= thumb._2 - 40.0
    box.backgroundColor @= Color.fromHex("#3070e0")
    box.event.pointer.down.attach(e => if (e.button == PointerEvent.PrimaryButton) {
      e.consume()
      Pointers.track(m => box.position.top @= m.y - 40.0, _ => {
        drags += 1
        settled("dragged " + drags)
      })
    })

    var dialogs = 0
    val open = new Button("Rename", () => {
      dialogs += 1
      val mine = dialogs
      Dialogs.prompt("Name", "", "Name").map(_ => settled("closed " + mine)).start()
      settled("opened " + mine)
    })
    open.position.left @= opener._1.toDouble
    open.position.top @= opener._2.toDouble
    ui.children ++= List(composer, box, open)

    var fronts = 0
    var behinds = 0
    Host.onWindow(Ids.WindowFocus, (on, _, _) =>
      if (on != 0.0) {
        fronts += 1
        settled("front " + fronts)
      } else {
        behinds += 1
        settled("behind " + behinds)
      })

    var replies = 0
    var offers = 0
    var lapses = 0
    def key(name: String, id: String)(f: => Unit): Unit =
      Keymap.global.add("suggest." + id, id, Chord.parse(name))(f)
    key("F5", "reply") {
      composer.busy @= !composer.busy()
      if (composer.busy()) replies += 1
      settled((if (composer.busy()) "busy " else "idle ") + replies)
    }
    key("F6", "offer") {
      offers += 1
      composer.suggestion @= Some("Next " + offers)
      settled("offered " + offers)
    }
    key("F7", "lapse") {
      composer.enabled @= false
      Platform.later { () =>
        composer.enabled @= true
        lapses += 1
        settled("used " + lapses)
      }
    }
    composer.focusField()
  }
}

package everyui.callpage

import everyui.component.{Container, Dialog, ScrollContainer, TextView}
import everyui.date.{ClockTime, TimePicker, TimeWheel}
import everyui.event.Flick
import everyui.perf.Quality
import everyui.render.Platform
import everyui.ui
import org.scalajs.dom

import scala.scalajs.js

/** `?case=wheel` on the call page, for webcheck's TimeWheelCheck: a page that scrolls with a time picker at 2:35 PM in
  * it, or, with `&dialog=1`, in a dialog over it whose own body scrolls. Logs `wheel page ready` once it is up. On the
  * window, `wheelState(i)` is the value the wheel `i` (hours, minutes, morning or afternoon) is at, how far it is turned
  * past it, in rows, and whether it spins (1 or 0); `wheelClock(ms)` the time a finger's moves are timed by from
  * then on, so a machine that hands them on late does not change how fast they were; and `wheelPace(p)` how many times slower a spin
  * goes, so that it lasts until it is stopped. */
object WheelPage {
  // room over and under the picker, so what it is in scrolls both ways
  private def room(high: Double): Container = new Container {
    size.width @= 300.0
    size.height @= high
  }

  def run(): Unit = {
    val picker = new TimePicker(reactify.Var(Option(ClockTime(14, 35))), step = 5, twelve = true)
    val page = new ScrollContainer {
      size.width := ui.size.width()
      size.height := ui.size.height()
    }
    val above = room(100.0)
    val below = room(2000.0)
    ui.children += page
    if (Platform.launchArg("dialog") == "1") {
      below.position.top @= 100.0
      page.content.children ++= List(TextView("The page under the dialog", 16.0), below)
      val d = new Dialog("When?")
      d.body.children ++= List(above, picker, room(800.0))
      d.button("OK", () => (), default = true)
      d.open()
    }
    else {
      picker.position.top @= 100.0
      below.position.top := 100.0 + picker.size.height()
      page.content.children ++= List(above, picker, below)
    }
    val wheels: List[TimeWheel] = List(picker.hours, picker.minuteWheel) ++ picker.period.toList
    val state: js.Function1[Int, js.Array[Double]] = i =>
      js.Array(wheels(i).at().toDouble, wheels(i).turned / (wheels(i).size.height() / 3.0),
        if (wheels(i).spinning) 1.0 else 0.0)
    val clock: js.Function1[Double, Unit] = ms => { Flick.ticks = () => ms }
    val pace: js.Function1[Double, Unit] = p => { Quality.pace = p }
    val window = dom.window.asInstanceOf[js.Dynamic]
    window.wheelState = state
    window.wheelClock = clock
    window.wheelPace = pace
    Platform.log("wheel page ready")
  }
}

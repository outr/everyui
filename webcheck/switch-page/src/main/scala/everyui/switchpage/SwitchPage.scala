package everyui.switchpage

import everyui.perf.PerfCounters
import everyui.render.Platform

import scala.scalajs.js as sjs

/** The page webcheck's SwitchCheck drives: a large screen switched between kept workspaces (`SwitchScreen`), with
  * EveryUI's counters on (`everyuiCountersJson`). Through `window.everyuiSwitch`:
  *
  *  - `count()`: how many workspaces;
  *  - `tile(w)`: the middle of workspace `w`'s tile on the page, `[x, y]`, for a press there;
  *  - `current()`: the workspace shown;
  *  - `show(w)`: workspace `w` shown without a press.
  *  - `working(on)`: a bar in the main area moved every frame from now, or still (an agent at work, away from the
  *    pointer).
  *  - `swapTiles()`: the first two tiles change places;
  *  - `over()`: the tiles the pointer is over, by `event.pointer.over`;
  *  - `manyTabs()`: two dozen tabs more opened in the workspace shown, more than its strip shows. */
object SwitchPage {
  def main(args: Array[String]): Unit = {
    PerfCounters.on = true
    PerfCounters.expose()
    val screen = new SwitchScreen
    val api = sjs.Dynamic.literal(
      count = (() => Workspaces.count): sjs.Function0[Int],
      tile = ((w: Int) => {
        val t = screen.tiles(w)
        sjs.Array(t.position.left() + t.size.width() / 2.0, t.position.top() + t.size.height() / 2.0)
      }): sjs.Function1[Int, sjs.Array[Double]],
      current = (() => screen.current): sjs.Function0[Int],
      show = ((w: Int) => screen.show(w)): sjs.Function1[Int, Unit],
      working = ((on: Boolean) => screen.working(on)): sjs.Function1[Boolean, Unit],
      swapTiles = (() => screen.swapTiles()): sjs.Function0[Unit],
      over = (() => sjs.Array(screen.overTiles*)): sjs.Function0[sjs.Array[Int]],
      manyTabs = (() => screen.manyTabs()): sjs.Function0[Unit])
    sjs.Dynamic.global.window.updateDynamic("everyuiSwitch")(api)
    Platform.log("switch page ready")
  }
}

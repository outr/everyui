package everyui.app

import everyui.Color
import everyui.component.{Container, VideoView}
import everyui.layout.GridLayout
import everyui.render.Platform
import everyui.ui
import reactify.*

/** Muted, looping videos (`src=<url>`, `n=` of them, 6) each taken out of their row and put back just after their film
  * began, as a list drawn again from newer data does: `after=<seconds>` from "ready" (0.15), out for `out=<seconds>` (0:
  * put back in the same turn). Each plays on in sight, and a black one is a fault. The ground is white, so a black box
  * shows. Logs `bounce: <i> back` as each is back, and `bounce ok` once all are. */
object BounceDemo {
  def run(): Unit = {
    def number(name: String, otherwise: Double): Double = Platform.launchArg(name).toDoubleOption.getOrElse(otherwise)
    val count = number("n", 6.0).toInt
    val after = number("after", 0.15)
    val out = number("out", 0.0)
    var back = 0
    ui.backgroundColor @= Color.White
    val grid = new Container
    grid.position.top @= 60.0
    grid.size.width := ui.size.width()
    grid.layout @= Some(GridLayout(2, 12.0))
    ui.children += grid
    (0 until count).foreach { i =>
      val row = new Container
      row.size.width @= 160.0
      row.size.height @= 120.0
      val video = new VideoView
      video.muted @= true
      video.loop @= true
      video.playing := video.isActive()
      video.size.width @= 160.0
      video.size.height @= 120.0
      var bounced = false
      video.events { said =>
        if (said.startsWith("ready") && !bounced) {
          bounced = true
          Platform.after(after, () => {
            row.children -= video
            def put(): Unit = {
              row.children += video
              back += 1
              Platform.log("bounce: " + i + " back")
              if (back == count) Platform.log("bounce ok")
            }
            if (out <= 0.0) put() else Platform.after(out, () => put())
          })
        }
      }
      video.source @= Platform.launchArg("src")
      row.children += video
      grid.children += row
    }
  }
}

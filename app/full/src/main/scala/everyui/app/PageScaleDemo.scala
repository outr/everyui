package everyui.app

import everyui.component.{Column, TextView, WebView}
import everyui.file.Files
import everyui.keymap.Keymap
import everyui.kit.ScaleControl
import everyui.render.Platform
import everyui.theme.{Theme, UiScale}
import everyui.ui

/** A page of the web in an app drawn larger or smaller (`UiScale`): the app's own words over the page's of the same
  * size, to be as sharp as each other, and a button in the page that says what was pressed. The page says how wide it is
  * laid out, 320 whatever the size: logs `pagescale ok <size>` where it is, `pagescale <width> wide at <size>` where it
  * is not. `scale=<factor>` to start at a size (1.5), `viewport=<content>` for another viewport tag than
  * `width=device-width, initial-scale=1`, "none" for none. */
object PageScaleDemo {
  private val side = 320.0

  def run(): Unit = {
    ui.backgroundColor := Theme.background()
    UiScale.factor @= Platform.launchArg("scale").toDoubleOption.getOrElse(1.5)
    UiScale.commands(Keymap.global)
    val asked = Platform.launchArg("viewport")
    val viewport = if (asked.isEmpty) "width=device-width, initial-scale=1" else asked
    val tag = if (viewport == "none") "" else "<meta name=\"viewport\" content=\"" + viewport + "\">"
    val words = "Sharp as the app's own words"
    val html = "<!doctype html><html><head><meta charset=\"utf-8\">" + tag +
      "<style>body{margin:0;font:16px sans-serif;background:#fff;color:#111}p{margin:12px}</style></head><body><p>" + words +
      "</p><p><button onclick=\"say('pressed')\">Press</button></p><p id=\"wide\"></p>" +
      "<div style=\"height:900px\"></div><p>The end</p><script>" +
      "function say(s){pageScale.postMessage(s)}" +
      "function wide(){var w=document.documentElement.clientWidth;document.getElementById('wide').textContent=" +
      "w+' wide';say('wide '+w)}addEventListener('resize',wide);addEventListener('load',wide)</script></body></html>"
    val view = new WebView("pageScale")
    view.size.width @= side
    view.size.height @= 200.0
    view.hear { said =>
      if (said.startsWith("wide ")) {
        val wide = said.substring(5).toDoubleOption.getOrElse(0.0)
        Platform.log(if (math.abs(wide - side) <= 1.0) "pagescale ok " + UiScale().toString
          else "pagescale " + wide.toString + " wide at " + UiScale().toString)
      }
      else Platform.log("pagescale " + said)
    }
    view.source @= Files.source(html.getBytes("UTF-8"), "text/html")
    val body = Column(14.0)(new ScaleControl(label = "Size"), TextView(words, 16.0), view)
    body.position.left @= 16.0
    body.position.top @= 16.0
    ui.children += body
  }
}

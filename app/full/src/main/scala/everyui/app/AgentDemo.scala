package everyui.app

import everyui.component.TextView
import everyui.network.{HttpCall, Network, UserAgent}
import everyui.render.Platform
import everyui.theme.Theme
import everyui.ui

/** `demo=agent`: what EveryUI's network client says it is (`UserAgent`), shown and logged (`agent <User-Agent>`), and
  * said to a server of a check's own: a request to `http=<url>` (`agent http <status>`) and a socket opened to
  * `ws=<url>` (`agent socket asked`), which the server reads the headers of. checks' AgentAndroidCheck runs it on an
  * emulator; not on a Roku or an Apple TV (app/full: FullDemos). */
object AgentDemo {
  def run(): Unit = {
    ui.backgroundColor := Theme.background()
    val said = TextView("", 16.0, Theme.text())
    said.content @= "agent " + UserAgent()
    said.position.left @= 16.0
    said.position.top @= 16.0
    ui.children += said
    Platform.log("agent " + UserAgent())
    val http = Platform.launchArg("http")
    if (http.nonEmpty) Network.http(HttpCall("GET", http, timeout = 10.0)).attempt.map { r =>
      Platform.log("agent http " + r.toOption.map(_.status.toString).getOrElse("failed: " + r.toString))
    }.start()
    val ws = Platform.launchArg("ws")
    if (ws.nonEmpty) {
      val socket = Network.webSocket(ws)
      socket.connect().attempt.start()
      Platform.log("agent socket asked")
    }
  }
}

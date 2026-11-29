package everyui.render

import everyui.component.{EmbedGuest, EmbedSite}
import everyui.qt.{Host, Ids}

/** A web guest in a QWebEngineView filling its embed's node: `site`'s page. The guest talks through
  * `everyuiEmbed.connect`, which the layer points at the console once the page has loaded; what the app says before
  * then waits in the layer. */
class QtWebGuest(node: RenderNode, name: String, site: EmbedSite) extends WebGuest {
  val id: String = QtWebGuest.next()
  private var listeners: List[String => Unit] = Nil
  private var released = false

  Host.onNodeEvent(node.sg, Ids.WebMessage, (said, _, text) =>
    if (released) ()
    else if (said == 0.0) listeners.foreach(f => f(text))
    else Platform.log("[embed " + name + "] " + text))
  Host.str("everyui-embed://" + site.name + "/" + site.page.stripPrefix("/") + "?embed=" + id)(u =>
    Host.str(name)(n => WebAbi.eui_web_embed(node.sg, u, n)))

  def send(message: String): Unit = if (!released)
    Host.str("everyuiEmbed.receive(" + EmbedGuest.quote(message) + ")")(s => WebAbi.eui_web_run(node.sg, s))

  def hear(f: String => Unit): Unit = listeners = listeners :+ f

  def focus(on: Boolean): Unit = WebAbi.eui_web_focus(node.sg, if (on) 1 else 0)

  def onFocus(f: Boolean => Unit): Unit = Host.onNodeEvent(node.sg, Ids.WebFocus, (on, _, _) => f(on != 0.0))

  def release(): Unit = if (!released) {
    released = true
    listeners = Nil
    WebAbi.eui_web_release(node.sg)
  }
}

object QtWebGuest {
  private var made = 0

  private def next(): String = {
    made += 1
    "everyui-embed-" + made.toString
  }
}

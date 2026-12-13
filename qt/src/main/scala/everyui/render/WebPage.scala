package everyui.render

import everyui.component.WebDownload

/** A WebView's page (everyui.component.WebView) on Qt WebEngine, where the build has it (`WebGuest.available`: the
  * optional everyui-qt-web, `QtWebPage`): the same web views the embeds' guests are, showing an address of the app's
  * choosing. Without the module a WebView is an empty box (`Platform.webViews` false). */
trait WebPage {
  def source(url: String): Unit
  def agent(agent: String): Unit
  def sandbox(flags: Option[Set[String]]): Unit
  def clear(on: Boolean): Unit
  /** What the page is drawn on where it is not clear (WebView's ground). */
  def ground(colour: everyui.Color): Unit
  def run(script: String): Unit
  def hear(f: String => Unit): Unit
  def hearSandboxed(on: Boolean): Unit
  def ask(id: Int, request: String): Boolean
  def onReply(f: (Int, String) => Unit): Unit
  def onFrames(f: Option[(String, String) => Unit]): Unit
  def onDownload(f: WebDownload => Unit): Unit
  /** Told as the page last shown has finished loading, whether it loaded or not (Qt WebEngine says no first paint). */
  def onLoaded(f: () => Unit): Unit
  def release(): Unit
}

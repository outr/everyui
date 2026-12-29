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
  /** Told the page's address as each navigation of its top document commits (WebView.address). */
  def onAddress(f: String => Unit): Unit
  /** Told as the page takes the keyboard or loses it, the window's own focus going among it (WebView.focusedPage). */
  def onFocus(f: () => Unit): Unit
  /** Whether it has it now. */
  def focused: Boolean
  /** The page given the keyboard, as a press in it gives it (WebView.focusPage). */
  def focus(): Unit
  /** Asked of each navigation of its top document before it is made, true for one the app takes (WebView.stopAt). */
  def stopAt(f: Option[String => Boolean]): Unit
  /** The page in a profile of its own, in memory and gone after it (WebView.fresh), or in the shared one. */
  def fresh(on: Boolean): Unit
  def release(): Unit
}

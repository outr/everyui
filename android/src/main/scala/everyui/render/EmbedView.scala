package everyui.render

import android.content.Context
import android.view.{MotionEvent, View}
import android.webkit.WebView
import everyui.component.{EmbedGuest, EmbedSite}

/** A web guest in a web view of its own (Nodes.embed): `site`'s page, served from the APK's assets on a private https
  * origin (EmbedClient), with no server and no network permission. The guest talks through `EveryUIEmbed`, a
  * JavaScript interface (EmbedBridge); the app talks back by script, once the page has loaded.
  *
  * The render root is scaled by the screen's density (and the size the app is drawn at, everyui.theme.UiScale), and a web
  * view in it would be scaled by the density a second time by its own CSS pixels: so it is laid out that much larger and
  * shrunk back by the same factor (`PagePixels`), which leaves one CSS pixel for one layout unit, whatever size the app is
  * drawn at. The system's own text size is the app's to follow (UiScale does): a web view would enlarge the guest's words
  * by it alone, over lines and boxes measured for their own size, so it is told not to.
  *
  * It takes the platform's focus only while the app's focus is on its embed (`focus`): a focusable web view would
  * otherwise take the first focus Android hands out, and the remote with it. A touch in it asks for the app's focus
  * first (`onFocus`). */
class EmbedView(context: Context, val name: String, site: EmbedSite) extends WebView(context) {
  val id: String = EmbedView.next()
  private var loaded = false
  private var waiting: List[String] = Nil
  private var listeners: List[String => Unit] = Nil
  private var focusListeners: List[Boolean => Unit] = Nil
  private var released = false
  // held here as well as by the web view, which keeps only a weak hold on what it is handed
  private val bridge = new EmbedBridge(this)

  locally {
    // a debug build's guest can be inspected from a desktop browser (chrome://inspect)
    if ((context.getApplicationInfo.flags & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0)
      WebView.setWebContentsDebuggingEnabled(true)
    val settings = getSettings
    settings.setJavaScriptEnabled(true)
    settings.setDomStorageEnabled(true)
    settings.setAllowFileAccess(false)
    settings.setAllowContentAccess(false)
    settings.setTextZoom(100)
    setBackgroundColor(android.graphics.Color.TRANSPARENT)
    setFocusable(false)
    setFocusableInTouchMode(false)
    Host.shrinkPage(this)
    addJavascriptInterface(bridge, "EveryUIEmbed")
    setWebViewClient(new EmbedClient(site, () => {
      loaded = true
      val said = waiting.reverse
      waiting = Nil
      said.foreach(deliver)
      if (!released) PagePixels.of(this).came(guest = true)
    }))
    setWebChromeClient(new android.webkit.WebChromeClient {
      override def onConsoleMessage(m: android.webkit.ConsoleMessage): Boolean = {
        android.util.Log.i("everyui", "[embed " + name + "] " + m.message() + " (" + m.sourceId() + ":" + m.lineNumber() + ")")
        true
      }
    })
    loadUrl(EmbedClient.origin + site.page.stripPrefix("/") + "?embed=" + id)
  }

  /** `message` to the guest, once its page has loaded. */
  def send(message: String): Unit = if (!released) {
    if (loaded) deliver(message) else waiting = message :: waiting
  }

  def hear(f: String => Unit): Unit = listeners = listeners :+ f

  /** What the guest said, on the UI thread. */
  private[render] def said(message: String): Unit = if (!released) listeners.foreach(f => f(message))

  /** The platform's focus into the view as the app's arrives at its embed, and out as it leaves. */
  def focus(on: Boolean): Unit = {
    setFocusable(on)
    setFocusableInTouchMode(on)
    if (on) requestFocus() else if (hasFocus) clearFocus()
  }

  def onFocus(f: Boolean => Unit): Unit = focusListeners = focusListeners :+ f

  override def onTouchEvent(e: MotionEvent): Boolean = {
    if (e.getActionMasked == MotionEvent.ACTION_DOWN && !hasFocus) focusListeners.foreach(f => f(true))
    super.onTouchEvent(e)
  }

  override def onFocusChanged(gained: Boolean, direction: Int, previous: android.graphics.Rect): Unit = {
    super.onFocusChanged(gained, direction, previous)
    if (!gained) focusListeners.foreach(f => f(false))
  }

  /** Done with: the page let go of. */
  def release(): Unit = if (!released) {
    released = true
    listeners = Nil
    focusListeners = Nil
    removeJavascriptInterface("EveryUIEmbed")
    loadUrl("about:blank")
    // out of its window first: a web view destroyed while still in one is not let go of whole
    getParent match {
      case g: android.view.ViewGroup => g.removeView(this)
      case _ => ()
    }
    destroy()
  }

  private def deliver(message: String): Unit =
    evaluateJavascript("everyuiEmbed.receive(" + EmbedGuest.quote(message) + ")", null)
}

object EmbedView {
  private var made = 0

  private def next(): String = {
    made += 1
    "everyui-embed-" + made.toString
  }

  /** How much larger than its layout units `view` is laid out, and so how much it is shrunk back by: a web view's, an
    * embed's or a page's (PagePixels), so the page is as many CSS pixels wide as its box is units; 1 for anything
    * else. */
  def scaleOf(view: View): Double = view match {
    case page: WebView => PagePixels.of(page).laid
    case _ => 1.0
  }

  /** `units` of the app's across `view` (or down it) in the view's own pixels. */
  private[render] def sized(view: View, units: Double, across: Boolean): Int = view match {
    case page: WebView => PagePixels.of(page).sized(units, across)
    case _ => math.max(0L, math.round(units)).toInt
  }
}

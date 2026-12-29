package everyui.render

import everyui.component.{EmbedGuest, WebDownload, WebViewParent}
import everyui.qt.{Host, Ids}

import java.io.File

/** A WebView's page on Qt WebEngine (everyui_qt_web.cpp's `eui_web_page`): a web view in its node, as an embed's guest
  * is, showing the address the app gives it, with Qt WebEngine's PDF viewer on, so a PDF (`Files.source(bytes,
  * "application/pdf")`, a file of the app's own) shows as a browser shows one.
  *
  * The page is lent `<bridge>.postMessage`, and what it posts to its own window goes there too (WebViewParent), by a
  * script run at the start of each of its documents, the top one's alone; it speaks through the console with a mark
  * that script alone knows, so nothing a frame in it logs is taken for the page's words. An ask is posted to the page's
  * window and its reply comes back through the bridge. A sandboxed page is framed, as the web frames it: the view
  * shows a document of the layer's own holding the page in an iframe whose `sandbox` is the flags (an origin of its own
  * without "allow-same-origin", no file but its own), and it is neither told (`run`) nor heard unless the app asks to
  * hear it, when that document hands on what it posts to its parent (`hostScript`) and an ask posted to it; a new window
  * or a top navigation it may make is shown in its frame; downloads with "allow-downloads". What it downloads is saved into a folder of the program's own as it comes and
  * handed to `onDownload`, whose `save()` asks where (the save dialog) and puts it there once it is all in. A security
  * key the page asks for (WebAuthn) is put to the person in a dialog of EveryUI's (`QtWebAuth`). */
class QtWebPage(node: RenderNode, bridge: String) extends WebPage {
  private val mark: String = "\u0001" + QtWebPage.token() + ":"
  private var url = ""
  // the source as the app gave it, which is what its page's address is said to be (`onAddress`)
  private var named = ""
  private var unkept = false
  private var addressed: String => Unit = _ => ()
  private var flags: Option[Set[String]] = None
  private var hearing = false
  private var session = ""
  private var listener: String => Unit = _ => ()
  private var replier: (Int, String) => Unit = (_, _) => ()
  private var frames: Option[(String, String) => Unit] = None
  private var downloader: WebDownload => Unit = _.save()
  private var told: () => Unit = () => ()
  private var focusTold: () => Unit = () => ()
  private var keyed = false
  private var released = false
  // each download as it comes: its file once all in (or None where it failed), and where it is to be saved
  private val files = scala.collection.mutable.Map.empty[Int, Either[Boolean, String]]
  private val targets = scala.collection.mutable.Map.empty[Int, File]

  private def sandboxed: Boolean = flags.nonEmpty
  private def heard: Boolean = !sandboxed || hearing

  Host.onNodeEvent(node.sg, Ids.WebMessage, (kind, _, text) => if (!released) kind.toInt match {
    case 0 => if (heard) listener(text)
    case 2 =>
      val parts = text.split("\n", 3)
      if (parts.length == 3 && parts(0) == session) parts(1).toIntOption.foreach(id => replier(id, parts(2)))
    case 3 =>
      val cut = text.indexOf('\n')
      if (cut > 0 && heard) frames.foreach(f => f(text.substring(0, cut), text.substring(cut + 1)))
    // its page loaded, or not (everyui_qt_web.cpp's `loaded`: "1" or "0", the load asked for last alone), told to the
    // WebView either way, and where the app traces its pages
    case 4 =>
      if (QtWebPage.traced) Platform.log("[webview] " + (if (text == "1") "loaded " else "failed to load ") +
        QtWebPage.said(url, unkept))
      told()
    case _ => ()
  })
  Host.onNodeEvent(node.sg, Ids.WebAddress, (own, _, text) => if (!released) addressed(if (own == 1.0) named else text))
  Host.onNodeEvent(node.sg, Ids.WebFocus, (on, _, _) => if (!released) {
    keyed = on != 0.0
    focusTold()
  })
  Host.onNodeEvent(node.sg, Ids.WebDownload, (number, state, text) => if (!released) downloaded(number.toInt, state.toInt, text))
  /** A security key's request on the page, put to the person in an EveryUI dialog in its window (`QtWebAuth`). */
  private[everyui] val auth: QtWebAuth = new QtWebAuth(everyui.Window.current, (action, value) =>
    if (!released) WebAbi.eui_web_auth(node.sg, action, value))
  Host.onNodeEvent(node.sg, Ids.WebAuth, (state, _, text) => if (!released) auth.heard(state.toInt, text))
  QtWebPage.followScheme()
  WebAbi.eui_web_page(node.sg, mark)
  settle()

  def source(address: String): Unit = {
    named = address.trim
    url = QtWebPage.resolved(named)
    session = QtWebPage.token()
    if (QtWebPage.traced) Platform.log("[webview] loading " + QtWebPage.said(url, unkept))
    WebAbi.eui_web_go(node.sg, url)
  }

  def agent(agent: String): Unit = WebAbi.eui_web_agent(node.sg, agent.trim)

  def sandbox(allowed: Option[Set[String]]): Unit = if (allowed != flags) {
    flags = allowed
    settle()
    reload()
  }

  def clear(on: Boolean): Unit = WebAbi.eui_web_clear(node.sg, if (on) 1 else 0)

  def ground(colour: everyui.Color): Unit =
    WebAbi.eui_web_ground(node.sg, (colour.redInt << 16) | (colour.greenInt << 8) | colour.blueInt)

  def run(script: String): Unit = if (!sandboxed && !released) WebAbi.eui_web_run(node.sg, script)

  def hear(f: String => Unit): Unit = listener = f

  def hearSandboxed(on: Boolean): Unit = if (on != hearing) {
    hearing = on
    if (sandboxed) {
      settle()
      reload()
    }
  }

  def ask(id: Int, request: String): Boolean = if (released || !heard || session.isEmpty) false else {
    WebAbi.eui_web_run(node.sg, "window.postMessage({everyui: 'ask', session: " + EmbedGuest.quote(session) + ", id: " +
      id.toString + ", request: " + EmbedGuest.quote(request) + "}, '*')")
    true
  }

  def onReply(f: (Int, String) => Unit): Unit = replier = f

  def onFrames(f: Option[(String, String) => Unit]): Unit = frames = f

  def onDownload(f: WebDownload => Unit): Unit = downloader = f

  def onLoaded(f: () => Unit): Unit = told = f

  def onAddress(f: String => Unit): Unit = addressed = f

  def onFocus(f: () => Unit): Unit = focusTold = f

  def focused: Boolean = keyed

  def focus(): Unit = if (!released) WebAbi.eui_web_focus(node.sg, 1)

  def stopAt(f: Option[String => Boolean]): Unit = if (!released) {
    Host.onNodeAsked(node.sg, Ids.WebAsk, url => !released && f.exists(stop => stop(url)))
    WebAbi.eui_web_asks(node.sg, if (f.isEmpty) 0 else 1)
  }

  def fresh(on: Boolean): Unit = if (!released) {
    unkept = on
    WebAbi.eui_web_fresh(node.sg, if (on) 1 else 0)
  }

  def release(): Unit = if (!released) {
    released = true
    auth.close()
    listener = _ => ()
    told = () => ()
    focusTold = () => ()
    keyed = false
    addressed = _ => ()
    WebAbi.eui_web_release(node.sg)
  }

  // the sandbox's flags and the document's script given to the layer, for the loads after them
  private def settle(): Unit = {
    val bits = if (!sandboxed) 0 else QtWebPage.flags.zipWithIndex.foldLeft(1) { case (b, (flag, i)) =>
      if (flags.exists(_.contains(flag))) b | (2 << i) else b
    }
    // (a sandboxed page is framed: the script is its host's, which hands on what the page posts to it, where it is heard)
    WebAbi.eui_web_sandbox(node.sg, bits, if (!sandboxed) QtWebPage.script(mark, bridge)
      else if (hearing) QtWebPage.hostScript(mark) else "")
  }

  private def reload(): Unit = if (url.nonEmpty) source(named)

  private def downloaded(number: Int, state: Int, text: String): Unit = state match {
    case 0 =>
      val parts = text.split("\n", -1)
      val (address, suggested, mime) = (parts(0), parts.lift(1).getOrElse(""), parts.lift(2).getOrElse(""))
      val size = parts.lift(3).flatMap(_.toLongOption).filter(_ >= 0L)
      val name = if (suggested.nonEmpty) suggested else WebDownload.name(address, "", mime)
      downloader(new WebDownload(address, name, mime, size, () => FileAccess.chooseSave(name) {
        case None => ()
        case Some(target) =>
          targets(number) = target
          files.get(number).foreach(_ => put(number))
      }))
    case 1 =>
      new File(text).deleteOnExit()
      files(number) = Right(text)
      if (targets.contains(number)) put(number)
    case _ =>
      files(number) = Left(false)
      if (targets.contains(number)) put(number)
  }

  // a download all in, moved where the person chose (off the thread that draws)
  private def put(number: Int): Unit = {
    val target = targets.remove(number)
    files.remove(number) match {
      case Some(Right(path)) => target.foreach { to =>
        Platform.offThread(() => try {
          java.nio.file.Files.copy(new File(path).toPath, to.toPath, java.nio.file.StandardCopyOption.REPLACE_EXISTING)
          new File(path).delete()
          ()
        } catch { case t: Exception => Platform.log("[webview] a download was not saved: " + t.getMessage) })
      }
      case _ => Platform.log("[webview] a download failed")
    }
  }
}

object QtWebPage {
  /** Whether a page's loading is logged (`[webview] loading <address>`, then `[webview] loaded <address>` or `failed to
    * load`), as EVERYUI_QT_WEB_TRACE=1 asks: what a spec reads of a page that never said it was ready (QtWebViewSpec), its
    * address cut to 120 characters (a `data:` page's is long). Off by default: nothing is logged. */
  lazy val traced: Boolean = sys.env.get("EVERYUI_QT_WEB_TRACE").contains("1")

  /** `address` as a trace says it: its first 120 characters; a fresh page's (`WebView.fresh`, a sign-in's), which may hold
    * what is not to be written down, up to its site alone. */
  def said(address: String, fresh: Boolean = false): String =
    if (fresh) "^([a-zA-Z][a-zA-Z0-9+.-]*:)((?://[^/?#@]*)?)(@?)".r.findFirstMatchIn(address)
      .map(m => if (m.group(3).isEmpty) m.group(1) + m.group(2) else m.group(1)).getOrElse("") + "…"   // (no name or password)
    else if (address.length <= 120) address
    else address.substring(0, 120) + "…"

  // The theme's colour scheme (Theme.colorScheme) given to the layer for the documents sandboxed pages are framed in
  // (`eui_web_scheme`), from the first page on and as it changes, as the web's app document declares it: Chromium draws
  // a frame whose scheme is not its embedder's on an opaque canvas of its own, so a clear page of the theme's scheme in
  // a host that declared none was drawn on black (Voidcraft's report of 2026-12-07)
  private var followingScheme = false
  private[render] def followScheme(): Unit = if (!followingScheme) {
    followingScheme = true
    WebAbi.eui_web_scheme(reactify.Val.untracked(everyui.theme.Theme.colorScheme()))
    everyui.theme.Theme.colorScheme.attach(scheme => WebAbi.eui_web_scheme(scheme))
  }

  /** Where a source is read from: an address as it is (`https:`, `http:`, `file:`, `data:`, `Files.source`'s); a
    * site-absolute path (`/pages/help.html`) the app's own file under its assets where it has one, else its server's
    * (`Platform.address`); and a path (`webview.html`) the app's own file under its assets, as on iOS. */
  def resolved(source: String): String =
    if (source.isEmpty || "^[a-zA-Z][a-zA-Z0-9+.-]*:".r.findPrefixOf(source).nonEmpty) source
    else if (source.startsWith("/")) Platform.address(source)
    else Platform.resolvePath(source)

  /** An iframe's sandbox flags, in the order the layer numbers them (everyui_qt_web.cpp's Allow: 2, 4, 8 and on). */
  val flags: List[String] = List("allow-scripts", "allow-same-origin", "allow-forms", "allow-popups", "allow-downloads",
    "allow-modals", "allow-orientation-lock", "allow-pointer-lock", "allow-popups-to-escape-sandbox", "allow-presentation",
    "allow-storage-access-by-user-activation", "allow-top-navigation", "allow-top-navigation-by-user-activation",
    "allow-top-navigation-to-custom-protocols")

  private lazy val random = new java.security.SecureRandom()

  /** Words no one could guess: a page's mark, its session. */
  def token(): String = {
    val bytes = new Array[Byte](12)
    random.nextBytes(bytes)
    bytes.map(b => "%02x".format(b & 0xff)).mkString
  }

  /** What runs at the start of each of a page's top documents, before its own: the bridge lent (its words to the
    * console with the page's mark, a reply to an ask apart), what the page posts to itself handed on to it
    * (WebViewParent), and what a frame in it posts told with the frame's origin. */
  /** What runs at the start of the document a sandboxed page is framed in, where the page is heard: what the page posts
    * to its parent (the host) said with the page's mark (a reply to an ask apart), as the web hears a framed page, and an
    * ask posted to the host handed on to the page; nothing lent the page itself. */
  def hostScript(mark: String): String =
    "(function () { var w = window, m = " + EmbedGuest.quote(mark) + ", say = console.debug.bind(console); " +
      "function page() { var f = document.querySelector('iframe'); return f ? f.contentWindow : null; } " +
      "w.addEventListener('message', function (e) { var d = e.data; " +
      "if (e.source === w) { if (d && d.everyui === 'ask' && page()) page().postMessage(d, '*'); return; } " +
      "if (!page() || e.source !== page()) return; " +
      "if (d && d.everyui === 'reply') { say(m + 'r' + d.session + '\\n' + d.id + '\\n' + " +
      "(typeof d.reply === 'string' ? d.reply : JSON.stringify(d.reply))); return; } " +
      "say(m + 's' + (typeof d === 'string' ? d : JSON.stringify(d))); }); })();"

  def script(mark: String, bridge: String): String =
    "(function () { var w = window, m = " + EmbedGuest.quote(mark) + ", say = console.debug.bind(console); " +
      "var b = { postMessage: function (t) { t = typeof t === 'string' ? t : JSON.stringify(t); " +
      "if (t.indexOf('\"everyui\":\"reply\"') >= 0) { try { var d = JSON.parse(t); if (d && d.everyui === 'reply') { " +
      "say(m + 'r' + d.session + '\\n' + d.id + '\\n' + (typeof d.reply === 'string' ? d.reply : JSON.stringify(d.reply))); " +
      "return; } } catch (e) {} } say(m + 's' + t); } }; " +
      "try { Object.defineProperty(w, " + EmbedGuest.quote(bridge) + ", { value: b }); } catch (e) {} " +
      "w.addEventListener('message', function (e) { if (e.source === w) return; var d = e.data; " +
      "say(m + 'f' + e.origin + '\\n' + (typeof d === 'string' ? d : JSON.stringify(d))); }); })();" +
      WebViewParent.script(bridge)
}

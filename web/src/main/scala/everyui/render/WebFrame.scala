package everyui.render

import org.scalajs.dom
import org.scalajs.dom.html

import scala.scalajs.js
import scala.scalajs.js.typedarray.Uint8Array

/** A page of the web in an `<iframe>` (Nodes.web): the browser is the engine it lends.
  *
  * A page of the app's own origin is told things as the other backends' engines tell it, by running `run`'s script in
  * it (its window's `eval`), and it answers through `<bridge>.postMessage("...")`, an object put on its window as it
  * loads. A page of another origin cannot be reached into, so the two talk only by `window.postMessage`: `run` posts
  * `{everyui: "run", script}` to it, addressed to the origin of `source` alone, for the page to act on the commands
  * it knows and nothing else, and what it posts to its parent (a string, or an object, which is heard as its JSON) is
  * heard as its bridge's messages are. Whatever else posts to the app's window is not heard.
  *
  * A sandboxed page (`sandbox`, the iframe's own attribute) is neither told nor heard, whatever its origin: nothing is
  * lent it, run in it or posted to it, and nothing it posts is heard; unless the app asked to hear it
  * (`hearSandboxed`), when what it posts from this frame alone is heard, and still nothing is lent or run.
  *
  * `ask` posts `{everyui: "ask", session, id, request}` and hears `{everyui: "reply", session, id, reply}` back, the
  * session the one this frame's `source` was given, so a page that is no longer showing is not heard answering. What
  * the frames inside the page post is heard only where the app asked (`nested`), with their origin.
  *
  * HTML the app made (a `blob:` or `data:text/html` address) in a frame sandboxed without `allow-same-origin` is shown
  * through the frame host where the app names one (`WebView.frameHost`): the frame loads the host, a page served with
  * a policy of its own, and the HTML is posted to it to write over itself, so the page's policy, which a blob or data
  * frame would inherit, does not hold it. It is heard and asked as any sandboxed page is, from the same window. */
class WebFrame(val frame: html.IFrame, bridge: String) {
  private var hearing: String => Unit = _ => ()
  private var replying: (Int, String) => Unit = (_, _) => ()
  private var nestedHearing: Option[(String, String) => Unit] = None
  private var origin: String = ""
  private var loaded: Boolean = false
  private var waiting: List[String] = Nil
  private var released: Boolean = false
  private var current: String = ""
  private var sandboxed: Boolean = false
  private var hearsSandboxed: Boolean = false
  private var session: String = ""
  private var told: () => Unit = () => ()
  private var keyed: () => Unit = () => ()
  private var clear: Boolean = false
  private var ground: String = "#000"
  private var flags: Option[Set[String]] = None
  // the token and the HTML of a source shown through the frame host (WebView.frameHost), while it is the one showing
  private var hosted: Option[(String, String)] = None
  // the sources shown through the frame host so far, each loading a document of its own (`?s=<n>` on the host's
  // address): a second source differing only in its fragment would be a navigation within the document the first was
  // written over, which neither loads nor says it is ready, and the old page would stay
  private var hostings: Int = 0

  private val heard: js.Function1[dom.MessageEvent, Unit] = (e: dom.MessageEvent) =>
    if (e.source != null && (e.source eq frame.contentWindow) && fromHost(e)) ()
    else if (e.source != null && (e.source eq frame.contentWindow)) {
      val fromPage = if (sandboxed) hearsSandboxed && (e.origin == "null" || e.origin == origin) else e.origin == origin
      if (fromPage) said(e.data.asInstanceOf[js.Any])
    }
    else if (e.source != null && !released) nestedHearing.foreach { f =>
      if (inside(e.source.asInstanceOf[js.Dynamic])) f(e.origin, text(e.data.asInstanceOf[js.Any]))
    }

  frame.addEventListener("load", (_: dom.Event) => if (origin.nonEmpty) {
    loaded = true
    lend()
    val scripts = waiting.reverse
    waiting = Nil
    scripts.foreach(run)
    // (and the WebView told, after what waited for it: its `loaded`, and its ground no longer the theme's)
    // (the frame host's own load is not the page's: it says when it has shown the HTML, `fromHost`)
    if (!released && hosted.isEmpty) told()
  })
  dom.window.addEventListener("message", heard)

  /** Show this address: HTML the app made through the frame host, where it has one and the frame is sandboxed for it
    * (`WebView.framed`), anything else as it is. */
  def source(url: String): Unit = if (url.trim.nonEmpty) {
    current = url.trim
    loaded = false
    hosted = None
    session = java.lang.Long.toString((math.random() * 1.0e12).toLong, 36)
    val host = everyui.component.WebView.frameHost
    if (everyui.component.WebView.framed(current, flags, host)) throughHost(current, host.get.trim, session)
    else open(current)
  }

  private def open(url: String): Unit = {
    origin = new dom.URL(url, dom.document.baseURI).origin
    frame.src = url
    early(600)
  }

  // The HTML read from its address (the page's own blob, or the data: address) here, then the frame host loaded with
  // a token in its fragment, which never goes to the server and which nothing but this frame's address carries, and
  // handed the HTML as it says it is ready (`fromHost`): the HTML never leaves the device, and runs under the frame
  // host's policy, not the page's. What is not HTML, or cannot be read, is loaded as it is.
  private def throughHost(url: String, host: String, asked: String): Unit = {
    origin = ""
    def still: Boolean = session == asked && !released
    def plainly(why: String): Unit = if (still) {
      Platform.log("[web] shown as it is, not through the frame host: " + why)
      open(url)
    }
    dom.fetch(url).`then`[Unit]((r: dom.Response) => {
      val kind = Option(r.headers.get("Content-Type")).map(_.toString.trim.toLowerCase).getOrElse("")
      if (!r.ok) plainly("status " + r.status.toString)
      else if (kind.nonEmpty && !kind.startsWith("text/html")) plainly("it is " + kind)
      else {
        r.text().`then`[Unit]((html: String) => if (still) {
          val bytes = new Uint8Array(16)
          js.Dynamic.global.crypto.getRandomValues(bytes)
          val token = (0 until bytes.length).map(i => Integer.toHexString(0x100 | bytes(i).toInt).substring(1)).mkString
          hosted = Some(token -> html)
          val shell = new dom.URL(WebAssets.url(host), dom.document.baseURI)
          origin = shell.origin
          hostings += 1
          shell.search = WebFrame.counted(shell.search, hostings)
          shell.hash = token
          frame.src = shell.href
        }, js.defined((e: Any) => plainly(String.valueOf(e))): js.UndefOr[js.Function1[Any, Unit]])
        ()
      }
    }, js.defined((e: Any) => plainly(String.valueOf(e))): js.UndefOr[js.Function1[Any, Unit]])
  }

  // The frame host saying it is ready for its HTML (again, where the frame has loaded again) or that it has shown it:
  // its own token tells it from whatever else the frame posts, as the HTML, written over the host, posts from the same
  // window. Handed the HTML to "*", as a frame of no origin of its own can be addressed no other way: the token says
  // the window asking is the frame host this frame was given.
  private def fromHost(e: dom.MessageEvent): Boolean = hosted match {
    case Some((token, html)) if e.origin == "null" && js.typeOf(e.data) == "object" && e.data != null =>
      val d = e.data.asInstanceOf[js.Dynamic]
      val asking = (d.token: Any) == token
      if (asking && (d.everyuiFrame: Any) == "ready") {
        frame.contentWindow.postMessage(js.Dynamic.literal(everyuiFrame = "show", token = token, html = html), "*")
        true
      }
      else if (asking && (d.everyuiFrame: Any) == "shown") {
        loaded = true
        if (!released) told()
        true
      }
      else false
    case _ => false
  }

  // the bridge lent as soon as the page loading has a window of its own, looked for a frame at a time until it has
  // loaded (for `frames` at most), so what the page says before then is heard too; a script run as the page is read
  // may still be earlier than that
  private def early(frames: Int): Unit = if (!loaded && !released && frames > 0) {
    ownWindow.foreach { w =>
      if (w.location.href != "about:blank" && js.isUndefined(w.asInstanceOf[js.Dynamic].selectDynamic(bridge))) lend()
    }
    dom.window.requestAnimationFrame(_ => early(frames - 1))
  }

  def hear(f: String => Unit): Unit = hearing = f

  /** Told each time the page in the frame has loaded (its `load`): about:blank, which the frame holds before a source
    * and once let go, is not told. */
  def onLoaded(f: () => Unit): Unit = told = f

  /** Told when its page may have taken the keyboard or lost it (`focused`), as `FrameFocus` looks. */
  def onFocus(f: () => Unit): Unit = {
    keyed = f
    if (!released) FrameFocus.watch(this)
  }

  /** Whether its page has the keyboard: the frame is the app's page's focused element, and the browser's window has the
    * system's focus (left for another, the frame stays the focused element for when it is back). */
  def focused: Boolean = !released && (dom.document.activeElement eq frame) && dom.document.hasFocus()

  /** Its page given the keyboard, as a press in it gives it: the frame made the app's page's focused element, which the
    * browser takes for its page's focus whatever its origin (a page of another cannot ask for it). After the key being
    * pressed, where one is, so that the page is not typed the key that gave it the keyboard. */
  def focus(): Unit = RenderNode.afterKey(() => if (!released) {
    frame.asInstanceOf[js.Dynamic].focus(js.Dynamic.literal(preventScroll = true))
    FrameFocus.placed()
  })

  /** Said by `FrameFocus`: look again. */
  private[render] def focusLooked(): Unit = keyed()

  /** The frame drawn clear (`on`), so a transparent page shows what is behind it, or on its ground (`drawOn`). */
  def drawClear(on: Boolean): Unit = {
    clear = on
    paint()
  }

  /** What the frame is drawn on where it is not clear, a colour of CSS's. */
  def drawOn(colour: String): Unit = {
    ground = colour
    paint()
  }

  private def paint(): Unit = frame.style.background = if (clear) "transparent" else ground

  /** What a sandboxed page posts from this frame heard as well (`on`), though nothing is lent it or run in it. */
  def hearSandboxed(on: Boolean): Unit = hearsSandboxed = on

  /** The replies to `ask`, by the id each was asked with. */
  def hearReplies(f: (Int, String) => Unit): Unit = replying = f

  /** What the frames inside the page post, with the origin of each, heard by `f`; None hears them no more. */
  def nested(f: Option[(String, String) => Unit]): Unit = nestedHearing = f

  /** The frame sandboxed with `flags` allowed (None: not at all), and the page loaded again where it shows one, as a
    * browser only honours the attribute as the frame navigates. */
  def sandbox(flags: Option[Set[String]]): Unit = {
    val was = Option(frame.getAttribute("sandbox"))
    val now = flags.map(_.toList.sorted.mkString(" "))
    this.flags = flags
    sandboxed = flags.nonEmpty
    now match {
      case Some(s) => frame.setAttribute("sandbox", s)
      case None => frame.removeAttribute("sandbox")
    }
    if (was != now && current.nonEmpty && !released) source(current)
  }

  /** Say something to the page: run in it where it is the app's own origin, posted to it where it is not; kept until
    * it has loaded. */
  def run(script: String): Unit =
    if (sandboxed) ()
    else if (!loaded) waiting = script :: waiting
    else ownWindow match {
      case Some(w) =>
        try w.asInstanceOf[js.Dynamic].applyDynamic("eval")(script)
        catch { case e: Throwable => Platform.log("[web] a script in the page failed: " + e.getMessage) }
      case None =>
        val window = frame.contentWindow
        if (window != null && origin != "null") window.postMessage(js.Dynamic.literal(everyui = "run", script = script), origin)
    }

  /** Ask the page `request`, posted to it as `{everyui: "ask", session, id, request}`, whatever its origin: a sandboxed
    * page only where it is heard (`hearSandboxed`), and then to any origin, since it has none of its own. False where
    * it could not be posted (no page, or one sandboxed and not heard). */
  def ask(id: Int, request: String): Boolean = {
    val window = frame.contentWindow
    if (released || window == null || current.isEmpty || (sandboxed && !hearsSandboxed)) false
    else {
      val to = if (sandboxed || origin == "null") "*" else origin
      window.postMessage(js.Dynamic.literal(everyui = "ask", session = session, id = id, request = request), to)
      true
    }
  }

  /** Done with: the page is let go (what it plays stops with it) and the app's window stops listening for it. */
  def release(): Unit = {
    // the keys back to the app's page: kept in the frame, or with it in nothing once it goes, none would reach it
    if (focused) {
      frame.blur()
      dom.window.focus()
    }
    released = true
    dom.window.removeEventListener("message", heard)
    FrameFocus.unwatch(this)
    hearing = _ => ()
    told = () => ()
    keyed = () => ()
    replying = (_, _) => ()
    nestedHearing = None
    waiting = Nil
    hosted = None
    origin = ""
    frame.src = "about:blank"
  }

  // the page's window, where it is the app's own origin: reaching another's document is refused (a SecurityError)
  private def ownWindow: Option[dom.Window] = {
    val w = frame.contentWindow
    try if (w != null && w.document != null) Some(w) else None
    catch { case _: Throwable => None }
  }

  // whether `source` is a window inside the page's, at any depth: a window's parent may be read whatever its origin
  private def inside(source: js.Dynamic): Boolean = {
    val page = frame.contentWindow.asInstanceOf[js.Dynamic]
    var at = source
    var depth = 0
    var found = false
    while (!found && depth < 16 && at != null && !js.isUndefined(at)) {
      val up = try at.parent catch { case _: Throwable => null }
      if (up == null || js.isUndefined(up) || (up eq at)) at = null
      else {
        found = up eq page
        at = up
      }
      depth += 1
    }
    found && page != null
  }

  // the bridge put on the page's window, where the page is the app's own; a page loading has a new window, so again
  // each time it loads
  private def lend(): Unit = if (!sandboxed) ownWindow.foreach { w =>
    val say: js.Function1[js.Any, Unit] = (message: js.Any) => said(message)
    w.asInstanceOf[js.Dynamic].updateDynamic(bridge)(js.Dynamic.literal(postMessage = say))
    // the mouse's back and forward buttons over it are the app's, as over the page
    NavButtons.listen(w)
    // and its focus coming and going, which the app's own page is not always told of
    FrameFocus.listen(w)
  }

  // a reply to `ask` (an object, or its JSON) goes to whatever asked, where it is this page's; anything else is heard
  private def said(message: js.Any): Unit = {
    val data: js.Any =
      if (js.typeOf(message) == "string" && message.asInstanceOf[String].startsWith("{\"everyui\":\"reply\""))
        try js.JSON.parse(message.asInstanceOf[String]) catch { case _: Throwable => message }
      else message
    val d = data.asInstanceOf[js.Dynamic]
    if (js.typeOf(data) == "object" && data != null && (d.everyui: Any) == "reply") {
      val id = d.id.asInstanceOf[js.Any]
      if ((d.session: Any) == session && js.typeOf(id) == "number")
        replying(id.asInstanceOf[Double].toInt, text(d.reply.asInstanceOf[js.Any]))
    }
    else hearing(text(message))
  }

  private def text(message: js.Any): String =
    if (js.typeOf(message) == "string") message.asInstanceOf[String]
    else if (js.isUndefined(message)) ""
    else js.JSON.stringify(message)
}

object WebFrame {
  /** The frame host's query (`search`, a URL's, with its `?` or empty) with the count of the source it shows put on
    * it, `s=<n>`, after whatever the host's address already asked: each source a document of its own. */
  def counted(search: String, n: Int): String = {
    val asked = search.stripPrefix("?")
    "?" + (if (asked.isEmpty) "" else asked + "&") + "s=" + n.toString
  }
}

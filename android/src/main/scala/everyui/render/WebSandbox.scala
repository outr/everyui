package everyui.render

import android.webkit.{CookieManager, WebResourceResponse, WebView}

/** A page of the web's sandbox here (`everyui.component.WebView.sandbox`): Android's WebView has no `sandbox`, so the
  * nearest its settings come to an iframe's, put on as the view loads its page (and the page loaded again as they
  * change, since a setting goes with the loads after it).
  *
  * Sandboxed at all, the page has no bridge (`bridge` taken off the window, and `run` does nothing) unless the app
  * asked to hear it (`hear`), when the bridge is all it is lent; no files or content of the device (file and content
  * access off), no geolocation and no third-party cookies, and links that would hand the device something other than
  * a page (`intent:`, `market:`, `file:`, `content:`…) go nowhere (SandboxClient). Then by its flags: script runs
  * only with "allow-scripts"; DOM storage (localStorage, sessionStorage) is there only with "allow-same-origin"; a
  * form posted (the page's own POST) is refused without "allow-forms"; and a new window (`window.open`,
  * `target="_blank"`) opens nowhere without "allow-popups", where with it it replaces the page, as it does
  * unsandboxed; and what it downloads is saved only with "allow-downloads" (PageDownloads).
  *
  * Framed, as the web frames it (0.1.80): the view shows a document of EveryUI's own (at
  * `https://everyui-sandbox.invalid/`, or `http:` for an `http:` page, which a secure document may not frame; nothing is fetched from it, SandboxClient
  * answers it) holding the page in an iframe whose `sandbox` is the flags, exactly, so Chromium keeps the page apart
  * as a browser does: an origin of its own (`null`) without "allow-same-origin", so no cookies, no storage, nothing of
  * the app's; no script without "allow-scripts"; forms, popups and top navigation only as their flags allow. A page of
  * the app's own (an asset) or a `Files.source`'s is served to the frame by SandboxClient under the framing document's
  * address, so its own relative files come with it and it reads no other file. A new window or a top navigation the
  * page may make is shown in its frame, sandboxed still. Heard, what it posts to its parent is handed to the bridge by
  * the framing document, and an ask posted to it handed on to the page. */
class WebSandbox(view: WebView, bridge: String, bridgeObject: AnyRef) {
  private val settings = view.getSettings
  // as the view was made, to go back to unsandboxed
  private val fileAccess = settings.getAllowFileAccess
  private val contentAccess = settings.getAllowContentAccess
  private val thirdParty = CookieManager.getInstance().acceptThirdPartyCookies(view)
  private var source: String = ""
  @volatile private var flags: Option[Set[String]] = None
  private var hearing: Boolean = false
  // unsandboxed, its links stay in the view, as they do once a sandbox is taken off: a web view with no client of its
  // own hands every link (and so every download) to the system's browser, and the app is left; the client tells what
  // the page shows as it comes (PageClient)
  view.setWebViewClient(new PageClient(this))
  // its framing document in the theme's colour scheme, as it changes (`declareScheme`)
  WebSandbox.follow(this)

  /** Whether the page is sandboxed: told nothing, and heard only where the app asked (`hear`). */
  def sandboxed: Boolean = flags.nonEmpty

  /** Whether what the page says is heard: unsandboxed, or sandboxed and heard all the same. */
  def heard: Boolean = !sandboxed || hearing

  /** Whether the page may download: unsandboxed, or with "allow-downloads" (PageDownloads). */
  def downloads: Boolean = everyui.component.WebDownload.allowed(flags)

  /** A sandboxed page lent the bridge (`on`), and nothing else, so that what it says is heard; the page loaded again
    * where it shows one and this changes what it has, as the bridge goes with the loads after it. */
  def hear(on: Boolean): Unit = if (on != hearing) {
    hearing = on
    if (sandboxed) {
      if (on) view.addJavascriptInterface(bridgeObject, bridge) else view.removeJavascriptInterface(bridge)
      if (source.nonEmpty) show()
    }
  }

  /** Show this address: a `Files.source` as what it holds, since a sandboxed page reads no file; `from` what the app
    * gave the view, which it was made of. Nothing but a page of the view's own words (a `data:` address) where the page was
    * to have a profile of its own and could be given none (`unkept`): the app is told so, and what it asked for on its way
    * here is not shown in the shared one. */
  def load(url: String, from: String): Unit = if (url.trim.nonEmpty && (!unkept || url.trim.startsWith("data:"))) {
    source = url.trim
    named = from.trim
    show()
  }

  // (a `Files.source` unsandboxed is served at an address of its own as a stream of its file, as a sandboxed one's frame
  // is: never the whole of it as one string to `loadDataWithBaseURL`, which copied it twice more, base64 the second,
  // and ended the app with an OutOfMemoryError for a video of tens of megabytes; and its bytes as they are, where a
  // string read them as UTF-8 and mangled anything but text)
  private def show(): Unit = {
    awaited = true
    begun = false
    if (sandboxed) view.loadDataWithBaseURL(WebSandbox.base(source), host(), "text/html", "UTF-8", null)
    else if (FileAccess.held(source).nonEmpty) {
      shown += 1
      loadedAt = WebSandbox.base(source) + "source/" + shown.toString
      view.loadUrl(loadedAt)
    }
    else {
      loadedAt = source
      view.loadUrl(source)
    }
  }

  // Where the page has gone and what it may go to (WebView.address, stopAt), of an unsandboxed page: a sandboxed one's
  // top document is its framing one. What the app gave, and where it was loaded for it, so a page of the app's own is
  // said as the app gave it (PageAddress).
  private var named = ""
  private var loadedAt = ""
  private[render] var unkept = false
  private[render] var addressed: String => Unit = _ => ()
  @volatile private[render] var stopAt: Option[String => Boolean] = None
  private[render] def at(url: String): Unit = if (!sandboxed) PageAddress.said(url, loadedAt, named).foreach(addressed)
  /** Whether the app is asked of where the page goes. */
  private[render] def asks: Boolean = stopAt.nonEmpty && !sandboxed
  /** Whether the app takes the navigation to `url`, asked on the main thread. */
  private[render] def takes(url: String): Boolean = {
    asking += 1
    try stopAt.exists(f => f(url)) finally asking -= 1
  }
  /** Whether the engine waits on an answer of the app's now: the view is not destroyed inside it (RenderNode.releaseWeb). */
  private[render] def isAsking: Boolean = asking > 0
  private var asking = 0

  /** What the app gave `from`'s page, given to this one, which shows in its place. */
  private[render] def takeOver(from: WebSandbox): Unit = {
    painted = from.painted
    loaded = from.loaded
    addressed = from.addressed
    stopAt = from.stopAt
    clear = from.clear
    ground = from.ground
    paint()
    hearing = from.hearing
    set(from.flags)
    from.painted = () => ()
    from.loaded = () => ()
    from.addressed = _ => ()
    from.stopAt = None
  }

  // What the page shows, told to the WebView as it comes (PageClient): its first frame (`painted`) and its load
  // finished (`loaded`), of the load asked for last (`show`) alone. A load asked for is awaited, and only once the
  // engine has begun on it (`started`) is what comes taken for it, so the end of a load it replaced is not; a sandboxed
  // page's first frame is its framing document's, drawn before the page in it, so it is told as it has loaded.
  private[render] var painted: () => Unit = () => ()
  private[render] var loaded: () => Unit = () => ()
  private var awaited = false
  private var begun = false
  private[render] def started(): Unit = if (awaited) begun = true
  private[render] def committed(): Unit = if (begun && !sandboxed) painted()
  private[render] def finished(): Unit = if (begun) {
    awaited = false
    begun = false
    loaded()
  }

  // What the view is drawn on where it is not clear (WebView's ground: the theme's until the page has painted, then
  // black), and whether it is clear: transparent, so a transparent page shows what is behind it.
  private var clear = false
  private var ground: Int = android.graphics.Color.BLACK
  def drawClear(on: Boolean): Unit = {
    clear = on
    paint()
  }
  def drawOn(colour: Int): Unit = {
    ground = colour
    paint()
  }
  private def paint(): Unit = view.setBackgroundColor(if (clear) android.graphics.Color.TRANSPARENT else ground)

  /** What the frame of a sandboxed page loads: its source, or where SandboxClient answers with an asset or a
    * `Files.source`'s bytes (`served`). */
  private def framedSource: String =
    if (FileAccess.held(source).nonEmpty) WebSandbox.base(source) + "source/" + shown.toString
    else if (source.startsWith(WebSandbox.Assets)) WebSandbox.base(source) + "asset/" + source.substring(WebSandbox.Assets.length)
    else source
  private var shown = 0

  // the document a sandboxed page is framed in: the iframe with its flags, filling it; and where the page is heard, what
  // it posts to its parent handed to the bridge, and an ask posted to this document handed on to it
  private def host(): String = {
    shown += 1
    val scheme = WebSandbox.scheme
    def attr(s: String): String = s.replace("&", "&amp;").replace("\"", "&quot;").replace("<", "&lt;")
    val listen = if (!hearing) "" else "<script>(function () { var w = window, b = w[" +
      everyui.component.EmbedGuest.quote(bridge) + "]; function page() { var f = document.querySelector('iframe'); " +
      "return f ? f.contentWindow : null; } w.addEventListener('message', function (e) { var d = e.data; " +
      "if (e.source === w) { if (d && d.everyui === 'ask' && page()) page().postMessage(d, '*'); return; } " +
      "if (!page() || e.source !== page() || !b) return; " +
      "b.postMessage(typeof d === 'string' ? d : JSON.stringify(d)); }); })();</script>"
    "<!doctype html><html><head><meta charset=\"utf-8\"><meta name=\"referrer\" content=\"no-referrer\">" +
      "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\"><style>html,body{margin:0;" +
      "width:100%;height:100%;overflow:hidden;background:transparent}iframe{display:block;border:0;width:100%;" +
      "height:100%;color-scheme:" + scheme + "}</style>" +
      listen + "</head><body><iframe sandbox=\"" + attr(flags.getOrElse(Set.empty).toList.sorted.mkString(" ")) +
      "\" allow=\"autoplay; encrypted-media; fullscreen\" src=\"" + attr(framedSource) + "\"></iframe></body></html>"
  }

  /** What is answered at `request`, an address under WebSandbox.Host (SandboxClient's framing document's, or a
    * `Files.source` shown unsandboxed, PageClient): what `served` has there, streamed, a range of it where one is asked
    * (a video seeking); 404 for anything else. On the engine's own thread. */
  private[render] def answer(request: android.webkit.WebResourceRequest): android.webkit.WebResourceResponse = {
    val path = Option(request.getUrl.getPath).getOrElse("").stripPrefix("/")
    val asked = Option(request.getRequestHeaders).flatMap { headers =>
      val each = headers.entrySet().iterator()
      var range: Option[String] = None
      while (each.hasNext) {
        val e = each.next()
        if (e.getKey != null && e.getKey.equalsIgnoreCase("Range")) range = Option(e.getValue)
      }
      range
    }
    try served(path) match {
      case Some((in, mime, length)) => WebSandbox.respond(in, mime, length, asked)
      case None => WebSandbox.missing
    } catch { case t: Throwable =>
      Platform.logError("Serving " + path + " to a web view", t)
      WebSandbox.missing
    }
  }

  /** What is served for `path` under WebSandbox.Host: the page's own bytes (a `Files.source`'s, a stream of its file,
    * never read whole) or an asset of the app's, with its type and its length where it is known (-1 where not); None
    * for anything else. */
  private[render] def served(path: String): Option[(java.io.InputStream, String, Long)] =
    if (path.startsWith("source/")) FileAccess.held(source).map((file, mime) =>
      (new java.io.FileInputStream(file), mime.takeWhile(_ != ';').trim, file.length()))
    else if (path.startsWith("asset/") && !path.contains("..")) {
      val name = path.substring(6).takeWhile(c => c != '?' && c != '#')
      try Some((view.getContext.getAssets.open(name), WebSandbox.typeOf(name), -1L))
      catch { case _: java.io.IOException => None }
    }
    else None

  /** The theme's colour scheme put on the framing document shown (the theme changed since it was made, or before it came):
    * its iframe's `color-scheme`, so a page of the same scheme is drawn clear over it rather than on an opaque canvas of
    * its own. The iframe element's, not the root's: Chromium paints a top-level document whose root says `dark` on its
    * dark base (#121212) whatever the view's background, which hid what is behind a clear page of either scheme.
    * Unsandboxed, the page is its own document and nothing is put on it. */
  private[render] def declareScheme(): Unit = view.post(() => if (sandboxed && source.nonEmpty)
    view.evaluateJavascript("(function (s) { var f = document.querySelector('iframe'); if (f) f.style.colorScheme = s; " +
      "})('" + WebSandbox.scheme + "')", null))

  /** A sandboxed page's frame sent to `url` (a new window it opened, the top it navigated): where a page may go,
    * sandboxed as it was. */
  private[render] def reframe(url: String): Unit = if (sandboxed && url.nonEmpty) {
    source = url
    view.post(() => show())
  }

  /** Sandboxed with `allowed` (None: not at all), and the page loaded again where it shows one. */
  def set(allowed: Option[Set[String]]): Unit = if (allowed != flags) {
    flags = allowed
    val on = allowed.nonEmpty
    def allows(flag: String): Boolean = !on || allowed.exists(_.contains(flag))
    // (framed, the page's script and storage are its frame's sandbox's to allow, as a browser's)
    settings.setJavaScriptEnabled(true)
    settings.setDomStorageEnabled(true)
    settings.setAllowFileAccess(!on && fileAccess)
    settings.setAllowContentAccess(!on && contentAccess)
    settings.setGeolocationEnabled(!on)
    // a new window with no client to make it is a window refused; with none of them it replaces the page (framed: the
    // frame's sandbox refuses it without "allow-popups", and with it, it goes to SandboxClient, which frames it)
    settings.setSupportMultipleWindows(!on && !allows("allow-popups"))
    settings.setJavaScriptCanOpenWindowsAutomatically(on && allows("allow-popups"))
    CookieManager.getInstance().setAcceptThirdPartyCookies(view, !on && thirdParty)
    if (on) {
      if (hearing) view.addJavascriptInterface(bridgeObject, bridge) else view.removeJavascriptInterface(bridge)
      view.setWebViewClient(new SandboxClient(allows("allow-forms"), this))
    }
    else {
      view.addJavascriptInterface(bridgeObject, bridge)
      view.setWebViewClient(new PageClient(this))
    }
    if (source.nonEmpty) show()
  }
}

object WebSandbox {
  /** The colour scheme framing documents are made in: the theme's (Theme.colorScheme), followed from the first
    * sandbox on. Chromium draws a frame whose scheme is not its embedder's on an opaque canvas of its own, so a clear
    * page saying `color-scheme: dark` in a framing document that said nothing (light) was drawn on black. */
  @volatile private[render] var scheme: String = "light"
  // the sandboxes alive, each told as the scheme changes (held weakly: a page let go goes)
  private val live = java.util.Collections.newSetFromMap(new java.util.WeakHashMap[WebSandbox, java.lang.Boolean]())
  private var following = false

  private[render] def follow(sandbox: WebSandbox): Unit = live.synchronized {
    live.add(sandbox)
    if (!following) {
      following = true
      scheme = reactify.Val.untracked(everyui.theme.Theme.colorScheme())
      everyui.theme.Theme.colorScheme.attach { now =>
        scheme = now
        // (an iterator, not forEach: a Consumer is API 24)
        val each = live.synchronized(new java.util.ArrayList[WebSandbox](live)).iterator()
        while (each.hasNext) each.next().declareScheme()
      }
    }
  }

  /** Where a sandboxed page's framing document is, which nothing is fetched from (SandboxClient answers it). */
  val Host: String = "everyui-sandbox.invalid"
  /** An asset's address in a web view. */
  val Assets: String = "file:///android_asset/"

  /** The framing document's address for a page at `source`: `http:` for an `http:` page (which a secure document may not
    * frame), else `https:`. */
  def base(source: String): String = (if (source.regionMatches(true, 0, "http:", 0, 5)) "http://" else "https://") + Host + "/"

  /** Nothing there: a 404 with no body. */
  private[render] def missing: WebResourceResponse = new WebResourceResponse("text/plain", "UTF-8", 404, "Not Found",
    new java.util.HashMap[String, String](), new java.io.ByteArrayInputStream(Array.emptyByteArray))

  /** `in`, of type `mime` and `length` bytes (-1 where it is not known), answered as a stream, never read whole here:
    * all of it, or the range a `Range: bytes=a-b` header asks for (`range`) where its length is known, as a 206 with
    * where it lies, so a video can seek; a range past its end a 416. A text type is said to be UTF-8, as a page of the
    * app's is. */
  private[render] def respond(in: java.io.InputStream, mime: String, length: Long, range: Option[String]): WebResourceResponse = {
    val headers = new java.util.HashMap[String, String]()
    headers.put("Accept-Ranges", if (length >= 0L) "bytes" else "none")
    headers.put("Cache-Control", "no-store")
    val encoding = if (mime.startsWith("text/") || mime.endsWith("+xml") || mime.endsWith("/json")) "UTF-8" else null
    val wanted = if (length < 0L) None else range.flatMap(r => ByteRange.of(r, length))
    wanted match {
      case Some((from, to)) if from >= length || from > to =>
        in.close()
        headers.put("Content-Range", "bytes */" + length.toString)
        new WebResourceResponse(mime, encoding, 416, "Range Not Satisfiable", headers,
          new java.io.ByteArrayInputStream(Array.emptyByteArray))
      case Some((from, to)) =>
        var skipped = 0L
        var stuck = false
        while (skipped < from && !stuck) {
          val n = in.skip(from - skipped)
          if (n <= 0L) stuck = true else skipped += n
        }
        headers.put("Content-Range", "bytes " + from.toString + "-" + to.toString + "/" + length.toString)
        headers.put("Content-Length", (to - from + 1L).toString)
        new WebResourceResponse(mime, encoding, 206, "Partial Content", headers, new BoundedStream(in, to - from + 1L))
      case None =>
        if (length >= 0L) headers.put("Content-Length", length.toString)
        new WebResourceResponse(mime, encoding, 200, "OK", headers, in)
    }
  }

  /** An asset's type, by its name's extension. */
  def typeOf(name: String): String = name.substring(name.lastIndexOf('.') + 1).toLowerCase match {
    case "html" | "htm" => "text/html"
    case "js" | "mjs" => "text/javascript"
    case "css" => "text/css"
    case "json" => "application/json"
    case "svg" => "image/svg+xml"
    case "png" => "image/png"
    case "jpg" | "jpeg" => "image/jpeg"
    case "gif" => "image/gif"
    case "webp" => "image/webp"
    case "woff2" => "font/woff2"
    case "woff" => "font/woff"
    case "ttf" => "font/ttf"
    case "pdf" => "application/pdf"
    case "mp4" => "video/mp4"
    case "webm" => "video/webm"
    case _ => "application/octet-stream"
  }
}

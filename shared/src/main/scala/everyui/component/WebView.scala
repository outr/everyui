package everyui.component

import everyui.Color
import everyui.component.types.Prop
import everyui.file.Files
import everyui.media.{MediaTypes, PlayIn}
import everyui.render.{Nodes, RenderNode}
import reactify.*

/** A page of the web, drawn in place: the platform's own engine showing `source`, told things in its own language
  * and answering back.
  *
  * Only where a platform has an engine to lend. A television's browser engine is the one thing that can show what is
  * only ever published as an embed — a YouTube video, which no API will hand over as a file — and it is the only
  * reason this exists: everything else the app draws itself. On a platform with no engine (a Roku, an Apple TV) it
  * is an empty box, and whoever wanted the page has to want something else instead (`Platform.webViews`).
  *
  * On the web the page is an iframe. One of the app's own origin is told things and answers as it would anywhere
  * else; one of another origin cannot be run in, and `run` posts `{everyui: "run", script}` to it instead, for it to
  * act on the few commands it knows, while what it posts to its parent is heard (CONSUMING.md, WebView).
  *
  * `bridge` is the name of the object the page calls to say something back: `<bridge>.postMessage("…")`. The page
  * and the app have to agree on it, and neither of them is this layer, so it is named by whoever builds the view. */
class WebView(bridge: String, supplied: RenderNode = null)
  extends Component(if (supplied != null) supplied else Nodes.web(bridge)) {
  // its writes are commands (a page to load, a script to run), done at once whether it shows or not (`Activity`)
  override private[everyui] def writesWhileResting: Boolean = true
  onDispose(() => this.node.releaseWeb())
  this.node.onWebDownload(d => onDownload().fold(d.save())(f => f(d)))

  /** The address showing. Setting it again goes there again. A sound or a video the engine here cannot play
    * (`Platform.canPlay(type, PlayIn.WebView)`, its type told by `Files.typeOf`: a `Files.source`'s as given, else by
    * its extension) is not loaded: `problem` says so, and the view shows it in words where it has an engine. */
  lazy val source: Prop[String] = own(new Prop[String]("", url => show(url)))

  private val troubled: Var[Option[WebProblem]] = own(Var[Option[WebProblem]](None))
  /** Why what `source` holds is not shown, where that is known before it loads: `WebProblem.CannotPlay` with its type;
    * `WebProblem.TooLarge` where it is larger than `WebView.largestSource`. None while it shows. The same on every
    * platform. */
  val problem: Val[Option[WebProblem]] = own(Val(troubled()))

  // what the engine has said of the document `source` last gave it; where there is no engine to say it (a Roku, an
  // Apple TV, the JavaFX desktop) there is nothing to wait for, and both are true from the start
  private val drew: Var[Boolean] = own(Var(!this.node.webReportsLoads()))
  private val done: Var[Boolean] = own(Var(!this.node.webReportsLoads()))
  /** Whether the document `source` last gave has drawn itself: false from each `source` until the engine first shows
    * something of it, then true. Android says it as the page's first frame is committed to be drawn (a sandboxed page
    * as it has loaded, its own document being in a frame the first frame says nothing of); the web, Qt and iOS, which
    * say no first paint, as it has loaded (`loaded`), so it is true whenever `loaded` is. Where no engine shows a page
    * it is true throughout. What an app waits on to take its own cover (a spinner, "Loading…") off a page that is slow
    * to come. CONSUMING.md, WebView. */
  val painted: Val[Boolean] = own(Val(drew()))
  /** Whether the document `source` last gave has loaded: false from each `source` until the engine says it has finished
    * loading it (Android's `onPageFinished`, the iframe's `load`, Qt WebEngine's `loadFinished`, WebKit's `didFinish`),
    * whether it loaded or failed to, since either way the engine has done all it will; true throughout where no engine
    * shows a page. A sandbox changed, which loads the page again, does not set it back. */
  val loaded: Val[Boolean] = own(Val(done()))
  this.node.onWebPainted(() => drew @= true)
  this.node.onWebLoaded(() => {
    drew @= true
    done @= true
  })

  // What the view shows behind its page where it is not `clear`: the theme's background until the page has painted, so
  // a view waiting on a page that is slow to come is the app's own ground and not a black hole, following the theme as
  // it changes; black once it has, as a page drawing no ground of its own (a video's letterbox) always had. A page that
  // draws its own ground covers either.
  private val ground: Val[Color] = own(Val(if (drew()) Color.Black else everyui.theme.Theme.background()))
  this.node.setWebGround(Val.untracked(ground()))
  follow(ground, (c: Color) => this.node.setWebGround(c))

  private def show(url: String): Unit = {
    if (this.node.webReportsLoads()) {
      drew @= false
      done @= false
    }
    val unplayable = Files.typeOf(url).filter(t => MediaTypes.isMedia(t) && !everyui.render.Platform.canPlay(t, PlayIn.WebView))
    val trouble: Option[WebProblem] = unplayable.map(kind => WebProblem.CannotPlay(kind)).orElse {
      val limit = WebView.largestSource
      WebView.sizeOf(url).filter(_ > limit).map(bytes => WebProblem.TooLarge(bytes, limit))
    }
    troubled @= trouble
    this.node.setWebSource(trouble.fold(url)(t => WebView.said(t.words)))
  }

  /** Who the page is told is asking, where the engine lets it be said: set before `source`, since it goes with the
    * loads that follow. A television's engine calls itself a television, and some pages treat one differently —
    * YouTube's embed refuses to play for one at all. Empty is the engine's own. */
  lazy val agent: Prop[String] = own(new Prop[String]("", a => this.node.setWebAgent(a)))

  /** The page kept apart from the app, as an iframe's `sandbox` keeps it: None (the default) is no sandbox at all;
    * `Some(flags)` allows only those of the iframe's flags it names ("allow-scripts", "allow-forms", "allow-popups",
    * "allow-same-origin"…), `Some(Set())` nothing. Set it before `source`: a change loads the page again, as an engine
    * only honours it as a page loads. A sandboxed page is neither told (`run`) nor heard (`hear`), unless the app
    * asks to hear it (`hearSandboxed`). What each engine honours of it: CONSUMING.md, WebView; where there is no
    * engine it is ignored, as the view is. */
  lazy val sandbox: Prop[Option[Set[String]]] = own(new Prop[Option[Set[String]]](None, s => this.node.setWebSandbox(s)))

  /** Whether nothing of its own is behind the page: off (the default), the view is the theme's background until its
    * page has painted (`painted`), and a page that draws no ground of its own shows on black after, as a video's
    * letterbox wants; on, what is behind the view shows through wherever the page is transparent
    * (`html, body { background: transparent }`, its colour scheme the app's so the browser backs it with nothing
    * either): a page laid over the app's own backdrop. Where there is no engine it is ignored, as the view is. */
  lazy val clear: Prop[Boolean] = own(new Prop[Boolean](false, c => this.node.setWebClear(c)))

  /** What is done with a file the page downloads (a link answered as an attachment, `<a download>`, a Blob or a
    * `data:` address saved by its script), where its sandbox allows downloads (None, or "allow-downloads"): None (the
    * default) saves it, as `WebDownload.save()` does; `Some(f)` hands it to `f` instead, which may say something,
    * route it elsewhere, or call `save()` itself. Android hands every download here; on the web the browser saves a
    * frame's downloads itself and this is not called; where no engine shows a page (the desktop for now, a Roku, an
    * Apple TV) and on iOS, nothing is downloaded. CONSUMING.md, WebView. */
  lazy val onDownload: Prop[Option[WebDownload => Unit]] = own(new Prop[Option[WebDownload => Unit]](None, _ => ()))

  /** Say something to the page. It is script, and it runs in the page's world, not this one's. */
  def run(script: String): Unit = this.node.runWebScript(script)

  /** Hear what the page says back through its bridge. One listener: the page has one thing to talk to. */
  def hear(f: String => Unit): Unit = this.node.onWebMessage(f)

  /** Hear a sandboxed page too, which is otherwise not heard: what it posts from this view's own frame alone, as a
    * string (an object as its JSON), and nothing lent it but that, run in it or posted to it but `ask`. Set it before
    * `source`, as on Android the bridge goes with the loads after it. The page says it to `window.parent`, heard on
    * every platform (where the page is its own parent, through `<bridge>`: WebViewParent), or through `<bridge>` where
    * its window has one (Android, iOS). CONSUMING.md, WebView. */
  def hearSandboxed(f: String => Unit): Unit = {
    this.node.setWebHearSandboxed(true)
    hear(f)
  }

  /** Hear what the frames inside the page post (the web's, where a page holds frames of its own), with each one's
    * origin: `f(origin, message)`. Anything at all in them may post, so check the origin before acting on it. */
  def hearFrames(f: (String, String) => Unit): Unit = this.node.onWebFrameMessage(Some(f))

  /** Ask the page something and hear its answer: `request` posted to it as `{everyui: "ask", session, id, request}`
    * whatever its origin, and answered by the page's `{everyui: "reply", session, id, reply}` with the same session
    * and id, `reply` a string (an object is heard as its JSON). The session is the page's showing now (a new one as
    * `source` is set), so an answer from a page no longer showing is never taken for one from this. None where the
    * page has not answered in `seconds`, or could not be asked (no engine, no page yet, a sandboxed one not heard). */
  def ask(request: String, seconds: Double = 10.0)(answered: Option[String] => Unit): Unit = {
    asked += 1
    val id = asked
    this.node.onWebReply((n, reply) => replied(n, Some(reply)))
    waiting = waiting + (id -> answered)
    if (this.node.askWeb(id, request)) everyui.render.Platform.after(seconds, () => replied(id, None))
    else replied(id, None)
  }

  private var asked: Int = 0
  private var waiting: Map[Int, Option[String] => Unit] = Map.empty

  private def replied(id: Int, reply: Option[String]): Unit = waiting.get(id).foreach { f =>
    waiting = waiting - id
    f(reply)
  }

  override def kind: String = "WebView"
}

object WebView {
  /** The most bytes a view takes in `source`, where their number is known before it loads: a `Files.source` by its size
    * (`Files.sizeOf`), a `data:` address by its length. Larger is refused, the view's `problem` `WebProblem.TooLarge`
    * and its words shown in its place, on every platform, so no app is ended by the memory a page of a large file would
    * take. A source is never copied whole to the engine anywhere (Android serves it as a stream of its file, as the
    * web its object URL and Qt its file), so this guards what is left: a `data:` address handed over as one string, and
    * the HTML of a framed page read as text (the web's frame host). 256 MiB by default; set it once, before any view
    * shows. Addresses the engine fetches itself (`https:`, a file) are not weighed. CONSUMING.md, WebView. (0.1.94) */
  @volatile var largestSource: Long = 256L * 1024L * 1024L

  /** Whether what is behind a view shows through it where its page is translucent (`clear`, and the page's own ground
    * clear or with alpha), on this platform: the web, Android, iOS and Qt under either renderer. Where it does not (no
    * engine shows a page: the JavaFX desktop, a Roku, an Apple TV, a Qt app built without everyui-qt-web),
    * `whyNotSeenThrough` says why. Under Qt's raster renderer a clear page is seen through while nothing of the app's is
    * drawn over it and no box it is in is drawn through its effect (rounded corners that cut what it holds, a fade), and
    * is drawn on the colour it sits on meanwhile (CONSUMING.md, "Seen through"). (0.1.95) */
  def seenThrough: Boolean = whyNotSeenThrough.isEmpty
  /** Why what is behind a view does not show through it here, None where it does (`seenThrough`). */
  def whyNotSeenThrough: Option[String] = everyui.render.Platform.webNotSeenThrough()

  /** How many bytes `url` holds, where that is known without loading it (`largestSource`): a `Files.source`'s size, a
    * `data:` address's length; None for anything the engine fetches itself. */
  def sizeOf(url: String): Option[Long] =
    Files.sizeOf(url).orElse(if (url.length >= 5 && url.substring(0, 5).toLowerCase == "data:") Some(url.length.toLong) else None)

  /** A page of `words` alone, centred in the theme's colours: what the view shows of a problem (`problem`). */
  def said(words: String): String = {
    def html(s: String): String =
      s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
    val page = "<!doctype html><html><head><meta charset=\"utf-8\"><style>html,body{margin:0;height:100%;" +
      "background:" + everyui.theme.Theme.background().toHex + ";color:" + everyui.theme.Theme.text().toHex +
      ";font:16px system-ui,sans-serif;display:flex;align-items:center;justify-content:center;text-align:center}" +
      "p{margin:24px}</style></head><body><p>" + html(words) + "</p></body></html>"
    "data:text/html;charset=utf-8," + page.replace("%", "%25").replace("#", "%23").replace("\n", "%0A")
  }

  /** The browser engine started now, at a moment the app chooses, rather than as the first page shows: on Android the
    * first web view of a process loads Chromium on the main thread and holds every frame up for a second or more on
    * a television. Call it where a page is likely soon and a pause would not be seen (a game's lobby before its
    * trailers): the engine is loaded off the main thread, started, and one web view made ready, with its page
    * process, for the next WebView to take. Calling it again while one is ready does nothing. Where the platform has
    * no engine to warm (the web's iframes start with their page; a Roku, an Apple TV, the desktop) it does nothing. */
  def prewarm(): Unit = everyui.render.Platform.prewarmWeb()

  /** The frame host bundled with everyui-web (sbt-everyui copies it beside the page; its manifest role is `frame`):
    * what `frameHost` names to use it. */
  val frameShell: String = "everyui-frame/frame.html"

  /** On the web, where HTML the app made (a `blob:` or `data:text/html` address) is shown: None (the default) loads
    * it into the frame as it is, where the browser holds it to the page's own Content-Security-Policy as well as its
    * own, as it does any document the page makes; `Some(address)` (`frameShell`, or the address of a route the app's
    * server answers with it) loads the frame host there instead and hands it the HTML, which it writes over itself, so
    * the HTML runs under the frame host's policy (everyui-seo's `BundlePolicy.frame`) and its own `<meta>` one, never
    * the page's, and a page may keep `script-src 'self'` with a WebView that runs its own nonce'd script. Only for a
    * view sandboxed with `allow-scripts` and without `allow-same-origin` (one with it would be the app's own origin,
    * which the frame host never is); the HTML never leaves the device, posted from the page to the frame. Set it once,
    * before any such view shows. Other platforms ignore it: their engines hold no page's policy. CONSUMING.md, "A
    * WebView's own HTML under the page's policy". (0.1.93) */
  var frameHost: Option[String] = None

  /** Whether `url`, in a view sandboxed with `sandbox`, is shown through the frame host `host`: HTML the app made, a
    * `blob:` address or a `data:text/html` one, in a view sandboxed with `allow-scripts` (the frame host is a script;
    * without it the HTML runs none for the page's policy to refuse) and without `allow-same-origin`, where there is a
    * host. */
  def framed(url: String, sandbox: Option[Set[String]], host: Option[String] = frameHost): Boolean = {
    val u = url.trim.toLowerCase
    host.exists(_.trim.nonEmpty) && sandbox.exists(s => s.contains("allow-scripts") && !s.contains("allow-same-origin")) &&
      (u.startsWith("blob:") || u.startsWith("data:text/html"))
  }

  /** Why a view showing `url`, sandboxed with `sandbox`, does not run as it would under the page's strict policy
    * (`everyui.security.StrictPolicy`), None where it does or the page is not strict: HTML the app made (a `blob:` or
    * `data:` address) that is not shown through the frame host inherits the page's policy, which refuses its inline
    * scripts and styles and asks Trusted Types of them. Shown through the frame host (`frameHost`, and a sandbox
    * `framed` takes) it runs under the frame host's policy instead. A page of an address the engine fetches runs under
    * its own server's policy. CONSUMING.md, "A strict policy". (0.1.97) */
  def whyNotUnderStrict(url: String, sandbox: Option[Set[String]]): Option[String] = {
    val u = url.trim.toLowerCase
    if (!everyui.security.StrictPolicy.on || !(u.startsWith("blob:") || u.startsWith("data:")) || framed(url, sandbox)) None
    else Some("HTML the app made (a blob: or data: address) inherits the page's strict policy, which refuses its inline " +
      "scripts and styles: show it through the frame host (WebView.frameHost, sandboxed with allow-scripts and without " +
      "allow-same-origin)")
  }
}

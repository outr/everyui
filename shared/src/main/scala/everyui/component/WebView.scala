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

  /** The address to show (where its page has gone since is `address`). Setting it again goes there again. A sound or a video the engine here cannot play
    * (`Platform.canPlay(type, PlayIn.WebView)`, its type told by `Files.typeOf`: a `Files.source`'s as given, else by
    * its extension) is not loaded: `problem` says so, and the view shows it in words where it has an engine. */
  lazy val source: Prop[String] = own(new Prop[String]("", url => show(url)))

  private val troubled: Var[Option[WebProblem]] = own(Var[Option[WebProblem]](None))
  /** Why what `source` holds is not shown, where that is known before it loads: `WebProblem.CannotPlay` with its type;
    * `WebProblem.TooLarge` where it is larger than `WebView.largestSource`; `WebProblem.NotFresh` where it was to be
    * shown `fresh` and cannot be here. None while it shows. The same on every platform. */
  val problem: Val[Option[WebProblem]] = own(Val(troubled()))

  // what the engine has said of the document `source` last gave it; where there is no engine to say it (a Roku, an
  // Apple TV, the JavaFX desktop) there is nothing to wait for, and both are true from the start
  private val drew: Var[Boolean] = own(Var(!this.node.webReportsLoads()))
  private val done: Var[Boolean] = own(Var(!this.node.webReportsLoads()))
  /** Whether the document `source` last gave has drawn itself: false from each `source` until the engine first shows
    * something of it, then true. Android says it as the page's first frame is committed to be drawn (a sandboxed page
    * as it has loaded, its own document being in a frame the first frame says nothing of), iOS as WebKit says it first
    * drew words or a picture (a sandboxed page as on Android); the web and Qt, which say no first paint, as it has loaded
    * (`loaded`), so it is true whenever `loaded` is. Where no engine shows a page
    * it is true throughout. What an app waits on to take its own cover (a spinner, "Loading…") off a page that is slow
    * to come. CONSUMING.md, WebView. */
  val painted: Val[Boolean] = own(Val(drew()))
  /** Whether the document `source` last gave has loaded: false from each `source` until the engine says it has finished
    * loading it (Android's `onPageFinished`, the iframe's `load`, Qt WebEngine's `loadFinished`, WebKit's `didFinish`),
    * whether it loaded or failed to, since either way the engine has done all it will; true throughout where no engine
    * shows a page. A sandbox changed, which loads the page again, does not set it back. */
  val loaded: Val[Boolean] = own(Val(done()))
  // a navigation taken (`stopAt`) before the page had drawn anything: there is nothing to wait for (`painted` and
  // `loaded` true), and nothing of a page's to put on black
  private val blank: Var[Boolean] = own(Var(false))
  this.node.onWebPainted(() => {
    blank @= false
    drew @= true
  })
  this.node.onWebLoaded(() => {
    drew @= true
    done @= true
    giveKeys()
  })

  private val at: Var[String] = own(Var(""))
  // whether the page is sandboxed: framed, its own address out of reach
  private var apart: Boolean = false
  /** Where the page has gone: its top document's address, told as each navigation commits (the engine has the answer and
    * begins to show it): a redirect's last address, a link's, a form's, back and forward, and what the page's script puts
    * there without loading anything (`pushState`, a fragment), as the engine says them. "" before the first, and wherever
    * it cannot be said: where `WebView.followsAddress` is false, of a sandboxed page (it is framed: the top document is
    * EveryUI's own, and a frame of another origin says nothing of where it is), and while a `problem` is shown in its
    * place. A page of the app's own (a path, a `Files.source`, a `data:` address) is said as `source` gave it, never at an
    * address of EveryUI's own that its engine is handed for it. A new `source` leaves it until that commits. What a page
    * passes through on its way (a redirect's hops) is not told; `stopAt` is asked of them. It may hold a one-time code:
    * log none of it. CONSUMING.md, "A sign-in in a WebView". (0.1.111) */
  val address: Val[String] = own(Val(at()))
  this.node.onWebAddress(url => if (!apart && troubled().isEmpty) {
    blank @= false
    at @= url
  })

  // whether `WebView.focusedPage` is this, and whether `isActive` is followed for it: from the first focus on, or the
  // first `focusPage`
  private val keyed: Var[Boolean] = own(Var(false))
  private var followed: Boolean = false
  /** Whether its page has the keyboard: whether it is the one `WebView.focusedPage` says, which says what that means and
    * where. Not `focused`, which is EveryUI's own focus being on the view: a page's keys are its own, and move that
    * nowhere. (0.1.126) */
  val pageFocused: Val[Boolean] = own(Val(keyed()))
  this.node.onWebFocus(() => keysLooked())
  onDispose(() => {
    keysLooked()
    letKeysGo()
  })

  // the platform asked whether the page has the keyboard, as it says that may have changed, and as the view comes on
  // the screen, leaves it or is taken apart: one out of sight has none, whatever the platform's focus is left on
  private def keysLooked(): Unit = {
    val told = !takenApart && this.node.webHasFocus()
    if (told) followSight()
    val has = told && isActive.get
    if (has != keyed.get) {
      if (has) {
        // (whichever page was waiting to be given it: this one, or one the person did not wait for)
        WebView.wanting = None
        WebView.withKeyboard.get.foreach(v => v.keysGone())
        keyed @= true
        // (what heard that may have hidden the view, or taken it apart)
        if (keyed.get) WebView.withKeyboard @= Some(this)
      } else {
        keyed @= false
        if (WebView.withKeyboard.get.exists(_ eq this)) WebView.withKeyboard @= None
      }
    }
  }

  // the keyboard is another view's page's now
  private def keysGone(): Unit = keyed @= false

  private def followSight(): Unit = if (!followed) {
    followed = true
    follow(isActive, (on: Boolean) => {
      keysLooked()
      // (on a turn of its own, once the platform shows it)
      if (on) {
        if (wanted) everyui.render.Platform.later(() => giveKeys())
      }
      // (the app itself left for another keeps what it had for when it is back)
      else if (everyui.render.Platform.windowFocused()) letKeysGo()
    })
  }

  /** Give its page the keyboard, after a press of the person's in the app: what they type next is the page's, as after a
    * press in it, and `pageFocused` says so. A page of another origin, or a sandboxed one, cannot take it by itself.
    * {{{
    *   showHere.event.click.attach(_ => web.focusPage())
    * }}}
    * True where the page has it or will: before the view is on the screen, or before its page has `loaded`, it is given
    * as soon as both are so, unless meanwhile the app's focus goes to something, another view's page has the keyboard or
    * is asked for it, or the view is hidden or taken apart. EveryUI's own focus is let go of as it is given (a field
    * typed in no longer is, and not before), and as with `focus()` a page behind an open dialog, or outside where the
    * focus is confined, is not given it; nor is a `problem`'s words. Asked again, it is given again, which changes nothing
    * where the page has it.
    *
    * False, and nothing done, once the view is taken apart, where no engine shows a page (the JavaFX desktop, a Roku, an
    * Apple TV, a Qt app built without everyui-qt-web), and wherever a remote moves the focus, whose keys a page would
    * swallow with no way back. On Android and iOS the page has a keyboard's keys, while the keyboard on the screen comes
    * only as the person touches a field in the page.
    * CONSUMING.md, "Giving a page the keyboard". (0.1.140) */
  def focusPage(): Boolean = {
    val can = !takenApart && !everyui.render.Platform.remoteNavigation() && this.node.webTakesFocus()
    if (can) {
      askedOf = window.focus
      askedAt = askedOf.landings
      WebView.wanting = Some(this)
      followSight()
      giveKeys()
    }
    can
  }

  // the focus as `focusPage` was last asked: the window's, and how often it had landed on something
  private var askedOf: everyui.focus.WindowFocus = null
  private var askedAt: Int = 0
  // while the page has been given the keyboard: what stops hearing the app's focus, which takes it back
  private var lent: () => Unit = null

  private def wanted: Boolean = WebView.wanting.exists(_ eq this)

  // the page given the keyboard it was asked for, once it is on the screen and has loaded
  private def giveKeys(): Unit = if (wanted && !takenApart && isActive.get && done.get) {
    WebView.wanting = None
    val elsewhere = askedOf.landings != askedAt
    val layer = window.focus
    if (!elsewhere && troubled.get.isEmpty && layer.admits(this) && !Modal.hides(this)) {
      if (layer.focused.get.nonEmpty) layer.focused @= None
      if (lent == null) {
        val heard = layer.focused.attach(now => if (now.nonEmpty) takeKeysBack())
        lent = () => layer.focused.reactions -= heard
      }
      this.node.focusWeb(true)
    }
  }

  // the app's focus is on something, or the page is out of sight: the keys the app's again, where the platform does not
  // see to that itself
  private def takeKeysBack(): Unit = if (lent != null) {
    val stop = lent
    lent = null
    stop()
    this.node.focusWeb(false)
  }

  private def letKeysGo(): Unit = {
    if (wanted) WebView.wanting = None
    takeKeysBack()
  }

  // What the view shows behind its page where it is not `clear`: the theme's background until the page has painted, so
  // a view waiting on a page that is slow to come is the app's own ground and not a black hole, following the theme as
  // it changes; black once it has, as a page drawing no ground of its own (a video's letterbox) always had. A page that
  // draws its own ground covers either.
  private val ground: Val[Color] = own(Val(if (drew() && !blank()) Color.Black else everyui.theme.Theme.background()))
  this.node.setWebGround(Val.untracked(ground()))
  follow(ground, (c: Color) => this.node.setWebGround(c))

  private def show(url: String): Unit = {
    if (this.node.webReportsLoads()) {
      blank @= false
      drew @= false
      done @= false
    }
    val unkept: Option[WebProblem] =
      if (!wantsFresh) None else notHad.orElse(WebView.whyNotFresh).map(why => WebProblem.NotFresh(why))
    val unplayable = Files.typeOf(url).filter(t => MediaTypes.isMedia(t) && !everyui.render.Platform.canPlay(t, PlayIn.WebView))
    val trouble: Option[WebProblem] = unkept.orElse(unplayable.map(kind => WebProblem.CannotPlay(kind))).orElse {
      val limit = WebView.largestSource
      WebView.sizeOf(url).filter(_ > limit).map(bytes => WebProblem.TooLarge(bytes, limit))
    }
    troubled @= trouble
    if (trouble.nonEmpty) at @= ""
    this.node.setWebSource(trouble.fold(url)(t => WebView.said(t.words)))
  }

  /** The page in a profile of its own, for a sign-in that is to leave nothing behind: off (the default), the app's pages
    * share one, whose cookies and storage may last; on, this view's page has cookies, storage and a cache that no other
    * view has, begun empty and gone as the view is taken apart (`dispose`). In memory on Qt and iOS; Android's web view
    * has no such profile, and keeps one on the disk while the view lives (CONSUMING.md). Set it first, before anything
    * else of the view's: turned on or off after `source`, the page is loaded again. Where a page cannot be shown so
    * (`WebView.whyNotFresh`) it is not shown at all, never in the shared profile instead: `problem` is
    * `WebProblem.NotFresh`. (0.1.111) */
  lazy val fresh: Prop[Boolean] = own(new Prop[Boolean](false, f => {
    wantsFresh = f
    notHad = None
    this.node.setWebFresh(f && WebView.whyNotFresh.isEmpty, why => {
      notHad = Some(why)
      if (source().nonEmpty) show(source())
    })
    if (source().nonEmpty) show(source())
  }))
  private var wantsFresh: Boolean = false
  // why the engine, which should have had one, could not make a profile of the page's own after all
  private var notHad: Option[String] = None

  /** The navigations the app takes for itself: asked of each address the page's top document is about to go to, before
    * anything is sent there, and where it answers true nothing is: the address is not loaded, the page stays as it was,
    * and `address` with it. So a sign-in that ends at a known address is finished by the app, the one-time code in that
    * address never sent to its site:
    * {{{
    *   view.stopAt @= Some(url => if (!url.startsWith("https://example.com/done?")) false else {
    *     finish(url)      // may take the view apart, here
    *     true
    *   })
    * }}}
    * Asked of links, forms, script's (`location = …`), redirects' every hop, a new window that would take the page's
    * place, and an address of an app's own scheme (`myapp://done`); not of `source` itself, which is the app's own (but of
    * where it redirects), nor of the page's frames, of what changes the address without loading (`pushState`, a fragment:
    * `address` tells those), or of a sandboxed page, whose navigations are its frame's. Asked on the thread that draws, and
    * the engine waits on the answer: answer at once. One that throws is taken for true, so nothing is sent by mistake. A
    * navigation taken ends the wait for the page (`loaded`), there being nothing more to come. Where
    * `WebView.stopsNavigations` is false it is never asked. On Android a few navigations are not told of in time:
    * CONSUMING.md, "A sign-in in a WebView". (0.1.111) */
  lazy val stopAt: Prop[Option[String => Boolean]] = own(new Prop[Option[String => Boolean]](None, f =>
    this.node.setWebStopAt(if (f.isEmpty) None else Some((url: String) => taken(url)))))

  private def taken(url: String): Boolean = if (takenApart) true else {
    val stop = answered(url)
    if (stop && !takenApart) {
      if (!drew()) blank @= true
      drew @= true
      done @= true
    }
    stop
  }

  // what the app answers of `url`; true where it throws, and what it threw is not said, as its words may hold the address
  private def answered(url: String): Boolean = {
    try stopAt().exists(f => f(url))
    catch {
      case _: Throwable =>
        everyui.render.Platform.log("[webview] stopAt failed, and the navigation it was asked of was stopped")
        true
    }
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
  lazy val sandbox: Prop[Option[Set[String]]] = own(new Prop[Option[Set[String]]](None, s => {
    apart = s.nonEmpty
    if (apart) at @= ""
    this.node.setWebSandbox(s)
  }))

  /** Whether nothing of its own is behind the page: off (the default), the view is the theme's background until its
    * page has painted (`painted`), and a page that draws no ground of its own shows on black after, as a video's
    * letterbox wants; on, what is behind the view shows through wherever the page is transparent
    * (`html, body { background: transparent }`, its colour scheme the app's so the browser backs it with nothing
    * either): a page laid over the app's own backdrop. Where there is no engine it is ignored, as the view is. */
  lazy val clear: Prop[Boolean] = own(new Prop[Boolean](false, c => this.node.setWebClear(c)))

  /** What is done with a file the page downloads (a link answered as an attachment, `<a download>`, a Blob or a
    * `data:` address saved by its script), where its sandbox allows downloads (None, or "allow-downloads"): None (the
    * default) saves it, as `WebDownload.save()` does; `Some(f)` hands it to `f` instead, which may say something,
    * route it elsewhere, or call `save()` itself. Android and iOS hand every download here; on the web the browser saves a
    * frame's downloads itself and this is not called; where no engine shows a page (the desktop for now, a Roku, an
    * Apple TV) nothing is downloaded. CONSUMING.md, WebView. */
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

  /** Hear what the frames inside the page post to its window (on the web, Qt and iOS, where a page holds frames of its
    * own), with each one's origin: `f(origin, message)`. Anything at all in them may post, so check the origin before acting on it. */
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

  private val withKeyboard: Var[Option[WebView]] = Var(None)
  // the view whose page is to have the keyboard once it can (`focusPage`)
  private var wanting: Option[WebView] = None
  /** The view whose page has the keyboard, None where none has: the person pressed in the page, or is typing in it, and
    * the app hears neither (`Focus.activity` does not change, and `Platform.onBlur` says nothing, the window being still
    * theirs). What an app asks before it puts something in front of them. None as well while the app's window has not the
    * system's focus, and the view again as it has it back with the page still focused; and as the view is hidden, leaves
    * the window or is taken apart, so none of those is held here. Going from one page to another it may be None for a
    * moment between.
    *
    * On the web it is the view's frame being the document's `activeElement` while the document has the focus, and a page
    * of another origin (or a sandboxed one) keeps two changes from the app, which then hears of them only as the pointer
    * comes back over it: the focus going straight from its frame to another's (the first is said meanwhile), and the
    * browser's window left for another while the page is focused (it is said still: ask `Platform.windowFocused()` too,
    * which is true to the moment). On Qt it is Qt WebEngine's view having the focus. On Android a WebView's page is never
    * given the keys, which are the app's, so it is None unless the app gives it them (`focusPage`), or makes the
    * platform's view focusable itself. On iOS it is WebKit's view being what UIKit gives the keys to: touched, or given
    * them (`focusPage`). Always None where no engine shows a page: the JavaFX desktop, a Roku, an Apple TV, a Qt app built without everyui-qt-web. An `Embed`'s guest is not a
    * WebView: its focus is EveryUI's (`Focus`). (0.1.126) */
  val focusedPage: Val[Option[WebView]] = withKeyboard

  /** Whether what is behind a view shows through it where its page is translucent (`clear`, and the page's own ground
    * clear or with alpha), on this platform: the web, Android, iOS and Qt under either renderer. Where it does not (no
    * engine shows a page: the JavaFX desktop, a Roku, an Apple TV, a Qt app built without everyui-qt-web),
    * `whyNotSeenThrough` says why. Under Qt's raster renderer a clear page is seen through while nothing of the app's is
    * drawn over it and no box it is in is drawn through its effect (rounded corners that cut what it holds, a fade), and
    * is drawn on the colour it sits on meanwhile (CONSUMING.md, "Seen through"). (0.1.95) */
  def seenThrough: Boolean = whyNotSeenThrough.isEmpty
  /** Why what is behind a view does not show through it here, None where it does (`seenThrough`). */
  def whyNotSeenThrough: Option[String] = everyui.render.Platform.webNotSeenThrough()

  /** Whether a view says where its page has gone (`address`) on this platform: Qt, Android and iOS. Not the web, where
    * the page is a frame, and one of another origin does not say where it is; nor where no engine shows a page (the JavaFX
    * desktop, a Roku, an Apple TV, a Qt app built without everyui-qt-web). (0.1.111) */
  def followsAddress: Boolean = everyui.render.Platform.webFollowsAddress()

  /** Whether a view asks the app of its page's navigations and stops those it takes (`stopAt`) on this platform: where
    * `followsAddress` is true. (0.1.111) */
  def stopsNavigations: Boolean = everyui.render.Platform.webStopsNavigations()

  /** Why a page cannot be shown in a profile of its own (`fresh`) here, None where it can: Qt, iOS, and Android where the
    * device's web view has profiles (`WebViewFeature.MULTI_PROFILE`) and the app has androidx.webkit. On the web a frame has
    * the browser's cookies; elsewhere no engine shows a page. On Android the first asking loads the engine, on the thread
    * that asks. (0.1.111) */
  def whyNotFresh: Option[String] = everyui.render.Platform.webNotFresh()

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

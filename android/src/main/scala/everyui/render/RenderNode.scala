package everyui.render

import android.app.Activity
import android.content.Context
import android.graphics.{Bitmap, BitmapFactory, Paint, Typeface}
import android.util.{Log, TypedValue}
import android.view.{Choreographer, KeyEvent, MotionEvent, View, ViewGroup}
import android.widget.{EditText, ImageView, TextView}
import everyui.font.{Face, Faces}
import everyui.PlatformKind
import everyui.event.PointerKind

import scala.collection.mutable

/** **The one invention.** The abstract render node, Android edition: a native `View` — a `TextView`, an `ImageView`,
  * or a [[NodeGroup]] holding other nodes.
  *
  * Signature-for-signature the same as its DOM, SceneGraph and JavaFX twins. Units are the screen's pixels, so a
  * 1920x1080 Android TV lays out exactly as the Roku's 1920x1080 design space does. A node's position is its
  * translation: moving it never asks Android for a layout pass, only a size or font change does.
  */
class RenderNode(made: View) {
  private var shown: View = made
  /** Its view: the one it was made with, but for a page's, which has another once it is to be fresh (`setWebFresh`). */
  def view: View = shown
  private var left: Double = 0.0
  private var top: Double = 0.0
  private var rotation: Double = 0.0
  private var explicitWidth: Double = -1.0
  private var explicitHeight: Double = -1.0
  private var face: Face = Faces.OpenSansRegular
  private var fontSize: Double = 32.0
  private var wrapping: Boolean = false
  // where words with no width of their own wrap, kept to their box (setTextLimit); 0 for nowhere
  private var wrapLimit: Double = 0.0
  // where its text sits, by the reading direction (`setTextAlign`)
  private var textAlign: String = "start"
  // which way its words run (`setTextDirection`): "" the app's, "auto" their own, "ltr" or "rtl"
  private var textDirection: String = ""
  // what a video or an audio node plays (`Nodes.video`, `Nodes.audio`)
  private[render] var media: Option[ExoMedia] = None

  if (view.getLayoutParams == null)
    view.setLayoutParams(new ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))

  def getText(): String = view match {
    case t: TextView => t.getText.toString
    case _ => ""
  }

  def setText(text: String): Unit = if (Hop.needed(this)) Hop(() => setText(text)) else view match {
    case t: TextView =>
      // what the face has nothing for (an emoji newer than the device's own fonts) in the app's fallback face
      t.setText(tabbed(FaceSpan.fallen(text, t.getPaint), t))
      if (textDirection == "auto") applyAlign()
      // a string written as several lines is drawn as several lines, wrapping or not. Not wrapping means "do not
      // break these words for me", not "throw away everything after the first newline", which is what a fixed
      // maxLines of 1 did: a two-line subtitle drew its first line inside a box measured for both.
      if (!wrapping) {
        val lines = RenderNode.lineCount(text)
        t.setHorizontallyScrolling(lines <= 1)
        t.setMaxLines(lines)
      }
    case _ => ()
  }

  def getX(): Double = left
  def setX(x: Double): Unit = if (Hop.needed(this)) Hop(() => setX(x)) else {
    left = x
    view.setTranslationX(x.toFloat)
    moved()
    if (tracks.nonEmpty) animate()
  }

  def getY(): Double = top
  def setY(y: Double): Unit = if (Hop.needed(this)) Hop(() => setY(y)) else {
    top = y
    placeY()
    if (tracks.nonEmpty) animate()
  }

  /** Radians, clockwise, about the node's own centre — a View's rotation is degrees, clockwise, and pivots on its
    * centre unless told otherwise. */
  def getRotation(): Double = rotation
  def setRotation(radians: Double): Unit = if (Hop.needed(this)) Hop(() => setRotation(radians)) else {
    rotation = radians
    view.setRotation(math.toDegrees(radians).toFloat)
  }

  /** Drawn larger or smaller about its own centre, which is what a View pivots on unless told otherwise; a web view,
    * laid out larger and shrunk back from its top left (EmbedView.scaleOf), from there and as much smaller again. */
  def setScale(factor: Double): Unit = if (Hop.needed(this)) Hop(() => setScale(factor)) else {
    ownScale = factor
    val by = factor / EmbedView.scaleOf(view)
    view.setScaleX(by.toFloat)
    view.setScaleY(by.toFloat)
  }

  def setFontSize(size: Double): Unit = if (Hop.needed(this)) Hop(() => setFontSize(size)) else view match {
    case t: TextView =>
      fontSize = size
      t.setTextSize(TypedValue.COMPLEX_UNIT_PX, size.toFloat)
      spaceLines(t)
      placeY()
      // a tab's stops are its face's columns, measured again
      if (tabColumns > 0) setTabSize(tabColumns)
    case _ => ()
  }

  /** `"#rrggbb"`. */
  def setColor(hex: String): Unit = if (Hop.needed(this)) Hop(() => setColor(hex)) else view match {
    case t: TextView =>
      val color = android.graphics.Color.parseColor(hex)
      t.setTextColor(color)
      // an empty field's hint, fainter in the same colour: the system theme's own is white in a dark one, on whatever
      // the field is drawn on
      if (t.isInstanceOf[EditText]) t.setHintTextColor(RenderNode.fainter(color))
    case _ => ()
  }

  /** A bundled face (`assets/fonts/`, packaged as the APK's `assets/fonts/`): family, CSS weight, size in pixels. */
  def setFont(family: String, weight: Int, size: Double): Unit = if (Hop.needed(this)) Hop(() => setFont(family, weight, size)) else view match {
    case t: TextView =>
      face = Faces(family, weight)
      fontSize = size
      fontFamily = family
      fontWeight = weight
      // a weighted system face is Android 9's; before it, bold or not is the choice there is
      val upright = if (family.nonEmpty) Host.typeface(face)
        else if (android.os.Build.VERSION.SDK_INT >= 28) Typeface.create(Typeface.DEFAULT, weight, false)
        else Typeface.create(Typeface.DEFAULT, if (weight >= 600) Typeface.BOLD else Typeface.NORMAL)
      // slanted: the family's own italic where one is registered, else the face made italic, which TextView slants
      // itself where the face has none (NORMAL takes that slant off again)
      if (!italic) t.setTypeface(upright, Typeface.NORMAL)
      else Faces.italic(family, weight) match {
        case Some(f) => t.setTypeface(Host.typeface(f), Typeface.NORMAL)
        case None => t.setTypeface(upright, Typeface.ITALIC)
      }
      t.setTextSize(TypedValue.COMPLEX_UNIT_PX, size.toFloat)
      spaceLines(t)
      placeY()
      // a tab's stops are columns of the face, measured again
      if (tabColumns > 0) setTabSize(tabColumns)
    case _ => ()
  }

  /** The laid-out size in pixels. Text is measured with its real font (its advance width, at fractional size) and is
    * one shared line (everyui.font.Face) tall. `Paint.measureText` rounds the width UP to a whole pixel; the run
    * advance is the exact one. */
  /** Always: a node here is measured where it is, in the page or not (only the web's are measured in batches). */
  def onPage: Boolean = true

  def getWidth(): Double =
    if (explicitWidth >= 0.0) explicitWidth
    else view match {
      case _: EditText => 0.0
      case t: TextView =>
        measure(t)
        if (wrapping && wrapLimit > 0.0 && laidOutWidth > wrapLimit) wrapLimit else laidOutWidth
      case _ => 0.0
    }

  /** How wide the words are whole, on their lines, whatever width the view is given. */
  def textWidth(): Double = view match {
    case _: EditText => 0.0
    case t: TextView =>
      measure(t)
      laidOutWidth
    case _ => 0.0
  }

  /** Its width and height, read together (the web reads a node out of the page once for both). */
  def getSize(): (Double, Double) = (getWidth(), getHeight())
  def getHeight(): Double =
    if (explicitHeight >= 0.0) explicitHeight
    else view match {
      case t: TextView if wrapping =>
        measure(t)
        // and as far as its first line is set down to the shared baseline (`placeY`): the lines are drawn that much
        // lower in the box, and the last one's descenders (g, y) were cut by the edge of what held it (a chat
        // bubble's, on a phone at 390 dpi, where the face's baseline and its rounded ascent come a few units apart)
        laidOutHeight + math.max(0.0, restY - top)
      case t: TextView => face.lineHeight(fontSize) * RenderNode.lineCount(t.getText).toDouble
      case _ => 0.0
    }

  private var laidOutText: String = null
  private var laidOutAt: Int = -1
  private var laidOutSize: Float = -1.0f
  private var laidOutFace: Typeface = null
  private var laidOutWidth: Double = 0.0
  private var laidOutHeight: Double = 0.0

  /** What the words come to: measured once, and again only when they, the face or the width they wrap at change.
    * Laying text out is the costliest measurement there is, and a screen of cards asks for it thousands of times a
    * second while it loads.
    *
    * Off the main thread, a view in the window is not measured again, as the main thread may be measuring it: what it
    * measured last is the answer, and it is read again on the main thread once its changes are made there (`Hop`,
    * `Platform.readsLater`). */
  private def measure(t: TextView): Unit = if (!Hop.needed(this)) {
    val text = t.getText
    val paint = t.getPaint
    // wrapped at its width, or at the limit it is held to (setTextLimit); with neither, on the lines its words make (-1)
    val at = if (!wrapping) 0
      else if (explicitWidth >= 0.0) math.max(1, math.round(explicitWidth).toInt)
      else if (wrapLimit > 0.0) math.max(1, math.round(wrapLimit).toInt)
      else -1
    if (at != laidOutAt || paint.getTextSize != laidOutSize || (paint.getTypeface ne laidOutFace) ||
      !sameText(text, laidOutText)) {
      val whole = text.toString
      laidOutText = whole
      laidOutAt = at
      laidOutSize = paint.getTextSize
      laidOutFace = paint.getTypeface
      laidOutWidth =
        if (wrapping) paint.measureText(whole).toDouble
        // styled runs are measured with their styles: an italic or a bold line is wider than its plain letters
        else if (text.isInstanceOf[android.text.Spanned])
          math.max(RenderNode.widest(paint, whole), android.text.Layout.getDesiredWidth(text, paint).toDouble)
        else RenderNode.widest(paint, whole)
      laidOutHeight =
        if (wrapping) {
          // the view measures itself, rather than a StaticLayout built to look like it: a TextView breaks its lines
          // its own way, and words a layout of ours put on two lines were drawn on three
          t.measure(if (at > 0) android.view.View.MeasureSpec.makeMeasureSpec(at, android.view.View.MeasureSpec.EXACTLY)
            else android.view.View.MeasureSpec.makeMeasureSpec(0, android.view.View.MeasureSpec.UNSPECIFIED),
            android.view.View.MeasureSpec.makeMeasureSpec(0, android.view.View.MeasureSpec.UNSPECIFIED))
          t.getMeasuredHeight.toDouble
        } else 0.0
    }
  }

  private def sameText(text: CharSequence, was: String): Boolean = was != null && text.length == was.length && {
    var i = 0
    var same = true
    while (same && i < text.length) {
      if (text.charAt(i) != was.charAt(i)) same = false
      i += 1
    }
    same
  }

  /** Add `child` at the end, MOVING it here if it is somewhere else — as a browser's appendChild, JavaFX and a Roku's
    * SceneGraph all do. Android alone throws for a view that already has a parent, and on a television that throw
    * was the app gone: a component put back into a panel built again (a search's results, reopened) did exactly that. */
  def append(child: RenderNode): Unit = if (Hop.needed(this, child)) Hop.joining(child, () => append(child)) else view match {
    case g: ViewGroup =>
      child.view.getParent match {
        case old: ViewGroup => old.removeView(child.view)
        case _ => ()
      }
      g.addView(child.view)
      NodeGroup.recheck(g)
    case _ => ()
  }

  /** `child` at `index` among this node's children, drawn over those before it and under those after. */
  def insert(child: RenderNode, index: Int): Unit =
    if (Hop.needed(this, child)) Hop.joining(child, () => insert(child, index)) else view match {
    case g: ViewGroup =>
      child.view.getParent match {
        case old: ViewGroup => old.removeView(child.view)
        case _ => ()
      }
      g.addView(child.view, math.max(0, math.min(index, g.getChildCount)))
      NodeGroup.recheck(g)
    case _ => ()
  }

  /** Detach from the parent, if attached. */
  def setMediaHeaders(headers: Map[String, String]): Unit = if (Hop.offThread) Hop(() => setMediaHeaders(headers)) else media.foreach(_.setHeaders(headers))
  def setMediaReaches(reaches: Option[String => Boolean]): Unit = if (Hop.offThread) Hop(() => setMediaReaches(reaches)) else media.foreach(_.setReaches(reaches))
  def setMediaRetries(on: Boolean): Unit = if (Hop.offThread) Hop(() => setMediaRetries(on)) else media.foreach(_.setRetries(on))
  /** A site-absolute path is the APK's asset (Media3's `asset:///`), or the app's server's where it holds none
    * (`Host.address`). */
  def setMediaSource(url: String): Unit = if (Hop.offThread) Hop(() => setMediaSource(url)) else media.foreach { m =>
    val at = Host.address(url)
    m.setSource(if (url.startsWith("/") && !url.startsWith("//") && at.indexOf("://") < 0) "asset:///" + at else at)
  }
  /** Where the next source starts, in seconds: handed to the player with it, before it is prepared. */
  def setMediaStart(seconds: Double): Unit = if (Hop.offThread) Hop(() => setMediaStart(seconds)) else media.foreach(_.setStart(seconds))
  def setMediaSidecars(sidecars: List[everyui.component.MediaSidecar]): Unit = if (Hop.offThread) Hop(() => setMediaSidecars(sidecars)) else media.foreach(_.setSidecars(sidecars))
  def setMediaPlaying(playing: Boolean): Unit = if (Hop.offThread) Hop(() => setMediaPlaying(playing)) else media.foreach(_.setPlaying(playing))
  def setMediaLoop(loop: Boolean): Unit = if (Hop.offThread) Hop(() => setMediaLoop(loop)) else media.foreach(_.setLoop(loop))
  def setMediaMuted(muted: Boolean): Unit = if (Hop.offThread) Hop(() => setMediaMuted(muted)) else media.foreach(_.setMuted(muted))
  def setMediaVolume(volume: Double): Unit = if (Hop.offThread) Hop(() => setMediaVolume(volume)) else media.foreach(_.setVolume(volume))
  def setMediaRate(rate: Double): Unit = if (Hop.offThread) Hop(() => setMediaRate(rate)) else media.foreach(_.setRate(rate))
  /** The centre of a surround stream `db` decibels over the usual, folded to stereo or lifted in place in the player's
    * audio path ([[CenterMixer]]), whether it can reach what is playing, and whether it is heard now. */
  def setMediaCenterMix(db: Double): Unit = if (Hop.offThread) Hop(() => setMediaCenterMix(db)) else media.foreach(_.setCenterMix(everyui.audio.Downmix.clamp(db)))
  def mediaCenterMixes(): Boolean = media.exists(_.centerMixSupported())
  def mediaCenterMixing(): Boolean = media.exists(_.centerMixing())
  /** Voice clarity and night mode, 0 to 1 each, after the centre in the player's audio path ([[ListeningProcessor]]):
    * where the centre mix can reach what is playing, and heard while the sound goes out as PCM through them. */
  def setMediaAids(clarity: Double, night: Double): Unit =
    if (Hop.offThread) Hop(() => setMediaAids(clarity, night))
    else     media.foreach(_.setAids(everyui.audio.VoiceClarity.clamp(clarity), everyui.audio.NightMode.clamp(night)))
  def mediaAidsSupported(): Boolean = media.exists(_.centerMixSupported())
  def mediaAidsHeard(): Boolean = media.exists(_.aidsHeard())
  def setMediaBuffering(named: String): Unit = if (Hop.offThread) Hop(() => setMediaBuffering(named)) else media.foreach(_.setBuffering(named))
  def setMediaCached(cached: Boolean): Unit = if (Hop.offThread) Hop(() => setMediaCached(cached)) else media.foreach(_.setCached(cached))
  def mediaRates(): Boolean = true
  /** Whether the media has enough in hand to play to its end without stopping (`Backdrop`): said once it plays here. */
  def mediaPlaysThrough(): Boolean = true
  def mediaBandwidth(): Long = media.map(_.bandwidth()).getOrElse(0L)
  def mediaBuffering(): Boolean = media.exists(_.buffering())
  def mediaSize(): (Double, Double) = media.map(_.size()).getOrElse((0.0, 0.0))
  /** What is being said on screen at this moment, where this platform hands the words over rather than drawing
    * them itself: on Android nothing draws them, since that is media3-ui and this build merges no resources. */
  def mediaCues(): String = media.map(_.cues()).getOrElse("")
  /** The same, as the file places and styles each one. */
  def mediaCueList(): List[everyui.component.MediaCue] = media.map(_.cueList()).getOrElse(Nil)
  /** The last load the player retried on its own. */
  def mediaRetry(): Option[everyui.component.MediaRetry] = media.flatMap(_.retry())
  /** What is playing, for Android's own now-playing: a media session, with the sound's focus (NowPlayingSession). */
  def setNowPlaying(about: everyui.component.NowPlaying): Unit = if (Hop.offThread) Hop(() => setNowPlaying(about)) else media.foreach(_.setNowPlaying(about))
  /** Hear the sound as it plays, for a visualizer: a tap on the decoded audio (SpectrumTap). */
  def setMediaSpectrum(on: Boolean): Unit = if (Hop.offThread) Hop(() => setMediaSpectrum(on)) else media.foreach(_.setSpectrum(on))
  def mediaBands(): List[Double] = media.map(_.bands()).getOrElse(Nil)
  /** Whether it plays on in a corner of the screen while the app shows something else: never of a player here. */
  def mediaInCorner(): Boolean = false

  // ---- a page of the web ----

  /** Show this address. */
  def setWebSource(url: String): Unit = if (Hop.offThread) Hop(() => setWebSource(url)) else if (webSandbox != null) {
    webSession = java.lang.Long.toString((math.random() * 1.0e12).toLong, 36)
    // a site-absolute path is the APK's page, or the app's server's where it holds none (Host.address)
    val at = Host.address(url)
    val packaged = url.startsWith("/") && !url.startsWith("//") && at.indexOf("://") < 0
    webSandbox.load(if (packaged) "file:///android_asset/" + at else at, url)
  }

  /** Who the page is told is asking, for the loads after this one; empty is the engine's own. */
  def setWebAgent(agent: String): Unit = if (Hop.offThread) Hop(() => setWebAgent(agent)) else view match {
    case w: android.webkit.WebView =>
      webAgent = agent
      w.getSettings.setUserAgentString(if (agent.trim.isEmpty) null else agent)
    case _ => ()
  }

  /** The page sandboxed with `flags` allowed, as near as Android's WebView comes to it (WebSandbox). */
  def setWebSandbox(flags: Option[Set[String]]): Unit = if (Hop.offThread) Hop(() => setWebSandbox(flags)) else if (webSandbox != null) webSandbox.set(flags)

  /** The view drawn clear rather than on its ground, so a transparent page shows what is behind it. */
  def setWebClear(clear: Boolean): Unit = if (Hop.offThread) Hop(() => setWebClear(clear))
    else if (webSandbox != null) webSandbox.drawClear(clear)

  /** What the view is drawn on where it is not clear (WebView's: the theme's until its page has painted, then black). */
  def setWebGround(ground: everyui.Color): Unit = if (Hop.offThread) Hop(() => setWebGround(ground))
    else if (webSandbox != null)
      webSandbox.drawOn(android.graphics.Color.argb(ground.alphaInt, ground.redInt, ground.greenInt, ground.blueInt))

  /** Whether the page says what it shows as it comes: a page's node, through its client (PageClient). */
  def webReportsLoads(): Boolean = webSandbox != null
  /** Told as the page last shown commits its first frame to be drawn (a sandboxed one: as it has loaded). */
  def onWebPainted(f: () => Unit): Unit = if (webSandbox != null) webSandbox.painted = f
  /** Told as the page last shown has finished loading, whether it loaded or not. */
  def onWebLoaded(f: () => Unit): Unit = if (webSandbox != null) webSandbox.loaded = f

  /** Told the page's address as each navigation of its top document commits (WebView.address). */
  def onWebAddress(f: String => Unit): Unit = if (webSandbox != null) webSandbox.addressed = f
  /** Told as the page takes the keyboard or loses it (WebView.focusedPage). */
  def onWebFocus(f: () => Unit): Unit = webKeyed = f
  /** Whether its page has the keyboard: its view has the window's focus (which `Nodes.dress` keeps from it, the keys
    * being the app's), and the window the system's. */
  def webHasFocus(): Boolean = view match {
    case w: android.webkit.WebView => !webReleased && w.hasFocus && Platform.windowFocused()
    case _ => false
  }
  /** Said by the page's view as it takes the focus (`has`) or loses it; the window's own coming and going, which leave a
    * view's focus as it is, are heard while it has it. */
  private[render] def webFocus(has: Boolean): Unit = {
    if (!has && webGiven) {
      webGiven = false
      RenderNode.keyedPage = None
      view.setFocusableInTouchMode(false)
      view.setFocusable(false)
    }
    webWindow.foreach(stop => stop())
    webWindow = if (has && !webReleased) List(Platform.onFocus(() => webKeyed()), Platform.onBlur(() => webKeyed())) else Nil
    webKeyed()
  }
  /** Whether its page can be given the keys (WebView.focusPage). */
  def webTakesFocus(): Boolean = !webReleased && webSandbox != null
  /** The keys given to the page (`on`), its view focusable for as long as it has them (`webFocus`), or taken back where
    * it has them, the keyboard on the screen with them. The app still hears each key first, as on Qt, and Back is the
    * app's alone. */
  def focusWeb(on: Boolean): Unit = if (Hop.offThread) Hop(() => focusWeb(on)) else view match {
    case w: android.webkit.WebView if on && !webReleased =>
      if (!w.hasFocus) {
        webGiven = true
        w.setFocusable(true)
        w.setFocusableInTouchMode(true)
        if (w.requestFocus()) RenderNode.keyedPage = Some(this) else webFocus(false)
      }
    case w: android.webkit.WebView if !on && webGiven && w.hasFocus =>
      Host.activity.getSystemService(Context.INPUT_METHOD_SERVICE).asInstanceOf[android.view.inputmethod.InputMethodManager]
        .hideSoftInputFromWindow(w.getWindowToken, 0)
      // to the root, as a field's goes (`RenderNode.release`)
      Host.root.setFocusableInTouchMode(true)
      Host.root.requestFocus()
      ()
    case _ => ()
  }
  // whether its view is focusable because the app gave its page the keys
  private var webGiven: Boolean = false
  private var webKeyed: () => Unit = () => ()
  private var webWindow: List[() => Unit] = Nil
  /** Asked of each address the page's top document is about to go to, on the main thread (WebView.stopAt; PageClient). */
  def setWebStopAt(f: Option[String => Boolean]): Unit = if (Hop.offThread) Hop(() => setWebStopAt(f))
    else if (webSandbox != null) webSandbox.stopAt = f

  /** The page in a profile of its own (`on`: WebFresh), or in the one the app's pages share again. A web view is given its
    * profile before anything else is done with it and keeps it, so the page has a new view in the old one's place, with
    * what the app has said of the page so far and drawn where the old one was; what listens to the node's view (its
    * touches) is put on it after, so this comes first. `refused` told why, where the engine had no profile to give after
    * all: the view then shows no page but its own words (WebSandbox.load). */
  def setWebFresh(on: Boolean, refused: String => Unit): Unit = if (Hop.offThread) Hop(() => setWebFresh(on, refused)) else view match {
    case old: android.webkit.WebView if webSandbox != null && !webReleased && (on || webProfile.nonEmpty || webSandbox.unkept) =>
      val page = new android.webkit.WebView(Host.activity)
      val had: Either[String, String] = if (on) WebFresh.give(page) else Right("")
      val before = webSandbox
      val profile = webProfile
      webProfile = had.toOption.filter(_.nonEmpty)
      Nodes.dress(this, page, webBridge)
      if (webAgent.trim.nonEmpty) page.getSettings.setUserAgentString(webAgent)
      webSandbox.takeOver(before)
      webSandbox.unkept = had.isLeft
      page.setTranslationX(old.getTranslationX)
      page.setTranslationY(old.getTranslationY)
      page.setRotation(old.getRotation)
      page.setPivotX(old.getPivotX)
      page.setPivotY(old.getPivotY)
      page.setScaleX(old.getScaleX)
      page.setScaleY(old.getScaleY)
      page.setAlpha(old.getAlpha)
      page.setVisibility(old.getVisibility)
      page.setElevation(old.getElevation)
      page.setContentDescription(old.getContentDescription)
      page.setImportantForAccessibility(old.getImportantForAccessibility)
      page.setId(old.getId)
      Option(old.getLayoutParams).foreach(p => page.setLayoutParams(p))
      val at = old.getParent match {
        case group: ViewGroup =>
          val index = group.indexOfChild(old)
          group.removeView(old)
          Some((group, index))
        case _ => None
      }
      shown = page
      at.foreach((group, index) => group.addView(page, index))
      letGoPage(old, profile, before.isAsking)
      had.left.foreach(refused)
    case _ => ()
  }

  /** The page's cookies for `url`, from its own profile where it has one (a download of its: DownloadSave). */
  private[render] def webCookies(url: String): Option[String] = {
    val jar = webProfile match {
      case Some(name) => WebFresh.cookies(name)
      case None => Some(android.webkit.CookieManager.getInstance())
    }
    jar.flatMap(c => Option(c.getCookie(url)))
  }

  private[render] var webBridge: String = ""
  private var webAgent: String = ""
  // the profile the page has of its own (WebFresh), None for the one the app's pages share
  private var webProfile: Option[String] = None

  /** Say something to the page, in its own language. */
  def runWebScript(script: String): Unit = if (Hop.offThread) Hop(() => runWebScript(script)) else view match {
    case w: android.webkit.WebView => if (webSandbox == null || !webSandbox.sandboxed) w.evaluateJavascript(script, null)
    case _ => ()
  }

  /** Hear what the page says back. */
  def onWebMessage(f: String => Unit): Unit = webListener = f

  /** A sandboxed page heard too (`on`): lent the bridge, which is all it is lent, the page loaded again with it. */
  def setWebHearSandboxed(on: Boolean): Unit = if (Hop.offThread) Hop(() => setWebHearSandboxed(on)) else if (webSandbox != null) webSandbox.hear(on)

  /** `request` posted to the page as `{everyui: "ask", session, id, request}`, as a page of the web is posted it; its
    * reply comes back through the bridge (`webSaid`). False where there is no page, or a sandboxed one is not heard. */
  def askWeb(id: Int, request: String): Boolean = view match {
    case w: android.webkit.WebView if webSandbox != null && webSandbox.heard && webSession.nonEmpty =>
      val message = new org.json.JSONObject().put("everyui", "ask").put("session", webSession).put("id", id)
        .put("request", request)
      val post = "window.postMessage(" + message.toString + ", '*')"
      if (Hop.offThread) Hop(() => w.evaluateJavascript(post, null)) else w.evaluateJavascript(post, null)
      true
    case _ => false
  }

  def onWebReply(f: (Int, String) => Unit): Unit = webReplier = f

  // no frame inside the page is heard apart from it here
  def onWebFrameMessage(f: Option[(String, String) => Unit]): Unit = ()
  /** What a download from the page is handed to (PageDownloads): the WebView's `onDownload`, saving it by default. */
  def onWebDownload(f: everyui.component.WebDownload => Unit): Unit = webDownload = f
  // ---- a rich document's editing surface: none here yet (Platform.richEditing); the editor edits its Markdown ----
  def setRichDoc(doc: everyui.rich.RichDoc, selection: everyui.rich.RichRange): Unit = ()
  def setRichLook(look: everyui.rich.RichLook, placeholder: String, readOnly: Boolean): Unit = ()
  def setRichGhost(at: everyui.rich.RichPos, lines: List[String]): Unit = ()
  def onRichInput(f: everyui.rich.RichInput => Unit): Unit = ()
  def onRichKeys(f: everyui.event.KeyEvent => Boolean): Unit = ()
  def onRichHeight(f: Double => Unit): Unit = ()
  def focusRich(selection: everyui.rich.RichRange): Unit = ()
  def richSelection(): Option[everyui.rich.RichRange] = None

  /** Heard no more, and the view destroyed: the app is done with the page. Taken off the screen only, a web view
    * kept its page running (its script, its timers, what it said over the bridge) and its page process alive and
    * holding its memory until the collector happened on the view, if it ever did: on a television short of memory the
    * system went on killing processes and the app on collecting for half a minute after a trailer had gone. It is
    * taken out of its parent first, as a web view destroyed while still in a window is not let go of whole. */
  def releaseWeb(): Unit = if (Hop.offThread) Hop(() => releaseWeb()) else {
    webListener = _ => ()
    webReplier = (_, _) => ()
    webDownload = _ => ()
    webKeyed = () => ()
    webFocus(false)
    if (webSandbox != null) {
      webSandbox.painted = () => ()
      webSandbox.loaded = () => ()
      webSandbox.addressed = _ => ()
      webSandbox.stopAt = None
    }
    view match {
      // an embed's web view lets itself go (EmbedView.release)
      case w: android.webkit.WebView if !webReleased && !w.isInstanceOf[EmbedView] =>
        webReleased = true
        remove()
        letGoPage(w, webProfile, webSandbox != null && webSandbox.isAsking)
      case _ => ()
    }
  }

  // a page's view, in no parent now, ended, and the profile of its own it had emptied once it is; in a turn of its own
  // where the app lets it go as it answers `stopAt` (`asking`): the engine has its answer first
  private def letGoPage(w: android.webkit.WebView, profile: Option[String], asking: Boolean): Unit =
    if (asking) { new android.os.Handler(android.os.Looper.getMainLooper).post(() => letGoPage(w, profile, false)); () }
    else try {
      w.stopLoading()
      // (its cache is its profile's: emptied by it where the shared one's is kept)
      if (profile.nonEmpty) w.clearCache(true)
      w.loadUrl("about:blank")
      w.onPause()
      w.removeAllViews()
      w.destroy()
      profile.foreach(WebFresh.empty)
    }
    catch { case t: Throwable => Platform.log("[web] the page could not be let go of: " + t.toString) }

  private var webReleased = false

  private[render] var webListener: String => Unit = _ => ()
  private[render] var webSandbox: WebSandbox = null
  private[render] var webDownload: everyui.component.WebDownload => Unit = _.save()
  private var webReplier: (Int, String) => Unit = (_, _) => ()
  private var webSession: String = ""

  // a reply to `askWeb` (its JSON) goes to whatever asked, where it is this page's; anything else is heard
  private[render] def webSaid(message: String): Unit =
    if (message.startsWith("{\"everyui\":\"reply\"")) {
      try {
        val reply = new org.json.JSONObject(message)
        if (reply.optString("session") == webSession && reply.has("id"))
          webReplier(reply.getInt("id"), Option(reply.opt("reply")).map(_.toString).getOrElse(""))
      }
      catch { case _: org.json.JSONException => webListener(message) }
    }
    else webListener(message)

  // ---- an embed (everyui.component.Embed, Nodes.embed): a web guest in an EmbedView of its own ----
  private def embedView: Option[EmbedView] = view match {
    case e: EmbedView => Some(e)
    case _ => None
  }
  def embedId(): String = embedView.map(_.id).getOrElse("")
  def embedRuntime(): String = embedView.map(_.id).getOrElse("")
  def embedSend(message: String): Unit = if (Hop.offThread) Hop(() => embedSend(message)) else embedView.foreach(_.send(message))
  def onEmbedMessage(f: String => Unit): Unit = if (Hop.offThread) Hop(() => onEmbedMessage(f)) else embedView.foreach(_.hear(f))
  def focusEmbed(on: Boolean): Unit = if (Hop.offThread) Hop(() => focusEmbed(on)) else embedView.foreach(_.focus(on))
  def onEmbedFocus(f: Boolean => Unit): Unit = if (Hop.offThread) Hop(() => onEmbedFocus(f)) else embedView.foreach(_.onFocus(f))
  def releaseEmbed(): Unit = if (Hop.offThread) Hop(() => releaseEmbed()) else embedView.foreach(_.release())

  /** What to hear and read this in, where the file carries a choice. Said before the source, so the selector picks
    * with it rather than picking the file's own default and switching afterwards. */
  def setMediaLanguages(audio: String, text: String): Unit = if (Hop.offThread) Hop(() => setMediaLanguages(audio, text)) else media.foreach(_.languages(audio, text))

  def mediaTracks(): List[everyui.component.MediaTrack] = media.map(_.tracks()).getOrElse(Nil)
  def mediaDiagnostics(): everyui.component.MediaDiagnostics =
    media.map(_.diagnostics()).getOrElse(everyui.component.MediaDiagnostics())
  def selectMediaTrack(kind: String, id: String): Unit = if (Hop.offThread) Hop(() => selectMediaTrack(kind, id)) else media.foreach(_.selectTrack(kind, id))
  def setMediaText(choice: everyui.component.TextChoice): Unit = if (Hop.offThread) Hop(() => setMediaText(choice)) else media.foreach(_.chooseText(choice))
  def setMediaCover(cover: Boolean): Unit = if (Hop.offThread) Hop(() => setMediaCover(cover)) else media.foreach(_.setCover(cover))
  def setMediaDirect(direct: Boolean): Unit = if (Hop.offThread) Hop(() => setMediaDirect(direct)) else media.foreach(_.setDirect(direct))
  // an effect (AudioPlayer.effect) plays here as any sound does, mixed with the rest
  def setMediaEffect(effect: Boolean): Unit = ()
  def getMediaPosition(): Double = media.map(_.position()).getOrElse(0.0)
  def getMediaDuration(): Double = media.map(_.duration()).getOrElse(0.0)
  def seekMedia(seconds: Double): Unit = if (Hop.offThread) Hop(() => seekMedia(seconds)) else media.foreach(_.seek(seconds))
  def onMediaEvent(f: String => Unit): Unit = if (Hop.offThread) Hop(() => onMediaEvent(f)) else media.foreach(_.onEvent(f))
  def releaseMedia(): Unit = if (Hop.offThread) Hop(() => releaseMedia()) else media.foreach(_.release())

  def remove(): Unit = if (Hop.needed(this)) Hop(() => remove()) else view.getParent match {
    case g: ViewGroup =>
      g.removeView(view)
      NodeGroup.recheck(g)
    case _ => ()
  }

  /** Done with for good (`Component.dispose`): nothing to let go here, a view no longer held being the collector's. */
  def dispose(): Unit = ()

  def setWidth(width: Double): Unit = if (Hop.needed(this)) Hop(() => setWidth(width)) else {
    explicitWidth = width
    val params = view.getLayoutParams
    params.width = math.max(0L, math.round(width * EmbedView.scaleOf(view))).toInt
    view.setLayoutParams(params)
    sharpen()
    if (movingPlayer != null) movingPlayer.resized()
    NodeGroup.recheck(view)
  }

  def setHeight(height: Double): Unit = if (Hop.needed(this)) Hop(() => setHeight(height)) else {
    explicitHeight = height
    val params = view.getLayoutParams
    params.height = math.max(0L, math.round(height * EmbedView.scaleOf(view))).toInt
    view.setLayoutParams(params)
    sharpen()
    if (movingPlayer != null) movingPlayer.resized()
    NodeGroup.recheck(view)
  }

  /** `"#rrggbb"`, or `""` for transparent. */
  private var background: Int = 0
  private var radius: Float = 0f
  private var borderWidth: Int = 0
  private var borderColor: Int = 0
  def setBackgroundColor(hex: String): Unit = if (Hop.needed(this)) Hop(() => setBackgroundColor(hex)) else {
    // Android wants #aarrggbb; the seam says #rrggbb or #rrggbbaa
    background = if (hex.isEmpty) 0 else RenderNode.color(hex)
    paintBackground()
  }
  def setRadius(r: Double): Unit = if (Hop.needed(this)) Hop(() => setRadius(r)) else {
    radius = r.toFloat
    paintBackground()
    // a picture is cut to its rounded box, as the web's border-radius cuts an <img>: to the outline of its ground,
    // whose corners are rounded with it, which the GPU clips to as it draws, cheaply. Its ground alone was rounded, and
    // the picture drawn square over it (Voidcraft's menu pictures, `MenuPictureView`, on a phone)
    view match {
      case i: ImageView => i.setClipToOutline(radius > 0f)
      // rounded, a box that cuts what it holds cuts to its outline; square again, maybe at its exact edges (cutExactly)
      case g: ViewGroup if cutTo != null => cutExactly(g)
      case _ => ()
    }
  }
  /** An edge `width` pixels wide, inside the box. */
  def setBorder(width: Double, hex: String): Unit = if (Hop.needed(this)) Hop(() => setBorder(width, hex)) else {
    borderWidth = if (hex.isEmpty) 0 else math.round(width).toInt
    borderColor = if (hex.isEmpty) 0 else RenderNode.color(hex)
    paintBackground()
  }
  private var gradient: Array[Int] = Array.empty
  private var orientation = android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT
  /** A linear gradient over the box (`everyui.Gradient`'s encoding, its stops evenly spaced here), or none for `""`. */
  /** A radial gradient, its centre `x`, `y` and its radius in pixels (the box `width` by `height`), its stops from the
    * centre out: the platform's own radial drawable. */
  def setRadialGradient(x: Double, y: Double, radius: Double, width: Double, height: Double, stops: String): Unit = if (Hop.needed(this)) Hop(() => setRadialGradient(x, y, radius, width, height, stops)) else {
    setGradient(0.0, stops)
    radial = if (stops.isEmpty) None
      else Some(((if (width > 0.0) x / width else 0.5).toFloat, (if (height > 0.0) y / height else 0.5).toFloat,
        math.max(0.01, radius * Host.scale).toFloat))
    paintBackground()
  }
  // a radial gradient's centre (fractions of the box) and radius (pixels), where the gradient is one
  private var radial: Option[(Float, Float, Float)] = None
  /** No mask: drawn whole. */
  def setMask(angle: Double, x: Double, y: Double, radius: Double, stops: String): Unit = ()
  /** The first layer is drawn, as the view's elevation (`setShadow`). */
  def setShadowLayers(layers: String): Unit = ()
  /** What is behind shows sharp: a view blurs only its own drawing. */
  def setBackdropBlur(radius: Double): Unit = ()

  def setGradient(angle: Double, stops: String): Unit = if (Hop.needed(this)) Hop(() => setGradient(angle, stops)) else {
    radial = None
    val decoded = everyui.Gradient.decode(stops)
    gradient = decoded.map { case (hex, _) => RenderNode.color(hex) }.toArray
    gradientAt = decoded.map(_._2).toArray
    gradientAngle = angle
    orientation = RenderNode.orientation(angle)
    paintBackground()
  }
  /** The letters in the gradient's first colour. */
  def setTextGradient(angle: Double, stops: String): Unit =
    everyui.Gradient.decode(stops).headOption.foreach { case (hex, _) => setColor(hex) }
  /** No shadow is drawn. */
  /** A View's own shadow, which the platform draws from its outline: the colour is the glow's, and the blur its
    * elevation. A raised node also draws above its neighbours, which is what a card growing under the focus wants. */
  /** A gaussian blur of deviation `radius` (the web's `filter: blur()`): a RenderEffect on Android 12 and later, and
    * before it a container or a picture blurred by hand (SoftBlur); anything else is drawn sharp there. */
  def setBlur(radius: Double): Unit =
    if (Hop.needed(this)) Hop(() => setBlur(radius))
    else {
      if (android.os.Build.VERSION.SDK_INT >= 31) {
        val r = SoftBlur.radius(radius).toFloat
        view.setRenderEffect(if (radius <= 0.0) null
        else android.graphics.RenderEffect.createBlurEffect(r, r, android.graphics.Shader.TileMode.CLAMP))
      }
      else view match {
        case g: NodeGroup => g.blur(radius)
        case p: PictureView => p.blur(radius)
        case _ => ()
      }
      // drawn past its box, over what is beside it (`Overlap`)
      view match {
        case d: DrawnGround if d.blurred != (radius > 0.0) =>
          d.blurred = radius > 0.0
          NodeGroup.recheck(view)
        case _ => ()
      }
    }
  def setShadow(x: Double, y: Double, blur: Double, hex: String): Unit =
    if (Hop.needed(this)) Hop(() => setShadow(x, y, blur, hex))
    else {
      if (hex.isEmpty) view.setElevation(0f)
      else {
        val colour = android.graphics.Color.parseColor(hex)
        // a coloured shadow is Android 9's; before it the glow is the platform's own dark one, which still lifts
        if (android.os.Build.VERSION.SDK_INT >= 28) {
          view.setOutlineSpotShadowColor(colour)
          view.setOutlineAmbientShadowColor(colour)
        }
        view.setElevation((blur / 2.0).toFloat)
      }
      // a shadow lies under what is beside it (`Overlap`)
      NodeGroup.recheck(view)
    }
  /** A hardware layer: the view is drawn into a texture once, and again only when it changes. The texture is the view's
    * own size in its own units, which the render root is scaled from (`Host.scaleRoot`, the display's density): it is
    * drawn stretched, and words in it would be soft. EveryUI caches only the screen's washes (`ScreenManager.washes`),
    * gradients a stretch does not show in; an app's `cached` node is as soft on a phone. */
  def setCached(cached: Boolean): Unit =
    if (Hop.needed(this)) Hop(() => setCached(cached)) else     view.setLayerType(if (cached) View.LAYER_TYPE_HARDWARE else View.LAYER_TYPE_NONE, null)

  private var tracks: List[everyui.motion.Track] = Nil
  /** The motion's animators, run only while the view is in a window and shown (Motion): made on first use. */
  private var motion: Motion = null
  private def moves: Motion = {
    if (motion == null) motion = new Motion(view, () => animators(), () => still(), box => reach(box))
    motion
  }

  /** Where the motion may take `box` (in the view) over its cycle, in the parent from the view's own place
    * (MotionReach): from where the node is placed, turned and scaled of its own. */
  private def reach(box: android.graphics.RectF): Unit = {
    val at = Array(box.left.toDouble, box.top.toDouble, box.right.toDouble, box.bottom.toDouble)
    val by = ownScale / EmbedView.scaleOf(view)
    MotionReach(at, tracks, left, restY, view.getPivotX.toDouble, view.getPivotY.toDouble, rotation != 0.0, by, by)
    box.set(at(0).toFloat, at(1).toFloat, at(2).toFloat, at(3).toFloat)
  }

  /** Each track an animator of the view's own properties, repeating: a position moves the translation the node is
    * placed by, from where it is placed. */
  /** What the motion is for, told when it is set (a Roku logs it for everyui_debug_motion; the idle audit here). */
  def setMotionOwner(owner: () => String): Unit = if (Hop.needed(this)) Hop(() => setMotionOwner(owner)) else moves.owner = owner
  def setMotion(motion: List[everyui.motion.Track]): Unit = if (Hop.needed(this)) Hop(() => setMotion(motion)) else {
    tracks = motion
    // a group a motion fades says whether its drawing overlaps itself before the fade begins (`Overlap`)
    view match {
      case g: NodeGroup =>
        val fades = motion.exists(_.property == everyui.motion.Track.Opacity)
        if (fades != g.fading) {
          g.fading = fades
          if (fades) g.invalidate()
        }
      case _ => ()
    }
    animate()
  }

  private def animate(): Unit = if (tracks.nonEmpty || motion != null) moves.set(tracks.nonEmpty)

  // its own scale and opacity, which a motion's are drawn over (`setScale`, `setOpacity`)
  private var ownScale: Double = 1.0
  private var ownOpacity: Double = 1.0
  // the properties the running animators move (`Track.property`), which go back to the node's own as they stop
  private var moving: List[String] = Nil

  /** What the stopped animators moved, back as the node has it: an animator let go leaves its properties where it
    * stood (a busy Sync glyph turned into a done tick was drawn at the turn's last angle). */
  private def still(): Unit = {
    import everyui.motion.Track
    moving.foreach {
      case Track.Position =>
        view.setTranslationX(left.toFloat)
        view.setTranslationY(restY.toFloat)
      case Track.Rotation => view.setRotation(math.toDegrees(rotation).toFloat)
      case Track.Opacity => view.setAlpha(ownOpacity.toFloat)
      case _ =>
        val by = (ownScale / EmbedView.scaleOf(view)).toFloat
        view.setScaleX(by)
        view.setScaleY(by)
    }
    moving = Nil
  }

  private def animators(): List[android.animation.ValueAnimator] = {
    import android.animation.{Keyframe, ObjectAnimator, PropertyValuesHolder, ValueAnimator}
    import everyui.motion.Track
    moving = tracks.map(_.property)
    tracks.map { track =>
      def holder(name: String, value: everyui.motion.Keyframe => Double): PropertyValuesHolder =
        PropertyValuesHolder.ofKeyframe(name, track.keys.map(k => Keyframe.ofFloat(k.at.toFloat, value(k).toFloat))*)
      val holders = track.property match {
        case Track.Position => List(holder("translationX", k => left + k.a), holder("translationY", k => restY + k.b))
        case Track.Rotation => List(holder("rotation", k => math.toDegrees(k.a)))
        case Track.Opacity => List(holder("alpha", k => k.a))
        case _ => List(holder("scaleX", k => k.a), holder("scaleY", k => k.b))
      }
      val animator = ObjectAnimator.ofPropertyValuesHolder(view, holders*)
      animator.setDuration((track.seconds * 1000.0).toLong)
      animator.setStartDelay((track.delay * 1000.0).toLong)
      animator.setRepeatCount(ValueAnimator.INFINITE)
      animator.setInterpolator(new android.view.animation.LinearInterpolator)
      animator
    }
  }

  /** Each line of wrapped text `advance` pixels below the last: the gap the face leaves, opened or closed to that. */
  def setLineHeight(advance: Double): Unit = if (Hop.needed(this)) Hop(() => setLineHeight(advance)) else view match {
    case t: TextView =>
      lineAdvance = advance
      spaceLines(t)
    case _ => ()
  }

  private var lineAdvance: Double = 0.0

  /** Slanted or upright (the face set again, `setFont`); the measured width is the slanted words'. */
  def setItalic(on: Boolean): Unit = if (Hop.needed(this)) Hop(() => setItalic(on)) else if (on != italic) {
    italic = on
    setFont(fontFamily, fontWeight, fontSize)
  }
  private var italic: Boolean = false
  private var fontFamily: String = ""
  private var fontWeight: Int = 400

  /** Extra space after each letter, in pixels. Android spaces letters in ems, so it is the pixels over the size (which
    * `FontFeature` sets first); the measured width takes it. */
  /** A variable face's optical sizing and axes: a browser's to set (`FontFeature.opticalSizing`); drawn here as the
    * platform draws the face. */
  def setFontAxes(opticalSizing: String, variations: String): Unit = ()
  def setLetterSpacing(px: Double): Unit = if (Hop.needed(this)) Hop(() => setLetterSpacing(px)) else view match {
    case t: TextView =>
      t.setLetterSpacing(if (fontSize > 0.0) (px / fontSize).toFloat else 0f)
      laidOutText = null
    case _ => ()
  }

  /** The TextView's own line spacing, to the advance asked for at its current face and size (which it depends on). */
  private def spaceLines(t: TextView): Unit = if (lineAdvance > 0.0) {
    val metrics = t.getPaint.getFontMetrics
    t.setLineSpacing((lineAdvance - (metrics.descent - metrics.ascent)).toFloat, 1.0f)
    laidOutAt = -1 // the words take a different height now
  }
  /** A link is followed by its click; there is no address to show. */
  def setHref(href: String, newTab: Boolean): Unit = ()
  /** A drop-down draws itself here (`everyui.component.Select`): the node is its words. */
  def setOptions(labels: List[String]): Unit = ()
  /** A drop-down's look, its open list in the theme's colours: a browser's only, a drop-down drawing itself here. */
  def setDropDown(background: String, text: String, highlight: String, chosen: String, edge: String,
                  inset: Double): Unit = ()
  /** Styled runs as spans of one text: each run's colour, marking, weight, slant, size, strike and underline, and a
    * link followed by a tap (its family is the paragraph's); a run's `title` is the view's tip as a hover is over it. */
  def setRuns(runs: List[everyui.text.TextRun], follow: String => Unit): Unit = if (Hop.needed(this)) Hop(() => setRuns(runs, follow)) else view match {
    case t: TextView =>
      val text = new android.text.SpannableStringBuilder()
      val span: (Any, Int, Int) => Unit = (what, from, to) =>
        text.setSpan(what, from, to, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
      val tips = Vector.newBuilder[(Int, Int, String)]
      val placed = Vector.newBuilder[(Int, Int, everyui.text.TextRun)]
      // (the same picture goes on, one that moves from where it is, as the words are given again: an answer streaming in)
      var before = pictureSpans
      var pictures: List[PictureSpan] = Nil
      runs.foreach { run =>
        val from = text.length
        text.append(run.text)
        val to = text.length
        if (to > from && run.title.nonEmpty) tips += ((from, to, run.title))
        if (to > from) placed += ((from, to, run))
        if (to > from) {
          if (run.color.nonEmpty) span(new android.text.style.ForegroundColorSpan(RenderNode.color(run.color)), from, to)
          // a highlighted passage's wash in place of a code span's, and its line under it
          if (run.mark.nonEmpty) span(new MarkSpan(RenderNode.color(run.mark),
            if (run.markLine.isEmpty) 0 else RenderNode.color(run.markLine)), from, to)
          else if (run.background.nonEmpty)
            span(new android.text.style.BackgroundColorSpan(RenderNode.color(run.background)), from, to)
          val bold = run.weight >= 600
          // the family's own italic where it has one, rather than its upright letters slanted
          val slanted =
            if (run.italic) everyui.font.Faces.italic(face.family, if (run.weight > 0) run.weight else face.weight) else None
          slanted.foreach(f => span(new FaceSpan(Host.typeface(f)), from, to))
          if (bold || (run.italic && slanted.isEmpty)) span(new android.text.style.StyleSpan(
            if (bold && run.italic && slanted.isEmpty) Typeface.BOLD_ITALIC else if (bold) Typeface.BOLD
            else Typeface.ITALIC), from, to)
          if (run.size > 0.0) span(new android.text.style.AbsoluteSizeSpan(math.round(run.size).toInt), from, to)
          run.letterSpacing.foreach(px => span(new SpacingSpan(px), from, to))
          // a picture in place of the words, drawn again once it is in
          if (run.image.nonEmpty) {
            val picture = before.find(_.uri == run.image).getOrElse(new PictureSpan(run.image, t))
            before = before.filterNot(_ eq picture)
            pictures = picture :: pictures
            picture.play(runsPlaying)
            span(picture, from, to)
          }
          if (run.strike) span(new android.text.style.StrikethroughSpan(), from, to)
          if (run.underline) span(new android.text.style.UnderlineSpan(), from, to)
          // a link followed by a tap on it; its colour and underline are the run's own
          if (run.href.nonEmpty) {
            val href = run.href
            span(new android.text.style.ClickableSpan {
              override def onClick(widget: android.view.View): Unit = follow(href)
              override def updateDrawState(paint: android.text.TextPaint): Unit = ()
            }, from, to)
          }
        }
      }
      // a tap reaches a link's span only through a movement method, which leaves the focus to the focus layer
      if (runs.exists(_.href.nonEmpty) && !t.getMovementMethod.isInstanceOf[android.text.method.LinkMovementMethod]) {
        t.setMovementMethod(android.text.method.LinkMovementMethod.getInstance())
        t.setHighlightColor(android.graphics.Color.TRANSPARENT)
        t.setFocusable(false)
      }
      t.setText(tabbed(FaceSpan.fallen(text, t.getPaint), t))
      // each run's tip (`TextRun.title`) the view's as the pointer is over it: a mouse's or a stylus's hover
      runTips = tips.result()
      runsPlaced = placed.result()
      before.foreach(_.play(false))
      pictureSpans = pictures
      if (runTips.nonEmpty) hearHover()
      if (textDirection == "auto") applyAlign()
      // as many lines as the runs are written as, where they are not wrapped (see setText)
      if (!wrapping) {
        val lines = RenderNode.lineCount(text)
        t.setHorizontallyScrolling(lines <= 1)
        t.setMaxLines(lines)
      }
    case _ => ()
  }

  /** Whether the pictures among its runs' words that have more than one frame (a custom emoji, a GIF) move: off until
    * told. Android
    * draws each again where it is by itself (`PictureSpan`): the words are neither drawn nor laid out for a frame */
  def setRunsPlaying(on: Boolean): Unit = if (Hop.needed(this)) Hop(() => setRunsPlaying(on)) else {
    runsPlaying = on
    pictureSpans.foreach(_.play(on))
  }
  private var runsPlaying = false
  // the pictures among its words
  private var pictureSpans: List[PictureSpan] = Nil

  private var gradientAt: Array[Double] = Array.empty
  private var gradientAngle: Double = 0.0

  private def paintBackground(): Unit = {
    val quarter = ((math.round(gradientAngle / 90.0) % 4 + 4) % 4).toInt
    if (gradient.length >= 2 && radial.isEmpty && radius == 0f && borderWidth == 0 && math.abs(gradientAngle / 90.0 - math.round(gradientAngle / 90.0)) < 0.01)
      view.setBackground(RenderNode.strip(gradient, gradientAt, quarter))
    else paintShape()
    // whether any of it shows, for whether what it holds lies on a ground (`Overlap`): a box rounded and clear keeps a
    // clear drawable for its outline
    view match {
      case d: DrawnGround =>
        val fill = if (gradient.nonEmpty) gradient.exists(c => android.graphics.Color.alpha(c) != 0)
          else android.graphics.Color.alpha(background) != 0
        val paints = fill || (borderWidth > 0 && android.graphics.Color.alpha(borderColor) != 0)
        if (paints != d.grounded) {
          d.grounded = paints
          NodeGroup.recheck(view)
        }
      case _ => ()
    }
    // the app's own ground, opaque, over the whole window: the window's launch background under it is never seen
    // again, and drawing it anyway was a whole screen's worth of the GPU's time in every frame. With the washes kept
    // in a layer (ScreenManager.washes), a Google TV Streamer's GPU went from 12ms a frame to 8 or 9. Only where the
    // root covers the window: a phone's lies inside its bars, and with no background behind them nothing drew there, so
    // each of the window's buffers went on showing what it held (on a Pixel, black and the theme's colour by turns)
    if ((view eq Host.root) && Host.activity != null) {
      val opaque =
        if (gradient.length >= 2) gradient.forall(c => android.graphics.Color.alpha(c) == 255)
        else android.graphics.Color.alpha(if (gradient.length == 1) gradient(0) else background) == 255
      if (opaque && radius == 0f && Host.coversWindow) Host.activity.getWindow.setBackgroundDrawable(null)
    }
  }

  // A square gradient is a strip of it stretched over the box: a weak TV GPU drew three full-screen gradient shapes at
  // a tenth of the frame rate it draws the same three bitmaps
  private def paintShape(): Unit = {
    val drawable = new android.graphics.drawable.GradientDrawable()
    if (gradient.length >= 2) {
      drawable.setOrientation(orientation)
      // where the stops lie, on Android 10 on; before it evenly apart
      if (android.os.Build.VERSION.SDK_INT >= 29) drawable.setColors(gradient, gradientAt.map(_.toFloat))
      else drawable.setColors(gradient)
      radial.foreach { case (cx, cy, r) =>
        drawable.setGradientType(android.graphics.drawable.GradientDrawable.RADIAL_GRADIENT)
        drawable.setGradientCenter(cx, cy)
        drawable.setGradientRadius(r)
      }
    }
    else drawable.setColor(if (gradient.length == 1) gradient(0) else background)
    drawable.setCornerRadius(radius)
    if (borderWidth > 0) drawable.setStroke(borderWidth, borderColor)
    view.setBackground(drawable)
  }

  /** Every node is placed by its translation, so there is no position type to set. */
  /** Whether the pointer is over it as what is under a still one moves: the platform's enter and leave alone here. */
  def onOver(told: Boolean => Unit): Unit = ()
  /** A pointer event of `kind` ("down", "up", "move", "enter", "leave", "click", "menu") with its root coordinates.
    * Touches drive down/move/up, a click on an up that stays on the view, and the menu on a long press or a mouse's
    * secondary button; a mouse or a hover drives enter/leave. */
  def onPointer(kind: PointerKind, f: (Double, Double) => Unit): Unit = if (Hop.needed(this)) Hop(() => onPointer(kind, f)) else {
    pointer += kind -> f
    if (kind == PointerKind.Click) PressOwner.mark(view)
    if (kind == PointerKind.Wheel) view.setOnGenericMotionListener { (_, e) =>
      if (e.getAction == MotionEvent.ACTION_SCROLL) {
        f(-e.getAxisValue(MotionEvent.AXIS_HSCROLL) * 40.0, -e.getAxisValue(MotionEvent.AXIS_VSCROLL) * 40.0)
        true
      }
      else false
    }
    listen()
  }

  /** Whether what hears `kind` here only watches it: a long press heard for a tip (`PointerEvents.held`) leaves a touch
    * that starts here to what holds this that takes one (`ownsPress`), which it is told of from the root (`watchHold`),
    * so a list's row with a tip of its own is still chosen by a tap. */
  def watchesOnly(kind: PointerKind, only: Boolean): Unit = if (Hop.needed(this)) Hop(() => watchesOnly(kind, only)) else
    if (kind == PointerKind.Menu) holdWatched = only
  private var holdWatched = false

  /** The view's touches and hovers heard, once. */
  private[render] def listen(): Unit = if (!listening) {
    listening = true
    view.setOnTouchListener((_, e) => touch(e))
    view match {
      case g: NodeGroup => g.hearer = this
      case _ => ()
    }
    hearHover()
  }

  // the view's hovers heard, once: the pointer's enter and leave, and which run's tip it is over (`runTips`)
  private var hoverHeard = false
  private def hearHover(): Unit = if (!hoverHeard) {
    hoverHeard = true
    view.setOnHoverListener { (_, e) =>
      if (runTips.nonEmpty || ownTip.nonEmpty) tipOver(e)
      if (listening && e.getAction == MotionEvent.ACTION_HOVER_ENTER) fire(PointerKind.Enter, e)
      else if (listening && e.getAction == MotionEvent.ACTION_HOVER_EXIT) fire(PointerKind.Leave, e)
      false
    }
  }

  // the runs' tips (`TextRun.title`), where they lie in the text, and the view's own tip (`setTooltip`), shown where
  // the pointer is over no run's
  private var runTips: Vector[(Int, Int, String)] = Vector.empty
  private var ownTip: String = ""
  // each run of words, where it lies in the text (`setRuns`)
  private var runsPlaced: Vector[(Int, Int, everyui.text.TextRun)] = Vector.empty

  /** The run drawn under `x`, `y` in its own box, in the app's units, where there is one: the letter under it as a
    * tap on a link finds it (`Layout.getOffsetForHorizontal`), on a line's letters only, so a link wrapped over two
    * lines is found on either and nothing between lines or beside them. */
  def runAt(x: Double, y: Double): Option[everyui.text.TextRun] = view match {
    case t: TextView if runsPlaced.nonEmpty && t.getLayout != null =>
      val layout = t.getLayout
      val px = (x * Host.scale).toFloat - t.getTotalPaddingLeft + t.getScrollX
      val py = (y * Host.scale).toFloat - t.getTotalPaddingTop + t.getScrollY
      if (py < 0f || py >= layout.getHeight) None
      else {
        val line = layout.getLineForVertical(py.toInt)
        if (px < layout.getLineLeft(line) || px >= layout.getLineRight(line)) None
        else {
          val at = layout.getOffsetForHorizontal(line, px)
          runsPlaced.find(r => at >= r._1 && at < r._2).map(_._3)
        }
      }
    case _ => None
  }

  /** Where the words from character `from` up to `to` of its runs' words are drawn, in its own box, in the app's units:
    * a rectangle for each stretch of one direction on each line (`Layout.getSelectionPath`, a stretch at a time, as the
    * path of several does not say where each is). */
  def wordBoxes(from: Int, to: Int): Vector[everyui.spatial.Rect] = view match {
    case t: TextView if to > from && runsPlaced.nonEmpty =>
      // (its lines as they are at the width it has been given, where the window has not laid it out yet)
      if (wrapping) measure(t)
      val layout = t.getLayout
      val a = math.max(0, from)
      val b = if (layout == null) 0 else math.min(to, layout.getText.length)
      if (b <= a) Vector.empty
      else {
        val across = t.getTotalPaddingLeft - t.getScrollX
        val down = t.getTotalPaddingTop - t.getScrollY
        val path = new android.graphics.Path
        val box = new android.graphics.RectF
        var out = Vector.empty[everyui.spatial.Rect]
        var line = layout.getLineForOffset(a)
        val last = layout.getLineForOffset(b - 1)
        while (line <= last) {
          var start = math.max(a, layout.getLineStart(line))
          val end = math.min(b, layout.getLineVisibleEnd(line))
          while (start < end) {
            val rtl = layout.isRtlCharAt(start)
            var next = start + 1
            while (next < end && layout.isRtlCharAt(next) == rtl) next += 1
            path.reset()
            layout.getSelectionPath(start, next, path)
            path.computeBounds(box, true)
            if (box.width > 0f && box.height > 0f) out = out :+ everyui.spatial.Rect((box.left + across) / Host.scale,
              (box.top + down) / Host.scale, box.width / Host.scale, box.height / Host.scale)
            start = next
          }
          line += 1
        }
        out
      }
    case _ => Vector.empty
  }

  // The view's tip, there only while a pointer that hovers (a mouse, a stylus) is over it, and the one of the run it is
  // over as it moves: Android has one tip a view, shown as the pointer rests on it (and kept up to date while it shows),
  // and none for a span of its text. Never on the view otherwise: a view with a tip takes every touch that lands on
  // it (View.onTouchEvent), so a badge's tip on a row's picture held the taps that were the row's, and the row was
  // dead (Voidcraft's workspace switcher); a mouse's press ends its hover first, so a click goes through it too.
  private def tipOver(e: MotionEvent): Unit = if (android.os.Build.VERSION.SDK_INT >= 26) {
    val tip = if (e.getAction == MotionEvent.ACTION_HOVER_EXIT) "" else view match {
      case t: TextView if runTips.nonEmpty =>
        val at = t.getOffsetForPosition(e.getX, e.getY)
        runTips.find(r => at >= r._1 && at < r._2).map(_._3).getOrElse(ownTip)
      case _ => ownTip
    }
    val now = view.getTooltipText
    if ((if (now == null) "" else now.toString) != tip) view.setTooltipText(if (tip.isEmpty) null else tip)
  }

  /** What hears every touch on the view before its pointer events are made of it: a pinch (Gestures). */
  private[render] var touchHook: Option[MotionEvent => Unit] = None

  private val pointer = mutable.Map.empty[PointerKind, (Double, Double) => Unit]
  private var listening = false
  // what the event about to be heard says of the pointer
  private def said(e: MotionEvent): Unit = {
    // what the pointer holds, for the event about to be heard: a finger is the primary button; a mouse says its own
    val buttons = e.getButtonState
    Host.pointerButton = if ((buttons & MotionEvent.BUTTON_SECONDARY) != 0) 2 else if ((buttons & MotionEvent.BUTTON_TERTIARY) != 0) 1 else 0
    // a finger or a stylus on the screen, not a mouse or a trackpad's pointer
    Host.pointerFinger = e.getToolType(0) != MotionEvent.TOOL_TYPE_MOUSE
    val meta = e.getMetaState
    Host.modifiers = everyui.event.Modifiers((meta & android.view.KeyEvent.META_CTRL_ON) != 0,
      (meta & android.view.KeyEvent.META_META_ON) != 0, (meta & android.view.KeyEvent.META_ALT_ON) != 0,
      (meta & android.view.KeyEvent.META_SHIFT_ON) != 0)
  }
  private def fire(kind: PointerKind, e: MotionEvent): Unit = {
    said(e)
    val at = Array(0, 0)
    Host.root.getLocationOnScreen(at)
    pointer.get(kind).foreach(f => f((e.getRawX - at(0)) / Host.touchScale, (e.getRawY - at(1)) / Host.touchScale))
  }
  /** The click of a finger that lifted, `e`, near it rather than on it, heard at `x`, `y` in the root's units
    * (`TapReach`). */
  private[render] def reachedAt(e: MotionEvent, x: Double, y: Double): Unit = {
    said(e)
    pointer.get(PointerKind.Click).foreach(f => f(x, y))
  }
  /** Whether a finger's tap does something here: it answers a click, and is not out of use (`setDisabled`). */
  private[render] def answersFinger: Boolean = !outOfUse && view.isEnabled && pointer.contains(PointerKind.Click)
  // A finger held still on a view that has a context menu (something listens for PointerKind.Menu) asks for it, as a
  // long press does anywhere on Android: where it went down, after the platform's long-press time, unless it moved
  // further than a tap may or was lifted first. What it asked for is not also a click as it lifts.
  private var pressFrom: (Float, Float) = (0f, 0f)
  // where the touch went down, and whether a finger has since gone further from there than a tap may
  private var downAt: (Float, Float) = (0f, 0f)
  private var strayed = false
  private var pressHeld: Option[Runnable] = None
  private var pressedLong = false
  private def letGo(): Unit = {
    pressHeld.foreach(r => view.removeCallbacks(r))
    pressHeld = None
  }
  // the press, a move or the lift of a touch this holds, heard at the root too, as the web's and the desktop's are heard
  // there on their way up: what follows a drag from the root (Pointers.track: a list's rows under a finger, a scroll's
  // thumb) heard nothing on Android, where the view a finger goes down on holds the whole touch, and a chat could not be
  // swiped; nor did what listens there for any press (a message's buttons, kept for a press on them as the click lets
  // the focus go; a drop-down, closed by a press outside it) hear one that landed on a button, so a message's ⋮ did
  // nothing
  private def toRoot(kind: PointerKind, e: MotionEvent): Unit = {
    val root = RenderNode.rootNode
    if (root != null && !(root eq this)) root.fire(kind, e)
  }
  private def touch(e: MotionEvent): Boolean = {
    touchHook.foreach(f => f(e))
    val action = e.getActionMasked
    // a press it only watches is left to what holds it that takes presses (`ownsPress`), as a parent hears what a child
    // hears on the web: Android gives a whole touch to the one view that takes its start, so a picker's row whose words
    // were cut short (its tip, which hears a press to hide itself) held the tap, and the list never chose the row
    val leaves = action == MotionEvent.ACTION_DOWN && !ownsPress && ownedAbove
    if (action == MotionEvent.ACTION_DOWN) {
      // what drags itself keeps the drag from a scroll it is in (Android lets go of the ask as the touch ends)
      if (keepsDrag && view.getParent != null) view.getParent.requestDisallowInterceptTouchEvent(true)
      fire(PointerKind.Down, e)
      // (one it leaves is heard there from what holds it, which takes it)
      if (!leaves) {
        TapReach.took()
        toRoot(PointerKind.Down, e)
      }
      downAt = (e.getRawX, e.getRawY)
      strayed = false
      pressedLong = false
      letGo()
      if (pointer.contains(PointerKind.Menu)) {
        // a mouse's secondary button asks at once
        if ((e.getButtonState & MotionEvent.BUTTON_SECONDARY) != 0) {
          pressedLong = true
          if (leaves) RenderNode.heldLong = true
          fire(PointerKind.Menu, e)
        }
        else {
          pressFrom = (e.getRawX, e.getRawY)
          // one it leaves the touch to: told of the hold by the root, which sees the rest of the touch where this does not
          if (leaves) RenderNode.watchHold(this)
          else {
            val held: Runnable = () => {
              pressHeld = None
              pressedLong = true
              heldAt(pressFrom)
            }
            pressHeld = Some(held)
            view.postDelayed(held, android.view.ViewConfiguration.getLongPressTimeout.toLong)
          }
        }
      }
      // with no menu of its own, the hold is for what holds this that has one, as the web's climbs to it: a finger held
      // on a picture that opens, or a link's card, in a chat's message opened no menu of the message's
      else if (!leaves && PressOwner.passesHold(pointer.keySet, scrolls, keepsDrag || touchHook.nonEmpty)) {
        pressFrom = (e.getRawX, e.getRawY)
        if ((e.getButtonState & MotionEvent.BUTTON_SECONDARY) != 0) pressedLong = holdAbove(pressFrom)
        else {
          val held: Runnable = () => {
            pressHeld = None
            pressedLong = holdAbove(pressFrom)
          }
          pressHeld = Some(held)
          view.postDelayed(held, android.view.ViewConfiguration.getLongPressTimeout.toLong)
        }
      }
    }
    else if (action == MotionEvent.ACTION_MOVE) {
      val slop = android.view.ViewConfiguration.get(view.getContext).getScaledTouchSlop
      if (math.abs(e.getRawX - pressFrom._1) > slop || math.abs(e.getRawY - pressFrom._2) > slop) letGo()
      if (math.abs(e.getRawX - downAt._1) > slop || math.abs(e.getRawY - downAt._2) > slop) strayed = true
      fire(PointerKind.Move, e)
      toRoot(PointerKind.Move, e)
    }
    else if (action == MotionEvent.ACTION_UP) {
      letGo()
      fire(PointerKind.Up, e)
      toRoot(PointerKind.Up, e)
      // nor where it moved further than a tap may, onto something in it that answers a click itself (PressOwner)
      val slop = android.view.ViewConfiguration.get(view.getContext).getScaledTouchSlop
      val moved = math.abs(e.getRawX - downAt._1) > slop || math.abs(e.getRawY - downAt._2) > slop
      // a finger lifted where it went down is a tap on what it went down on, though that moved from under it meanwhile:
      // a phone's keyboard closing as a button under a field was tapped moved the form, and the tap was no click
      val inside = !moved || (e.getX >= 0 && e.getY >= 0 && e.getX <= view.getWidth && e.getY <= view.getHeight)
      // and a finger that went further than a tap may, even once and back, was a scroll or a swipe, not a tap, as on
      // Android's own lists: one dragged down a picker's rows chose the row it lifted from (a mouse may still drag on a
      // button and click it, as a desktop's does)
      val swiped = strayed && e.getToolType(0) != MotionEvent.TOOL_TYPE_MOUSE
      // nor where something in it that only watches for a long press heard one (a tip shown for it: `watchHold`)
      if (inside && !pressedLong && !RenderNode.heldLong && !swiped &&
        !(moved && PressOwner.elsewhere(view, e.getRawX, e.getRawY))) {
        // (a small control's near where the finger went down, where it reaches one)
        if (!TapReach.clicks(e)) fire(PointerKind.Click, e)
      }
    }
    else if (action == MotionEvent.ACTION_CANCEL) {
      letGo()
      // cancelled as a scroll it is in took the drag, on the move it took it on: heard as that move first, so a scroll
      // this is settles the drag across itself (DragAxis) and puts its content back, rather than flinging what the
      // finger wobbled it by
      fire(PointerKind.Move, e)
      fire(PointerKind.Up, e)
      toRoot(PointerKind.Up, e)
    }
    !leaves
  }

  // the long press it hears, at `from` on the screen
  private def heldAt(from: (Float, Float)): Unit = {
    val at = Array(0, 0)
    Host.root.getLocationOnScreen(at)
    pointer.get(PointerKind.Menu).foreach(f => f((from._1 - at(0)) / Host.scale, (from._2 - at(1)) / Host.scale))
  }

  // the long press at `from` heard by the nearest thing around this that has a menu, and whether it answered with one:
  // where it did not (or nothing has one) the press is this one's still, and clicks as it lifts
  private def holdAbove(from: (Float, Float)): Boolean = {
    var at = view.getParent
    var found: RenderNode = null
    while (found == null && at != null) {
      at match {
        case g: NodeGroup => if (g.hearer != null && g.hearer.claimsHold) found = g.hearer
        case _ => ()
      }
      at = at.getParent
    }
    if (found == null) false
    else {
      found.heldAt(from)
      everyui.event.Pointer.menuAnswered
    }
  }
  private def claimsHold: Boolean = pointer.contains(PointerKind.Menu) && !holdWatched

  private def scrolls: Boolean = view match {
    case g: NodeGroup => g.scrollsAlong != 0
    case _ => false
  }

  /** Whether a touch that lands on it is its own (`PressOwner.owns`). */
  private[render] def ownsPress: Boolean = PressOwner.owns(pointer.keySet, keepsDrag || touchHook.nonEmpty || scrolls,
    holdWatched)

  // whether a view around it, short of the root (which hears every touch's moves and lift as it is: `toRoot`), hears the
  // pointer and takes presses
  private def ownedAbove: Boolean = {
    var at = view.getParent
    var found = false
    while (!found && at != null) {
      at match {
        case g: NodeGroup => found = g.hearer != null && !(g.hearer eq RenderNode.rootNode) && g.hearer.ownsPress
        case _ => ()
      }
      at = at.getParent
    }
    found
  }

  /** The shared ScrollContainer shifts the content; the node only clips, and takes a finger's drag along it from what
    * the finger went down on (`takesDrags`). */
  def setScrollable(vertical: Boolean, horizontal: Boolean): Unit = if (Hop.needed(this)) Hop(() => setScrollable(vertical, horizontal)) else takesDrags(if (vertical) 1 else if (horizontal) 2 else 0)
  // a finger's drag along it (1 down, 2 across) taken from what the finger went down on (`NodeGroup.onInterceptTouchEvent`):
  // it hears the finger go down a tap's reach (the slop the drag settled at) from where it did, along the way it went,
  // then the move it was taken on and every move after as its own, so the content takes up the drag from where it was
  // taken rather than jumping by the slop; a drag, never a long press, and no click as it lifts
  private def takesDrags(along: Int): Unit = view match {
    case g: NodeGroup =>
      g.scrollsAlong = along
      g.takeDrag = (moved, x, y) => {
        val slop = (everyui.event.ScrollPress.slop * Host.touchScale).toFloat
        val down = if (along == 1) MotionEvent.obtain(moved.getDownTime, moved.getEventTime, MotionEvent.ACTION_DOWN, x,
          y + math.signum(moved.getRawY - y) * slop, 0)
          else MotionEvent.obtain(moved.getDownTime, moved.getEventTime, MotionEvent.ACTION_DOWN,
            x + math.signum(moved.getRawX - x) * slop, y, 0)
        try touch(down) finally down.recycle()
        letGo()
        strayed = true
        touch(moved)
      }
    case _ => ()
  }
  def setScrollLeft(x: Double): Unit = ()
  /** The shared ScrollContainer moves the content itself, so the node never scrolls on its own. */
  def onScrolled(f: () => Unit): Unit = ()
  /** A scroll that runs from its left in every language: the shared ScrollContainer counts it so here. */
  def setLeftToRight(): Unit = ()
  /** The shared ScrollContainer draws no scrollbar here. */
  def setScrollbarColor(hex: String): Unit = ()
  def setScrollbarShown(shown: Boolean): Unit = ()
  /** The shared ScrollContainer turns a wheel turned down over a rail along it (`wheelAlong`): nothing for the node. */
  def setWheelAlong(on: Boolean): Unit = ()
  /** Hidden from the page by the scroll it is in, out of its view, and found again by the page's find (the web's): here
    * a scroll hides what is out of its view by `setVisible` (`Component.scrollOut`), and nothing is done. */
  def setCulled(culled: Boolean, found: () => Unit): Unit = ()
  /** Its ends faded to clear over `start` and `end` (its left and right, or its top and bottom), showing what is
    * behind: the view's own fading edges, as Android's scrolling views fade theirs, told which ends have more
    * (`NodeGroup.fades`) since the content is moved within it rather than scrolled by it. */
  def setEdgeFade(horizontal: Boolean, start: Double, end: Double): Unit = if (Hop.needed(this)) Hop(() => setEdgeFade(horizontal, start, end)) else view match {
    case g: NodeGroup =>
      val on = start > 0.0 || end > 0.0
      g.fades = (if (start > 0.0) 1f else 0f, if (end > 0.0) 1f else 0f)
      if (on) {
        g.setWillNotDraw(false)
        g.setFadingEdgeLength(math.round(math.max(start, end)).toInt)
      }
      g.setVerticalFadingEdgeEnabled(on && !horizontal)
      g.setHorizontalFadingEdgeEnabled(on && horizontal)
      g.invalidate()
      // faded at its edges in a layer of its own (`Overlap`)
      NodeGroup.recheck(g)
    case _ => ()
  }
  def setScrollTop(y: Double): Unit = ()
  /** How far the node has scrolled its own overflow: never, here, where the ScrollContainer shifts the content. */
  /** How far the node has scrolled its own overflow: a box of lines its words (`InputView.scrolled`); nothing else, here,
    * where the ScrollContainer shifts the content. */
  def scrolled(horizontal: Boolean): Double = view match {
    case e: FieldView => e.at(if (horizontal) 2 else 1)
    case _ => 0.0
  }
  def scrollSmoothly(to: Double, horizontal: Boolean): Unit = ()
  /** Whether the platform draws this: what a scroll has out of sight is not drawn at all. Its place and its size are
    * kept (INVISIBLE, not GONE), since the layout is ours and not the view system's. */
  def setVisible(visible: Boolean): Unit = if (Hop.needed(this)) Hop(() => setVisible(visible)) else {
    val next = if (visible) android.view.View.VISIBLE else android.view.View.INVISIBLE
    if (view.getVisibility != next) {
      view.setVisibility(next)
      // what moves in it, or is it, runs only while it can be seen (Motion)
      Motion.visibilityChanged()
    }
  }
  /** Laid out while hidden: a hidden view is laid out here already (INVISIBLE), and measures where it is. */
  def setLaidOutHidden(on: Boolean): Unit = ()
  def setOpacity(opacity: Double): Unit = if (Hop.needed(this)) Hop(() => setOpacity(opacity)) else {
    val was = ownOpacity
    ownOpacity = opacity
    view.setAlpha(opacity.toFloat)
    // a group first seen through records its drawing again, to say whether it overlaps itself (`Overlap`): Android reads
    // that only as it records, and a group drawn whole does not look (`NodeGroup.hasOverlappingRendering`)
    if (opacity < 1.0 && was >= 1.0) view match {
      case g: NodeGroup => g.invalidate()
      case _ => ()
    }
  }

  def setClip(width: Double, height: Double): Unit = if (Hop.needed(this)) Hop(() => setClip(width, height)) else view match {
    case g: ViewGroup =>
      ownClip = true
      clipAtEdge(g, true, width, height)
    case _ => ()
  }
  // cut to its box by its container (`Container.clipsToBox`), as `setClip` cuts it, never undoing a clip of its own
  private var ownClip = false
  def setBoxClip(on: Boolean, width: Double, height: Double): Unit = if (Hop.needed(this)) Hop(() => setBoxClip(on, width, height)) else view match {
    case g: ViewGroup if !ownClip => clipAtEdge(g, on, width, height)
    case _ => ()
  }
  // the box it cuts what it draws to (`clipAtEdge`), or null where it cuts nothing
  private var cutTo: android.graphics.RectF = null
  // What it draws, its children with it, cut at its own edge, as the web's overflow and the desktop's clip cut it: to
  // its outline, its background's rounded box, or its bounds where it has none. Never by Android's clipChildren, which
  // cuts each child at the child's own edge instead: a badge hanging out of a button in a plain column, in a rail that
  // clips, was cut at the column's edge though the rail had room for it, and showed whole on the web. So a container
  // of ours never clips its children to themselves, clipping or not; another kind of group (a video's frame) keeps its
  // own rule.
  private def clipAtEdge(g: ViewGroup, on: Boolean, width: Double, height: Double): Unit = {
    if (g.isInstanceOf[NodeGroup]) {
      g.setClipChildren(false)
      g.setClipToPadding(false)
    }
    cutTo = if (on) new android.graphics.RectF(0f, 0f, width.toFloat, height.toFloat) else null
    cutExactly(g)
  }
  // A view is laid out on whole units (its layout's sizes are whole numbers), and its outline is its bounds, so a square
  // box whose edge falls a fraction of a unit along cut up to half a unit past it or short of it: drawn the density's
  // times larger, more than a pixel on a phone. A Ring's halves are each cut to half its box, 5.5 units for an 11 px pie,
  // each cut 6, so the lit half ring reached half a unit past the middle and turned with it: on a Pixel Fold (2.625
  // pixels to the unit) a pie lit 0.05 had its wedge run on below its centre, and one lit 0.25 its quarter half a unit
  // past it (on 0.1.66, which drew the other half too, a stripe down its whole middle at every fraction). Such a box
  // (square, its cut not whole) is cut as it draws, at its exact edges (`NodeGroup.cut`); a box cut on whole
  // units, or rounded, keeps the outline.
  private def cutExactly(g: ViewGroup): Unit = {
    def whole(v: Float): Boolean = math.abs(v - math.rint(v)) < 0.001
    val exact = g match {
      case _: NodeGroup if cutTo != null && radius == 0f && !(whole(cutTo.right) && whole(cutTo.bottom)) => cutTo
      case _ => null
    }
    g match {
      case n: NodeGroup => n.cut(exact)
      case _ => ()
    }
    g.setClipToOutline(cutTo != null && exact == null)
  }
  def setTooltip(text: String): Unit = if (Hop.needed(this)) Hop(() => setTooltip(text)) else {
    ownTip = text
    // shown while a hovering pointer is over it (`tipOver`), never set on the view to wait there
    if (text.nonEmpty) hearHover()
    else if (android.os.Build.VERSION.SDK_INT >= 26) {
      if (view.getTooltipText != null) view.setTooltipText(null)
    }
  }
  // what TalkBack reads after the view's name, and whether accessibleFocus's delegate (which says it too) is on the view
  private var hint = ""
  private var focusDelegate = false
  /** What TalkBack reads after the view's name (a list row's tip), as its hint (Android 8 on). */
  /** No guess at the words' width here: they are measured. */
  def textWidthGuess(): Double = -1.0
  def setDescription(text: String): Unit = if (Hop.needed(this)) Hop(() => setDescription(text)) else if (android.os.Build.VERSION.SDK_INT >= 26) {
    hint = text
    if (!focusDelegate) view.setAccessibilityDelegate(if (text.isEmpty) null else new View.AccessibilityDelegate {
      override def onInitializeAccessibilityNodeInfo(host: View, info: android.view.accessibility.AccessibilityNodeInfo): Unit = {
        super.onInitializeAccessibilityNodeInfo(host, info)
        if (hint.nonEmpty) info.setHintText(hint)
        if (wrong) info.setContentInvalid(true)
      }
    })
  }
  /** A drawing's figures (everyui.draw.Drawing), where this is one. */
  def setFigures(figures: List[everyui.draw.Figure]): Unit = if (Hop.needed(this)) Hop(() => setFigures(figures)) else view match {
    case d: DrawingView => d.figures(figures)
    case _ => ()
  }
  /** A finger dragged on it drags it, rather than scrolling what it is in: as it goes down, a scroll holding it is told
    * not to take the drag (`NodeGroup.onInterceptTouchEvent`), for that touch. */
  def setTouchDrags(on: Boolean): Unit = keepsDrag = on
  private var keepsDrag = false
  /** A finger dragged up or down on it is its own (a list that scrolls its rows itself), taken from what in it the finger
    * went down on as a scroll's is (`takesDrags`): a row's button, a code block's rail, a link held every touch that
    * began on it, and a swipe that started there scrolled nothing. */
  def setTouchScrolls(on: Boolean): Unit = if (Hop.needed(this)) Hop(() => setTouchScrolls(on)) else takesDrags(if (on) 1 else 0)
  /** Drawn past the screen the app is laid out in, to the window's edge behind a phone's bars, or kept to it, where it is
    * one of the render root's own (`ScreenManager.backdrop`): the root's ground goes with it (`NodeGroup.drawPast`). */
  def setPastScreen(on: Boolean): Unit = if (Hop.needed(this)) Hop(() => setPastScreen(on)) else view match {
    case g: NodeGroup => if (g.bleeds != on) {
      g.bleeds = on
      if (Host.root != null && (g.getParent eq Host.root)) Host.root.repast()
    }
    case _ => ()
  }
  /** How far a scroll that moves its content itself (a list, a ScrollContainer) has scrolled from its top or its left,
    * and how far it can: kept by its group, so a drag along it that it cannot go is left to the scroll it is in
    * (`NodeGroup.scrollUnder`). */
  def setScrolled(at: Double, furthest: Double): Unit = if (Hop.needed(this)) Hop(() => setScrolled(at, furthest)) else view match {
    case g: NodeGroup =>
      g.scrolledAt = at
      g.scrolledMost = furthest
    case _ => ()
  }
  /** Its words selectable: no text is selected with a pointer here (`Platform.selectsText`). */
  def setSelectable(on: Boolean): Unit = ()
  def selectText(): Unit = ()
  def holdsSelection(): Boolean = false
  /** What it is when selected words are copied (`Component.copyAs`): no text is selected here, so nothing to do. */
  def setCopyAs(tag: String): Unit = ()
  /** A mouse on Android keeps its own arrow. */
  def setCursor(name: String): Unit = ()

  def setPositionType(name: String): Unit = ()

  /** `"normal"` (or `"pre-wrap"`, `"pre-line"`: a TextView keeps the words' own line breaks anyway) wraps a text node
    * at its width; anything else breaks it only where the words themselves do. */
  def setWhiteSpace(value: String): Unit = if (Hop.needed(this)) Hop(() => setWhiteSpace(value)) else view match {
    // a box of lines: "pre" and "nowrap" keep each line whole, scrolled sideways
    case e: FieldView =>
      if ((e.fieldType & android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0)
        e.setHorizontallyScrolling(value == "pre" || value == "nowrap")
    case t: TextView =>
      wrapping = value == "normal" || value == "pre-wrap" || value == "pre-line"
      if (wrapping) {
        t.setMaxLines(Integer.MAX_VALUE)
        t.setHorizontallyScrolling(false)
      } else {
        // not wrapping still means as many lines as the words were written with (see setText)
        val lines = RenderNode.lineCount(t.getText)
        t.setHorizontallyScrolling(lines <= 1)
        t.setMaxLines(lines)
      }
    case _ => ()
  }

  // a tab's stops this many columns of its face apart (`setTabSize`); 0 leaves Android's own, a fixed 20 pixels
  private var tabColumns = 0
  /** How many columns apart a tab's stops are in its words: set on the words as stops a space's width times `columns`
    * apart, on a field's as it is typed in. */
  def setTabSize(columns: Int): Unit = if (Hop.needed(this)) Hop(() => setTabSize(columns)) else view match {
    case e: EditText =>
      if (tabColumns == 0) e.addTextChangedListener(new android.text.TextWatcher {
        override def beforeTextChanged(s: CharSequence, start: Int, count: Int, after: Int): Unit = ()
        override def onTextChanged(s: CharSequence, start: Int, before: Int, count: Int): Unit = ()
        override def afterTextChanged(s: android.text.Editable): Unit = tabEdits(e, again = false)
      })
      tabColumns = columns
      tabEdits(e, again = true)
    case t: TextView =>
      tabColumns = columns
      t.setText(tabbed(t.getText, t))
    case _ => ()
  }
  // the words with a tab's stops on them, where they have a tab
  private def tabbed(text: CharSequence, t: TextView): CharSequence =
    if (tabColumns <= 0 || text.toString.indexOf('\t') < 0) text
    else {
      val out = new android.text.SpannableString(text)
      out.getSpans(0, out.length, classOf[android.text.style.TabStopSpan]).foreach(out.removeSpan)
      RenderNode.tabStops(t, tabColumns).foreach(s =>
        out.setSpan(s, 0, out.length, android.text.Spanned.SPAN_INCLUSIVE_INCLUSIVE))
      out
    }
  // a field's stops over all it holds: set `again`, else only where its words were set afresh (they cover them all)
  private def tabEdits(e: EditText, again: Boolean): Unit = if (tabColumns > 0) {
    val text = e.getText
    val stops = text.getSpans(0, text.length, classOf[android.text.style.TabStopSpan])
    if (again || stops.isEmpty || text.getSpanStart(stops(0)) != 0 || text.getSpanEnd(stops(0)) != text.length) {
      stops.foreach(text.removeSpan)
      RenderNode.tabStops(e, tabColumns).foreach(s =>
        text.setSpan(s, 0, text.length, android.text.Spanned.SPAN_INCLUSIVE_INCLUSIVE))
    }
  }

  /** A text field's contents. */
  def getValue(): String = view match {
    case e: EditText => e.getText.toString
    case _ => ""
  }
  def setValue(value: String): Unit = if (Hop.needed(this)) Hop(() => setValue(value)) else view match {
    case e: EditText =>
      e.setText(value)
      e.setSelection(value.length)
    case _ => ()
  }
  def setPlaceholder(text: String): Unit = if (Hop.needed(this)) Hop(() => setPlaceholder(text)) else view match {
    case e: EditText => e.setHint(text)
    case _ => ()
  }
  /** What the field asks for, by its `autocomplete` token (`everyui.component.types.Autofill.token`), as the Autofill
    * Framework hears it (Android 8 and later): its `autofillHints`, the keyboard for it (`inputType`: an email address,
    * a phone number, digits, a password), and whether it is to be filled at all ("off" is not). Every autofill service
    * the user picked (Google's, 1Password, LastPass, Bitwarden) goes by these. `section`, `name` and `passkey` are the
    * web's; Android has nothing for them. `numeric` makes it a number field whatever the token, a hidden one a number
    * password (`TYPE_NUMBER_VARIATION_PASSWORD`), which takes digits alone. */
  def setAutofill(token: String, section: String, name: String, passkey: Boolean, literal: Boolean,
    numeric: Boolean): Unit = if (Hop.needed(this)) Hop(() => setAutofill(token, section, name, passkey, literal, numeric))
  else view match {
    case e: FieldView if android.os.Build.VERSION.SDK_INT >= 26 =>
      import android.text.InputType as T
      // the type it has as a field, which a read-only one keeps for when it is one again (`FieldView.fieldType`)
      val now = e.fieldType
      if (token == "off") e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO)
      else if (token.isEmpty) e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_AUTO)
      else {
        e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_YES)
        val hint = RenderNode.autofillHint(token)
        if (hint.nonEmpty) e.setAutofillHints(hint)
      }
      val lines = now & T.TYPE_TEXT_FLAG_MULTI_LINE
      val secret = (now & T.TYPE_MASK_VARIATION) == T.TYPE_TEXT_VARIATION_PASSWORD ||
        (now & T.TYPE_MASK_VARIATION) == T.TYPE_TEXT_VARIATION_WEB_PASSWORD ||
        (now & (T.TYPE_MASK_CLASS | T.TYPE_MASK_VARIATION)) ==
          (T.TYPE_CLASS_NUMBER | T.TYPE_NUMBER_VARIATION_PASSWORD)
      val password = secret || token == "current-password" || token == "new-password"
      val kind = token match {
        // digits on the number pad, hidden as a password is where it is one (a PIN)
        case _ if numeric => T.TYPE_CLASS_NUMBER | (if (password) T.TYPE_NUMBER_VARIATION_PASSWORD else 0)
        // a password and a username as a stock sign-in's are, not as a web page's: 1Password offered at once for those
        case "current-password" | "new-password" => T.TYPE_CLASS_TEXT | T.TYPE_TEXT_VARIATION_PASSWORD
        case _ if secret => T.TYPE_CLASS_TEXT | T.TYPE_TEXT_VARIATION_PASSWORD
        case "email" => T.TYPE_CLASS_TEXT | T.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
        case "username" => T.TYPE_CLASS_TEXT | T.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
        case "tel" => T.TYPE_CLASS_PHONE
        case "url" => T.TYPE_CLASS_TEXT | T.TYPE_TEXT_VARIATION_URI
        // a code of letters and digits on the whole keyboard, as typed: nothing suggested or corrected, no capitals
        case "one-time-code-text" =>
          T.TYPE_CLASS_TEXT | T.TYPE_TEXT_FLAG_NO_SUGGESTIONS | T.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
        case "one-time-code" | "cc-number" | "cc-csc" => T.TYPE_CLASS_NUMBER
        case "name" | "given-name" | "additional-name" | "family-name" | "nickname" | "cc-name" =>
          T.TYPE_CLASS_TEXT | T.TYPE_TEXT_VARIATION_PERSON_NAME | T.TYPE_TEXT_FLAG_CAP_WORDS
        case "street-address" | "address-line1" | "address-line2" | "address-level1" | "address-level2" | "country" =>
          T.TYPE_CLASS_TEXT | T.TYPE_TEXT_VARIATION_POSTAL_ADDRESS | T.TYPE_TEXT_FLAG_CAP_WORDS
        // held literal: no suggestions or corrections, and no capitals (no CAP flag), told as plain text rather than as
        // a password, the keyboards' usual trick, which would mislead autofill (a path, a command, code)
        case _ if literal => T.TYPE_CLASS_TEXT | T.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        // words to be read (a message, a note, a title): capitals to start sentences, corrections offered
        case _ => RenderNode.prose
      }
      e.setFieldType(kind | lines)
    case _ => ()
  }
  /** A form (`everyui.form.Form`) is a container here, sent by the app alone. */
  def onSubmit(f: () => Unit): Unit = ()
  /** A form is done with: its autofill session is committed, when accepted, which is the service's cue to offer to
    * save what was typed (in an app of one activity nothing else ends the session), or cancelled. */
  def formDone(saved: Boolean): Unit = if (Hop.needed(this)) Hop(() => formDone(saved)) else if (android.os.Build.VERSION.SDK_INT >= 26) {
    val manager = Host.activity.getSystemService(classOf[android.view.autofill.AutofillManager])
    if (manager != null) { if (saved) manager.commit() else manager.cancel() }
  }
  // no hidden field here: the service saves against the username field it saw
  def setHiddenUsername(username: String): Unit = ()
  /** What the keyboard's action key says it does ("done", "search", "next", "go", "send"): the key a TV's full-screen
    * keyboard shows beside its letters. */
  def setInputAction(action: String): Unit = if (Hop.needed(this)) Hop(() => setInputAction(action)) else view match {
    case e: EditText =>
      import android.view.inputmethod.EditorInfo
      val code = if (action == "search") EditorInfo.IME_ACTION_SEARCH else if (action == "next") EditorInfo.IME_ACTION_NEXT
        else if (action == "go") EditorInfo.IME_ACTION_GO else if (action == "send") EditorInfo.IME_ACTION_SEND
        else EditorInfo.IME_ACTION_DONE
      e.setImeOptions(code | EditorInfo.IME_FLAG_NO_EXTRACT_UI)
      e match {
        case f: FieldView => f.actionName = action
        case _ => ()
      }
    case _ => ()
  }
  /** Every edit, with the new contents. */
  def onValue(f: String => Unit): Unit = if (Hop.needed(this)) Hop(() => onValue(f)) else view match {
    case e: EditText => e.addTextChangedListener(new android.text.TextWatcher {
      override def beforeTextChanged(s: CharSequence, start: Int, count: Int, after: Int): Unit = ()
      override def onTextChanged(s: CharSequence, start: Int, before: Int, count: Int): Unit = ()
      override def afterTextChanged(s: android.text.Editable): Unit = f(s.toString)
    })
    case _ => ()
  }
  /** A paste into the field (its menu's Paste, Ctrl+V, a keyboard's), put to `f` with its words before they land
    * (`FieldView.pasting`). */
  def onPaste(f: String => everyui.component.types.PasteAction): Unit = if (Hop.needed(this)) Hop(() => onPaste(f)) else view match {
    case e: FieldView => e.pasting = Some(f)
    case _ => ()
  }
  /** The pictures and files of a paste into the field, and a keyboard's pictures, handed to `f` where `wanted` says
    * (`FieldView.pastingFiles`). */
  def onPasteFiles(wanted: () => Boolean, f: List[everyui.file.PickedFile] => Unit): Unit = if (Hop.needed(this)) Hop(() => onPasteFiles(wanted, f)) else view match {
    case e: FieldView => e.pastingFiles = Some((wanted, f))
    case _ => ()
  }
  /** The field taking the keyboard itself (a tap on it). */
  def onInputFocus(f: () => Unit): Unit = if (Hop.needed(this)) Hop(() => onInputFocus(f)) else view match {
    case e: EditText => e.setOnFocusChangeListener((_, has) => if (has) f())
    case _ => ()
  }
  /** The field's keyboard finished: Back putting it away, or its action key (Done, Next, Go) putting it away
    * (`RenderNode.acting`). */
  def onInputDone(f: () => Unit): Unit = if (Hop.needed(this)) Hop(() => onInputDone(f)) else view match {
    case e: FieldView =>
      e.done = f
      RenderNode.acting(e)
    case _ => ()
  }
  /** The keyboard's action key (Done, Search, Next), after `onInputDone` has heard the keyboard put away. A field whose
    * app does not hear it hears Enter instead, pressed and let go through the app's key hook, as on an iPhone and the
    * web (a TextInput's return key: `RenderNode.acting`). */
  def onInputAction(f: () => Unit): Unit = if (Hop.needed(this)) Hop(() => onInputAction(f)) else view match {
    case e: FieldView =>
      e.action = Some(f)
      RenderNode.acting(e)
    case _ => ()
  }
  /** All of what the field holds chosen, so what is typed next replaces it. */
  def selectAllInput(): Unit = if (Hop.needed(this)) Hop(() => selectAllInput()) else view match {
    case e: EditText => e.selectAll()
    case _ => ()
  }
  /** All of what the field holds chosen as it takes the focus, or not (`FieldView.selectOnFocus`). */
  def setSelectOnFocus(on: Boolean): Unit = if (Hop.needed(this)) Hop(() => setSelectOnFocus(on)) else view match {
    case e: FieldView => e.selectOnFocus(on)
    case _ => ()
  }
  /** Whether the keyboard is composing words in the field (the word being typed, underlined), not yet committed: the
    * field's words hold a composing span. */
  def inputComposing(): Boolean = view match {
    case e: EditText => android.view.inputmethod.BaseInputConnection.getComposingSpanStart(e.getText) >= 0
    case _ => false
  }
  /** Where the field's caret is, in characters from the start: the start of any selection. */
  def getCaret(): Int = view match {
    case e: EditText => math.max(0, e.getSelectionStart)
    case _ => 0
  }
  /** The field's caret put at `at`, nothing chosen. */
  def setCaret(at: Int): Unit = if (Hop.needed(this)) Hop(() => setCaret(at)) else view match {
    case e: EditText => e.setSelection(math.max(0, math.min(at, e.length())))
    case _ => ()
  }
  /** Where what is chosen in the field starts and ends, in characters: the caret, both, where nothing is. */
  def getSelectionStart(): Int = getCaret()
  def getSelectionEnd(): Int = view match {
    case e: EditText => math.max(0, e.getSelectionEnd)
    case _ => 0
  }
  /** `start` to `end` chosen in the field. */
  def setSelection(start: Int, end: Int): Unit = if (Hop.needed(this)) Hop(() => setSelection(start, end)) else view match {
    case e: EditText =>
      val n = e.length()
      e.setSelection(math.max(0, math.min(start, n)), math.max(0, math.min(end, n)))
    case _ => ()
  }
  /** `start` to `end` replaced by `words` in the field's own text, as a keyboard puts what it types; the caret after
    * them. Android keeps no undo of its own for a field to take it back with. */
  def replaceInput(start: Int, end: Int, words: String): Unit = if (Hop.needed(this)) Hop(() => replaceInput(start, end, words)) else view match {
    case e: EditText =>
      val n = e.length()
      val from = math.max(0, math.min(start, n))
      e.getText.replace(from, math.max(from, math.min(end, n)), words)
      e.setSelection(math.min(from + words.length, e.length()))
    case _ => ()
  }
  /** What is chosen in the field, told as it changes (FieldView.onSelectionChanged). */
  def onSelection(f: (Int, Int) => Unit): Unit = if (Hop.needed(this)) Hop(() => onSelection(f)) else view match {
    case e: FieldView => e.selecting = f
    case _ => ()
  }
  // the node shown as its label (`setLabelledBy`), whose view says it labels this one's
  private var labelNow: Option[RenderNode] = None
  /** What shows its name on the screen: TalkBack hears that the label's view labels this one's (`View.setLabelFor`, its
    * `labeledBy`), this one given an id of its own to be named by. */
  def setLabelledBy(label: Option[RenderNode]): Unit = if (Hop.needed(this)) Hop(() => setLabelledBy(label)) else {
    labelNow.foreach(_.view.setLabelFor(View.NO_ID))
    labelNow = label
    label.foreach { l =>
      if (view.getId == View.NO_ID) view.setId(View.generateViewId())
      l.view.setLabelFor(view.getId)
    }
  }
  /** What shows its description on the screen: Android has no relation for one; its own description says it. */
  def setDescribedBy(by: Option[RenderNode]): Unit = ()
  /** An embed whose guest paints its ground itself (`Embed.groundByGuest`): nothing to change, its page's clear parts
    * show what is behind already. */
  def setGroundByGuest(on: Boolean): Unit = ()
  // how much it mattered to TalkBack before a dialog covered it (`setReaderHidden`), given back as the dialog closes
  private var importance: Option[Int] = None
  /** Put up over everything as a dialog (`Modal`): what is under it is passed over by TalkBack (`setReaderHidden`). */
  def setModal(on: Boolean): Unit = ()
  /** Passed over by TalkBack, with all it holds: what a dialog covers. */
  def setReaderHidden(hidden: Boolean): Unit =
    if (Hop.needed(this)) Hop(() => setReaderHidden(hidden))
    else if (hidden) {
      if (importance.isEmpty) importance = Some(view.getImportantForAccessibility)
      view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS)
    }
    else importance.foreach { was =>
      importance = None
      view.setImportantForAccessibility(was)
    }
  /** Out of use, or back in it: a field takes no typing and TalkBack reads it as disabled. Other views are only drawn
    * dimmed by the app: disabling one would stop the touches that move the focus to it. */
  // out of use (`Component.disabled`): TalkBack reads a button so, though it stays where the focus can reach it
  private var outOfUse = false
  def setDisabled(disabled: Boolean): Unit = if (Hop.needed(this)) Hop(() => setDisabled(disabled)) else {
    outOfUse = disabled
    view match {
      case e: EditText => e.setEnabled(!disabled)
      case _ => ()
    }
  }
  /** Read-only, or editable again: the field's words can be chosen and copied, but it takes no typing or paste and
    * brings up no keyboard, and TalkBack reads it as a field that cannot be edited (`FieldView.readOnly`). */
  def setReadOnly(on: Boolean): Unit = if (Hop.needed(this)) Hop(() => setReadOnly(on)) else view match {
    case e: FieldView => e.readOnly(on)
    case _ => ()
  }
  /** Whether a box of lines keeps a drag or a turn of the wheel its words cannot take where they overflow its way
    * (`ScrollChain.Contain`), rather than leaving it to the page (`FieldView.contained`). */
  /** A box of lines' words' height as its field lays them out (Qt's alone): never told here, where a TextView measures
    * them as the platform's field draws them. */
  def onWordsHeight(f: Double => Unit): Unit = ()
  /** Where a box of lines' caret is in its box, the top and the height of its line in the app's units (its words'
    * scroll taken), its words brought to it first where `show` (`bringPointIntoView`); (0, 0) for anything else, or
    * before it is laid out. */
  def caretLine(show: Boolean): (Double, Double) = view match {
    case e: FieldView if e.box && e.getLayout != null =>
      val at = math.max(0, e.getSelectionEnd)
      if (show) e.bringPointIntoView(at)
      val layout = e.getLayout
      val line = layout.getLineForOffset(at)
      val k = EmbedView.scaleOf(view)
      ((layout.getLineTop(line) + e.getTotalPaddingTop - e.getScrollY) / k,
        (layout.getLineBottom(line) - layout.getLineTop(line)) / k)
    case _ => (0.0, 0.0)
  }

  def setScrollContained(on: Boolean): Unit = if (Hop.needed(this)) Hop(() => setScrollContained(on)) else view match {
    case e: FieldView => e.contained = on
    case _ => ()
  }
  /** Give the field the keyboard (and the soft keyboard where there is no other), or take both away. */
  def focusInput(on: Boolean): Unit = if (Hop.needed(this)) Hop(() => focusInput(on)) else view match {
    case e: FieldView =>
      if (on) {
        e.edit(true)
        if (!e.hasFocus) {
          e.requestFocus()
          // once the focus has landed, or the keyboard ignores it; none for a read-only field
          if (!e.isReadOnly) e.post(() => RenderNode.askKeyboard(e))
        }
      }
      else RenderNode.release(e)
    case _ => ()
  }

  /** A shadow behind the letters (a subtitle's edge, as a device's caption settings ask for one); an empty colour, none. */
  /** An edge round the letters, `width` each side, or none for "" ([[OutlinedText]]). */
  def setTextOutline(width: Double, hex: String): Unit = if (Hop.needed(this)) Hop(() => setTextOutline(width, hex)) else view match {
    case t: OutlinedText =>
      if (hex.isEmpty) t.outline(0f, 0)
      else t.outline((width * Host.scale).toFloat, android.graphics.Color.parseColor(
        if (hex.length == 9) "#" + hex.substring(7) + hex.substring(1, 7) else hex))
      // its letters drawn over their edge (`Overlap`)
      NodeGroup.recheck(t)
    case _ => ()
  }

  def setTextShadow(x: Double, y: Double, blur: Double, hex: String): Unit = if (Hop.needed(this)) Hop(() => setTextShadow(x, y, blur, hex)) else view match {
    case t: TextView =>
      if (hex.isEmpty) t.setShadowLayer(0f, 0f, 0f, 0)
      else t.setShadowLayer(math.max(0.01, blur * Host.scale).toFloat, (x * Host.scale).toFloat, (y * Host.scale).toFloat,
        android.graphics.Color.parseColor(
          // Android reads a translucent colour alpha first, where the CSS form this comes in puts it last
          if (hex.length == 9) "#" + hex.substring(7) + hex.substring(1, 7) else hex))
      // its letters drawn over their shadow (`Overlap`)
      NodeGroup.recheck(t)
    case _ => ()
  }

  /** Read out by TalkBack: a label as the view's description, and a heading as a heading, where the platform knows
    * one (Android 9 on). */
  def setSemantics(role: String, level: Int, label: String): Unit = if (Hop.needed(this)) Hop(() => setSemantics(role, level, label)) else {
    // (a dialog's name is its pane's, said as it opens: as its view's description TalkBack would read the dialog as
    // one thing, by its name, and never the words in it)
    val dialog = role == "dialog" || role == "alertdialog"
    view.setContentDescription(if (label.isEmpty || dialog) null else label)
    if (android.os.Build.VERSION.SDK_INT >= 28) {
      view.setAccessibilityHeading(role == "heading")
      if (dialog || paned) view.setAccessibilityPaneTitle(if (dialog && label.nonEmpty) label else null)
      paned = dialog
    }
  }

  // whether its name was given as a pane's (`setSemantics`)
  private var paned = false

  // whether what it holds is wrong (`setInvalid`), and whether it is being updated (`setUpdating`)
  private var wrong = false
  private var busyNow = false
  /** What it holds is wrong: TalkBack says so, and why from its description (`Component.invalid`), where it reads
    * one. */
  def setInvalid(on: Boolean): Unit = wrong = on
  /** Being updated: TalkBack hears "busy" in its state (Android 11 on). */
  def setUpdating(on: Boolean): Unit = if (Hop.needed(this)) Hop(() => setUpdating(on)) else {
    busyNow = on
    sayState()
  }
  // the state set last (`setSemanticState`), said with "busy" while it is being updated
  private var stateSaid: String = null
  private def sayState(): Unit = if (android.os.Build.VERSION.SDK_INT >= 30) view.setStateDescription(
    if (busyNow) List(Option(stateSaid).getOrElse(""), everyui.i18n.Words.busy).filter(_.nonEmpty).mkString(", ")
    else stateSaid)

  /** Where a slider stands, or whether what a button opens is open, read out by TalkBack as the view's state (Android 11
    * on). */
  def setSemanticState(range: Option[everyui.component.types.SemanticRange], checked: Option[Boolean],
                       expanded: Option[Boolean], selected: Option[Boolean], sort: String,
                       current: Boolean, description: String): Unit = if (Hop.needed(this))
    Hop(() => setSemanticState(range, checked, expanded, selected, sort, current, description))
  else {
    selected.foreach(s => view.setSelected(s))
    stateSaid = range.map(_.text)
      .orElse(expanded.map(open => if (open) "expanded" else "collapsed"))
      .orElse(if (sort.isEmpty) None else Some("sorted " + sort))
      .orElse(if (current) Some("current") else None).orNull
    sayState()
  }

  /** A ring in `hex` round the view's edge, where the focus layer draws one for it (`Focus.ring`), as a stroke over
    * what it draws, `width` wide (3 where negative; a foreground sits inside the view, so `offset` is not drawn); ""
    * takes it away. */
  def setFocusRing(hex: String, radius: Double, width: Double, offset: Double): Unit =
    if (Hop.needed(this)) Hop(() => setFocusRing(hex, radius, width, offset))
    else if (android.os.Build.VERSION.SDK_INT >= 23) {
      if (hex.isEmpty) {
        if (focusRing != null && (view.getForeground eq focusRing)) view.setForeground(null)
        focusRing = null
      }
      else if (view.getForeground == null || (view.getForeground eq focusRing)) {
        val ring = new android.graphics.drawable.GradientDrawable()
        // in the app's units, as its edges and corners are (`setBorder`, `setRadius`)
        ring.setStroke(if (width < 0.0) 3 else math.round(width).toInt, android.graphics.Color.parseColor(hex))
        ring.setCornerRadius(radius.toFloat)
        focusRing = ring
        view.setForeground(ring)
      }
    }
  private var focusRing: android.graphics.drawable.Drawable = null

  /** The row under a list's cursor (`VirtualList`), read out by TalkBack as it moves, where it is on. */
  def setActiveRow(row: RenderNode, name: () => String): Unit = if (Hop.needed(this)) Hop(() => setActiveRow(row, name)) else if (RenderNode.reading) Platform.announce(name())
  /** A field's list of completions (`FieldCompletion`): Android has no active descendant for a field, so where
    * TalkBack is on the lit row is read out as it is lit, as a list's row under its cursor is; the field says whether
    * the list shows in its state ("expanded", `setSemanticState`). */
  def setCompletionList(on: Boolean, list: Option[RenderNode], active: Option[RenderNode], name: () => String): Unit =
    if (RenderNode.reading && active.nonEmpty) Platform.announce(name())
  /** A tap takes no focus from a field here: a view that is not focusable leaves the field its keyboard. */
  def holdFocusOnPress(): Unit = ()
  def setAlt(text: String): Unit = if (Hop.needed(this)) Hop(() => setAlt(text)) else view.setContentDescription(if (text.isEmpty) null else text)

  /** What a reader that reads no tree of its own is told as the focus lands here (`everyui.access.Spoken`): nothing
    * here, where the reader reads the platform's own tree (`accessibleFocus`). */
  def readerFocus(describer: () => String, spoken: () => String): Unit = ()
  /** The focus landed here (the app's own focus, which Android's does not follow). With a screen reader on, this is
    * where TalkBack's focus goes: read out by its label, or else by the words inside it, as a button that its double
    * tap (or OK) presses. Without one, nothing is done: the checks and the delegate cost nothing on an ordinary run. */
  def accessibleFocus(click: () => Unit, name: () => String): Unit = if (Hop.needed(this)) Hop(() => accessibleFocus(click, name)) else if (RenderNode.reading) {
    view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES)
    if (android.os.Build.VERSION.SDK_INT >= 28) view.setScreenReaderFocusable(true)
    focusDelegate = true
    view.setAccessibilityDelegate(new View.AccessibilityDelegate {
      override def onInitializeAccessibilityNodeInfo(host: View, info: android.view.accessibility.AccessibilityNodeInfo): Unit = {
        super.onInitializeAccessibilityNodeInfo(host, info)
        if (hint.nonEmpty && android.os.Build.VERSION.SDK_INT >= 26) info.setHintText(hint)
        info.setClassName("android.widget.Button")
        if (outOfUse) info.setEnabled(false)
        if (wrong) info.setContentInvalid(true)
        info.setFocusable(true)
        info.setClickable(true)
        info.addAction(android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK)
      }
      override def performAccessibilityAction(host: View, action: Int, args: android.os.Bundle): Boolean =
        if (action == android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK) {
          click()
          true
        }
        else super.performAccessibilityAction(host, action, args)
    })
    view.performAccessibilityAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null)
  }

  /** "start", "center" or "end", by the reading direction (`Direction`). */
  def setTextAlign(align: String): Unit = if (Hop.needed(this)) Hop(() => setTextAlign(align)) else {
    textAlign = align
    applyAlign()
  }

  /** Which way the words run: "" the app's, "auto" their own (the first letter with a direction, falling back to the
    * app's), "ltr" or "rtl". The side their lines start from follows. */
  def setTextDirection(value: String): Unit = if (Hop.needed(this)) Hop(() => setTextDirection(value)) else {
    textDirection = value
    applyAlign()
  }

  /** A TextView breaks a word too long for its line where it must already. */
  def setWrapAnywhere(on: Boolean): Unit = ()
  /** Words that wrap are measured whole on one line here already, and wrap only at a width or a limit. */
  def setTextWhole(on: Boolean): Unit = ()
  /** Words cut by the platform itself as it draws them (Qt's layer): none here, where `TextView` measures and cuts
    * them, so it takes no cut (false). */
  def setTextCut(width: Double, lines: Int, side: String): Boolean = false
  /** Whether the platform's own cut (`setTextCut`) cut the words short: never here. */
  def textElided(): Boolean = false
  /** Words cut short to fit (`TextView.maxWidth`, `maxLines`) are cut by measuring alone; words that wrap and are
    * given no width of their own wrap at `width` where they would run past it (kept to their box), the view as wide. */
  /** Whether words held to a limit (`setTextLimit`) wrap at it here: they do. */
  def wrapsToLimit(): Boolean = true
  def setTextLimit(width: Double, lines: Int): Unit = if (Hop.needed(this)) Hop(() => setTextLimit(width, lines)) else view match {
    case _: EditText => ()
    case t: TextView if wrapping && explicitWidth < 0.0 =>
      wrapLimit = 0.0
      measure(t)
      if (width > 0.0 && laidOutWidth > width) wrapLimit = width
      val params = view.getLayoutParams
      params.width = if (wrapLimit > 0.0) math.round(wrapLimit * EmbedView.scaleOf(view)).toInt
        else ViewGroup.LayoutParams.WRAP_CONTENT
      view.setLayoutParams(params)
    case _ => ()
  }
  /** Words measure as they will be drawn from the moment they are set. */
  def textMeasurable(ready: () => Unit): Boolean = true

  /** Text on the side the app reads from, whatever script its words are in: a TextView's own start is where its
    * first letter reads from, so a Latin line in Arabic sat on the left. A field is mirrored with the root already, so
    * its start stays logical. */
  private[render] def applyAlign(): Unit = view match {
    case e: EditText =>
      // words given a direction of their own (a path, an address, a query by its first letter) start on their own side
      e.setTextDirection(RenderNode.textDirection(textDirection))
      val own = textDirection.nonEmpty
      e.setTextAlignment(if (textAlign == "center") View.TEXT_ALIGNMENT_CENTER
        else if (textAlign == "end") { if (own) View.TEXT_ALIGNMENT_TEXT_END else View.TEXT_ALIGNMENT_VIEW_END }
        else if (own) View.TEXT_ALIGNMENT_TEXT_START else View.TEXT_ALIGNMENT_VIEW_START)
    case t: TextView =>
      t.setTextDirection(RenderNode.textDirection(textDirection))
      val rtl = everyui.text.Bidi.rightToLeft(textDirection, t.getText.toString, Host.rtl)
      val side = if (textAlign == "center") android.view.Gravity.CENTER_HORIZONTAL
        else if ((textAlign == "end") != rtl) android.view.Gravity.RIGHT else android.view.Gravity.LEFT
      t.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY)
      t.setGravity(android.view.Gravity.TOP | side)
    case _ => ()
  }

  /** The picture in one colour (`"#rrggbb"`), its transparency kept, or as it is for `""`. */
  def setTint(hex: String): Unit = if (Hop.needed(this)) Hop(() => setTint(hex)) else view match {
    case i: ImageView =>
      tinted = hex.nonEmpty
      if (hex.isEmpty) darkenPicture(i)
      else i.setColorFilter(RenderNode.color(hex), android.graphics.PorterDuff.Mode.SRC_IN)
    case _ => ()
  }

  /** A picture drawn `share` darker (0 as it is): its stand-in for a blur where blur is not drawn
    * (`everyui.perf.Quality`), the colours multiplied once rather than blurred; nothing on a tinted one, or on any other
    * view. */
  def setDarken(share: Double): Unit = if (Hop.needed(this)) Hop(() => setDarken(share)) else view match {
    case i: ImageView =>
      darkened = share
      if (!tinted) darkenPicture(i)
    case _ => ()
  }
  private var tinted = false
  private var darkened = 0.0
  private def darkenPicture(i: ImageView): Unit =
    if (darkened <= 0.0) i.clearColorFilter()
    else {
      val v = math.round(255.0 * math.max(0.0, 1.0 - darkened)).toInt
      i.setColorFilter(android.graphics.Color.rgb(v, v, v), android.graphics.PorterDuff.Mode.MULTIPLY)
    }

  /** The picture the view draws, or none (which lets the one it was drawing go): the last one asked for, never one
    * that came after another was. An SVG is drawn again sharper where the view shows it larger than it was drawn. A
    * picture larger than the view is decoded no larger than the view needs where its size is known by then
    * (`Host.bitmapFor`). */
  def setImageSource(uri: String): Unit = if (Hop.needed(this)) Hop(() => setImageSource(uri)) else view match {
    case i: ImageView =>
      pictured.ask(uri)
      stopMoving()
      val (wide, high) = pixelsDrawn
      if (uri.isEmpty) i.setImageDrawable(null)
      // (one that fails, asked for again after it was let go: what the view still draws stays, and it is told)
      else Host.bitmapFor(uri, wide, high)(b => if (drawn.came(uri, b != null)) {
        stopMoving()
        i.setImageBitmap(b)
        sharpen()
        Host.movingBytes(b).foreach { bytes =>
          movingPlayer = new MovingPlayer(i, uri, bytes, () => pixelsDrawn, () => stopMoving())
          movingPlayer.play(imagePlaying)
          if (movesHeard != null) movesHeard(true)
        }
      })
    case _ => ()
  }
  // the screen's pixels it is drawn at, 0 where not known yet
  private def pixelsDrawn: (Int, Int) = (if (explicitWidth > 0.0) math.ceil(explicitWidth * Host.scale).toInt else 0,
    if (explicitHeight > 0.0) math.ceil(explicitHeight * Host.scale).toInt else 0)

  // what plays its picture, where that moves; whether it is to; and who hears whether it does
  private var movingPlayer: MovingPlayer = null
  private var imagePlaying = false
  private var movesHeard: Boolean => Unit = null
  // its picture no longer one that moves: another is asked for, or it cannot be played
  private def stopMoving(): Unit = if (movingPlayer != null) {
    movingPlayer.drop()
    movingPlayer = null
    if (movesHeard != null) movesHeard(false)
  }
  /** Whether its picture moves, where it is one that does (`MovingPlayer`): off until told, and at rest on the frame it
    * was at, to go on from there. */
  def setImagePlaying(on: Boolean): Unit = if (Hop.needed(this)) Hop(() => setImagePlaying(on)) else {
    imagePlaying = on
    if (movingPlayer != null) movingPlayer.play(on)
  }
  /** Whether its picture is smoothed as it is drawn larger than it is, or each of its pixels a square. */
  def setImageSmooth(on: Boolean): Unit = if (Hop.needed(this)) Hop(() => setImageSmooth(on)) else view match {
    case p: PictureView => p.smooth(on)
    case _ => ()
  }
  /** `f` told whether its picture is one that moves and Android plays (a GIF or a WebP, from Android 9): now, as one
    * that does comes, and as another is asked for in its place. */
  def hearImageMoves(f: Boolean => Unit): Unit = if (Hop.needed(this)) Hop(() => hearImageMoves(f)) else {
    movesHeard = f
    f(movingPlayer != null)
  }
  // the picture it was asked for last, and whether it is drawn: made with the first
  private var drawn: everyui.image.PictureDrawn = null
  private def pictured: everyui.image.PictureDrawn = {
    if (drawn == null) drawn = new everyui.image.PictureDrawn
    drawn
  }
  /** `f` told whether the picture asked for last is drawn (`setImageSource`), as it comes or fails: (true, false), or
    * (false, whether the one before it still is). `unhearImage` tells nobody any more. */
  def hearImage(f: (Boolean, Boolean) => Unit): Unit = pictured.hear(f)
  def unhearImage(): Unit = if (drawn != null) drawn.hear(null)
  /** Whether the picture asked for last is still on its way, and nothing drawn meanwhile. */
  def imageComing(): Boolean = drawn != null && drawn.coming
  // an SVG drawn again where the view shows it larger than it was drawn
  private def sharpen(): Unit = if (drawn != null && drawn.source.nonEmpty) view match {
    case i: ImageView => Host.sharper(drawn.source, explicitWidth, explicitHeight).foreach { b =>
      val shown = i.getDrawable match {
        case d: android.graphics.drawable.BitmapDrawable => d.getBitmap
        case _ => null
      }
      if (shown != null && !(shown eq b)) i.setImageBitmap(b)
    }
    case _ => ()
  }

  /** A `TextView` draws its baseline `-ascent` (whole pixels) below its top: shift it so the baseline lands where the
    * shared line box puts it. */
  private def placeY(): Unit = {
    view.setTranslationY(restY.toFloat)
    moved()
  }
  // the group it is in, where that is laid out over its children's reach (NodeGroup.childMoved), told it moved
  private def moved(): Unit = {
    view.getParent match {
      case g: NodeGroup =>
        g.childMoved()
        // where it is, against what is beside it, is whether a group seen through overlaps itself (`Overlap`)
        NodeGroup.recheck(g)
      case _ => ()
    }
    // a motion looks again at whether it is in sight (Motion)
    Motion.moved()
  }

  // Where the view sits down its parent: a line of text by its baseline
  private def restY: Double = view match {
    case _: EditText => top
    case t: TextView => top + face.baseline(fontSize) + t.getPaint.getFontMetricsInt.ascent
    case _ => top
  }
}

object RenderNode {
  /** A field's hint in the colour of its words, `color`: 55% as opaque, as Qt's is. */
  private[render] def fainter(color: Int): Int =
    (math.round((color >>> 24) * 0.55f) << 24) | (color & 0xffffff)

  /** The render root's node (`root`), which hears every touch's moves and lift as well (`toRoot`). */
  private[render] var rootNode: RenderNode = null
  /** The node whose page the app gave the keys (`focusWeb`), while it has them. */
  private[render] var keyedPage: Option[RenderNode] = None

  // The nodes a touch went down on that only watch for a long press (a tip's: `watchesOnly`) and left the touch to what
  // holds them, innermost first: they hear no more of it, so the root, which sees all of it, tells them of the hold
  // after the platform's long-press time, unless the finger moved further than a tap may or lifted first. A hold one
  // heard is no tap on what has the touch (`heldLong`), as a long press on what has it is not.
  private var watching: List[RenderNode] = Nil
  private var watchFrom: (Float, Float) = (0f, 0f)
  private var watchAsk: Runnable = null
  /** Whether a node that only watches for a long press heard one in the touch going on. */
  private[render] var heldLong = false

  /** `node` told of a hold in the touch going down, which it leaves to what holds it. */
  private[render] def watchHold(node: RenderNode): Unit = watching = watching :+ node

  /** A touch at the root (`NodeGroup.dispatchTouchEvent`), before it is handed to the views under it, and after
    * (`handed`): the holds watched (`watchHold`) asked for as it went down, and let go as it moves or ends. */
  private[render] def rootTouch(e: MotionEvent, handed: Boolean): Unit = e.getActionMasked match {
    case MotionEvent.ACTION_DOWN =>
      if (!handed) {
        // a page the app gave the keys loses them to a touch outside it, as a browser's frame does
        keyedPage.filterNot(p => NodeGroup.holds(p.view, e.getRawX, e.getRawY)).foreach(_.focusWeb(false))
        unwatch()
        heldLong = false
      }
      else if (watching.nonEmpty) {
        watchFrom = (e.getRawX, e.getRawY)
        val ask: Runnable = () => {
          watchAsk = null
          heldLong = true
          val told = watching
          watching = Nil
          told.foreach(_.heldAt(watchFrom))
        }
        watchAsk = ask
        Host.root.postDelayed(ask, android.view.ViewConfiguration.getLongPressTimeout.toLong)
      }
    case MotionEvent.ACTION_MOVE => if (!handed && watching.nonEmpty) {
      val slop = android.view.ViewConfiguration.get(Host.root.getContext).getScaledTouchSlop
      if (math.abs(e.getRawX - watchFrom._1) > slop || math.abs(e.getRawY - watchFrom._2) > slop) unwatch()
    }
    case MotionEvent.ACTION_UP | MotionEvent.ACTION_CANCEL => if (!handed) unwatch()
    case _ => ()
  }

  private def unwatch(): Unit = {
    if (watchAsk != null) Host.root.removeCallbacks(watchAsk)
    watchAsk = null
    watching = Nil
  }

  /** A view's text direction for `setTextDirection`'s value: "auto" by the first letter with one (the app's where
    * there is none), "ltr", "rtl", or the app's for "". */
  def textDirection(value: String): Int = value match {
    case "auto" => if (Host.rtl) View.TEXT_DIRECTION_FIRST_STRONG_RTL else View.TEXT_DIRECTION_FIRST_STRONG_LTR
    case "ltr" => View.TEXT_DIRECTION_LTR
    case "rtl" => View.TEXT_DIRECTION_RTL
    case _ => View.TEXT_DIRECTION_INHERIT
  }

  /** An ordinary field's input type, words to be read: a capital to start each sentence and corrections offered, as a
    * stock EditText for prose has. Without CAP_SENTENCES Gboard and the other keyboards open in lowercase. */
  val prose: Int = android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES |
    android.text.InputType.TYPE_TEXT_FLAG_AUTO_CORRECT

  /** The Autofill Framework's hint for an `autocomplete` token: View's own constants where it has one, else androidx's
    * `HintConstants` (the same strings, which every service knows); "" where neither names it. */
  def autofillHint(token: String): String = token match {
    case "username" => View.AUTOFILL_HINT_USERNAME
    case "current-password" => View.AUTOFILL_HINT_PASSWORD
    case "new-password" => "newPassword"
    case "one-time-code" | "one-time-code-text" => "smsOTPCode"
    case "email" => View.AUTOFILL_HINT_EMAIL_ADDRESS
    case "tel" => View.AUTOFILL_HINT_PHONE
    case "name" => View.AUTOFILL_HINT_NAME
    case "given-name" => "personGivenName"
    case "additional-name" => "personMiddleName"
    case "family-name" => "personFamilyName"
    case "street-address" => View.AUTOFILL_HINT_POSTAL_ADDRESS
    case "address-line1" => "streetAddress"
    case "address-line2" => "extendedAddress"
    case "address-level2" => "addressLocality"
    case "address-level1" => "addressRegion"
    case "postal-code" => View.AUTOFILL_HINT_POSTAL_CODE
    case "country" => "addressCountry"
    case "cc-name" => "creditCardHolderName"
    case "cc-number" => View.AUTOFILL_HINT_CREDIT_CARD_NUMBER
    case "cc-exp" => View.AUTOFILL_HINT_CREDIT_CARD_EXPIRATION_DATE
    case "cc-exp-month" => View.AUTOFILL_HINT_CREDIT_CARD_EXPIRATION_MONTH
    case "cc-exp-year" => View.AUTOFILL_HINT_CREDIT_CARD_EXPIRATION_YEAR
    case "cc-csc" => View.AUTOFILL_HINT_CREDIT_CARD_SECURITY_CODE
    case "bday" => "birthDateFull"
    case _ => ""
  }

  /** Whether a picture's address is one that is fetched (a download, a file, bytes in memory), rather than one of the
    * APK's own. */
  def fetched(uri: String): Boolean =
    uri.startsWith("http") || uri.startsWith("file:") || everyui.file.HeldBytes.is(uri)

  /** A field of one line's return key, as every platform has it (`everyui.text.ReturnKey`, CONSUMING.md "Return in a
    * field of one line"). The keyboard on the screen's action key (Done, Search, Next, Go, Send: no key event) is, where
    * the app hears the field's action (`onInputAction`: NaboTV's DeviceField), the keyboard put away, `onInputDone`,
    * then the action, unless the action keeps the field typed in ("send"), when the keyboard stays and only the action
    * is heard; and where it does not, Enter pressed and let go through the app's key hook, as a keyboard's Return is on
    * the web and an iPhone (a TextInput's return key: submitted, or the focus moved on for "next"), then the keyboard
    * put away and `onInputDone` where the field still has it after the app has heard it and left it to the field (not
    * taken by the app's key hook), unless its action is "send".
    * A keyboard's own Enter key (a key event, which the app's key hook has heard already in
    * `EveryUIActivity.dispatchKeyEvent`, and which comes here as it goes down and again as it comes up) is the action
    * where the app hears it, once, as it goes down; elsewhere the app's hearing it was all. In a box of lines
    * (`FieldView.box`: a TextArea's) Return is a line break, the platform's own, as on an iPhone and the web. */
  def acting(e: FieldView): Unit = e.setOnEditorActionListener((_, _, key) => if (e.box) false else {
    val soft = key == null
    val ends = everyui.text.ReturnKey.endsTyping(e.actionName)
    e.action match {
      case Some(act) =>
        if (soft) {
          if (ends) {
            release(e)
            e.done()
          }
          act()
        }
        else if (key.getAction == KeyEvent.ACTION_DOWN) {
          e.done()
          act()
        }
      case None =>
        if (soft && Host.key != null) {
          // as a key comes, with nothing held: whatever the last key held is let go by now
          Host.modifiers = everyui.event.Modifiers(false, false, false, false)
          val taken = Host.key("Enter", true)
          Host.key("Enter", false)
          // a key the app took for itself (a completion chosen, a row editor's commit, a press) leaves the keyboard to it
          if (!taken && ends && e.hasFocus) {
            release(e)
            e.done()
          }
        }
    }
    true
  })

  // the field whose keyboard was refused as the window had not the focus
  private val keyboardAsk = new KeyboardAsk[FieldView]

  /** The keyboard on the screen asked for `e`, and kept to be asked for again where the window has not the focus yet. */
  private[render] def askKeyboard(e: FieldView): Unit = {
    val keyboard = Host.activity.getSystemService(Context.INPUT_METHOD_SERVICE).asInstanceOf[android.view.inputmethod.InputMethodManager]
    keyboardAsk.asked(e, keyboard.showSoftInput(e, 0), e.hasWindowFocus)
  }

  /** The window has the focus: the field it was refused for asked for its keyboard again, while it is still typed in; on
    * a turn of its own, as Android takes the field as the one typed in only after it has told the window. Not on a
    * television, where the keyboard covers the screen and comes only as a press asks for it. */
  private[render] def windowFocused(): Unit = keyboardAsk.again(e => e.typing && !Platform.remoteNavigation())
    .foreach(e => e.post(() => if (e.typing) askKeyboard(e)))

  /** The field's keyboard taken away: the keyboard on the screen put away, Android's focus moved to the root, and the
    * field no longer a field until it is edited again (`FieldView.edit`). */
  def release(e: FieldView): Unit = {
    val keyboard = Host.activity.getSystemService(Context.INPUT_METHOD_SERVICE).asInstanceOf[android.view.inputmethod.InputMethodManager]
    keyboard.hideSoftInputFromWindow(e.getWindowToken, 0)
    if (e.hasFocus) {
      // to the root rather than clearFocus, which hands Android's focus straight back to the first field
      Host.root.setFocusableInTouchMode(true)
      Host.root.requestFocus()
    }
    e.edit(false)
  }

  /** The maker and the model as one name, the maker left off where the model already starts with it ("Google Streamer",
    * not "Google Google Streamer"). `named` is for what a device calls itself: the maker capitalised, and a name even
    * when there is no model. */
  def maker(manufacturer: String, model: String, named: Boolean): String = {
    val m = Option(manufacturer).map(_.trim).getOrElse("")
    val maker = if (named && m.nonEmpty) m.substring(0, 1).toUpperCase + m.substring(1) else m
    val kind = Option(model).map(_.trim).getOrElse("")
    if (kind.isEmpty) { if (maker.nonEmpty) maker else if (named) "Android device" else "" }
    else if (maker.isEmpty || kind.toLowerCase.startsWith(maker.toLowerCase)) kind
    else maker + " " + kind
  }

  /** Whether a screen reader (TalkBack, or any service that reads the screen) is on now. */
  def reading: Boolean = {
    val manager = Host.activity.getSystemService(Context.ACCESSIBILITY_SERVICE).asInstanceOf[android.view.accessibility.AccessibilityManager]
    // on a television there is no touch to explore, so a service that speaks counts as well
    manager != null && manager.isEnabled && (manager.isTouchExplorationEnabled ||
      !manager.getEnabledAccessibilityServiceList(android.accessibilityservice.AccessibilityServiceInfo.FEEDBACK_SPOKEN).isEmpty)
  }

  /** A tab's stops for `t`'s words, `columns` of its face's spaces apart: one at each, out to 64 of them, for Android
    * goes on from the last in steps of its own. */
  def tabStops(t: TextView, columns: Int): Array[android.text.style.TabStopSpan.Standard] = {
    val step = math.max(1, math.round(t.getPaint.measureText(" ") * columns))
    Array.tabulate(64)(i => new android.text.style.TabStopSpan.Standard(step * (i + 1)))
  }

  /** How many lines a string is written as: one, plus a line for every newline in it. */
  def lineCount(text: CharSequence): Int = {
    var lines = 1
    var i = 0
    while (i < text.length) {
      if (text.charAt(i) == '\n') lines += 1
      i += 1
    }
    lines
  }

  /** The widest of the lines a string is written as.
    *
    * Measured line by line rather than as one run: a run advance over the whole string walks straight past the
    * newlines and answers with every line laid end to end, which is a box wide enough for all of them and a
    * subtitle sitting in the left third of it.
    */
  def widest(paint: Paint, whole: String): Double = {
    var best = 0.0
    var from = 0
    var more = true
    while (more) {
      val at = whole.indexOf('\n', from)
      val end = if (at < 0) whole.length else at
      if (end > from) {
        // a right-to-left run measured as left-to-right comes out short of what is drawn: Arabic words overran their
        // box by a letter or two, off the end of a line placed by its width
        val run = paint.getRunAdvance(whole, from, end, from, end, RenderNode.rightToLeft(whole, from, end), end).toDouble
        if (run > best) best = run
      }
      if (at < 0) more = false else from = at + 1
    }
    best
  }

  /** Whether the first letter with a direction in `from` to `end` reads right to left, as a TextView takes the line. */
  def rightToLeft(whole: String, from: Int, end: Int): Boolean = {
    var i = from
    var found = 0
    while (found == 0 && i < end) {
      val d = Character.getDirectionality(whole.charAt(i))
      if (d == Character.DIRECTIONALITY_RIGHT_TO_LEFT || d == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC) found = 2
      else if (d == Character.DIRECTIONALITY_LEFT_TO_RIGHT) found = 1
      i += 1
    }
    found == 2
  }

  /** The nearest of a `GradientDrawable`'s eight directions to a CSS angle (0 runs bottom to top, 90 left to right). */
  def orientation(angle: Double): android.graphics.drawable.GradientDrawable.Orientation = {
    import android.graphics.drawable.GradientDrawable.Orientation
    val all = Array(Orientation.BOTTOM_TOP, Orientation.BL_TR, Orientation.LEFT_RIGHT, Orientation.TL_BR, Orientation.TOP_BOTTOM,
      Orientation.TR_BL, Orientation.RIGHT_LEFT, Orientation.BR_TL)
    all((((math.round(angle / 45.0) % 8) + 8) % 8).toInt)
  }

  /** A gradient along one axis as a 256-pixel strip of it, stretched over the box: `quarter` turns from bottom-to-top
    * (CSS's 0deg), the stops at `at` (0 to 1) in `colors`. */
  def strip(colors: Array[Int], at: Array[Double], quarter: Int): android.graphics.drawable.Drawable = {
    val n = 256
    val pixels = Array.tabulate(n) { i =>
      val p = (i + 0.5) / n
      val k = math.max(0, math.min(at.length - 2, at.lastIndexWhere(_ <= p)))
      val span = at(k + 1) - at(k)
      val f = if (span <= 0.0) 0.0 else math.max(0.0, math.min(1.0, (p - at(k)) / span))
      def mix(shift: Int): Int = {
        val a = (colors(k) >>> shift) & 255
        val b = (colors(k + 1) >>> shift) & 255
        math.round(a + (b - a) * f).toInt
      }
      (mix(24) << 24) | (mix(16) << 16) | (mix(8) << 8) | mix(0)
    }
    // along the strip in the gradient's direction: bottom to top, left to right, top to bottom, right to left
    val ordered = if (quarter == 0 || quarter == 3) pixels.reverse else pixels
    val across = quarter == 1 || quarter == 3
    val bitmap = android.graphics.Bitmap.createBitmap(ordered, if (across) n else 1, if (across) 1 else n, Bitmap.Config.ARGB_8888)
    val drawable = new android.graphics.drawable.BitmapDrawable(Host.activity.getResources, bitmap)
    drawable.setFilterBitmap(true)
    drawable
  }

  /** The seam's `"#rrggbb"` or `"#rrggbbaa"` as Android's ARGB. */
  def color(hex: String): Int =
    if (hex.length == 9) android.graphics.Color.parseColor("#" + hex.substring(7) + hex.substring(1, 7)) else android.graphics.Color.parseColor(hex)
}

/** A container: each child is laid out at its own size at the origin and placed by its translation — absolute
  * positioning, as the DOM and SceneGraph backends have it. Children are never squeezed to fit the group, and draw
  * outside its bounds, like a `div` without `overflow`. */
final class NodeGroup(context: Context) extends ViewGroup(context) with DrawnGround {
  setClipChildren(false)
  setClipToPadding(false)
  /** Whether a motion fades it (`RenderNode.setMotion`), which takes its alpha below 1 without its node hearing of it. */
  private[render] var fading = false
  // a child's box in this group's units, for `kind`
  private lazy val hit = new android.graphics.Rect

  /** Whether it is drawn past the render root's edges, to the window's (`RenderNode.setPastScreen`). */
  private[render] var bleeds = false
  // Whether this, the render root, holds something that bleeds now: it is then cut by no outline, nor by the view it is
  // in, and cuts what does not bleed itself as it draws (`drawPast`), its ground (`under`, no view's background then,
  // which is only ever drawn in the view's own bounds) drawn to the window's edge too
  private var past = false
  private var under: android.graphics.drawable.Drawable = null
  // whether it is to be cut to its outline, whatever it is while it is `past`
  private var outlined = false

  /** Its own ground, wherever it is kept. */
  private[render] def ground: android.graphics.drawable.Drawable = if (past) under else getBackground

  override def setBackground(drawable: android.graphics.drawable.Drawable): Unit =
    if (past) {
      under = drawable
      invalidate()
    }
    else super.setBackground(drawable)

  override def setClipToOutline(on: Boolean): Unit = {
    outlined = on
    super.setClipToOutline(on && !past)
  }

  /** The render root looked at again, as what it holds bleeds or stops, comes or goes. */
  private[render] def repast(): Unit = {
    var found = false
    var i = 0
    while (!found && i < getChildCount) {
      found = bleeding(getChildAt(i))
      i += 1
    }
    if (found != past) {
      if (found) {
        under = getBackground
        super.setBackground(null)
        past = true
      }
      else {
        past = false
        super.setBackground(under)
        under = null
      }
      // (a view that draws, for a video's surface in the window: with no background it would be taken for a clear one)
      setWillNotDraw(!past)
      super.setClipToOutline(outlined && !past)
      openHolder()
      invalidate()
    }
    // (another of them bleeds now, or no longer: what is drawn past the screen is another set)
    else if (past) invalidate()
  }

  /** The view this, the render root, is in cutting it to its own bounds (as Android's do), or not while something is drawn
    * past them: said again of the new activity's as the root is moved into it. */
  private[everyui] def openHolder(): Unit = getParent match {
    case holder: ViewGroup => if (holder.getClipChildren == past) holder.setClipChildren(!past)
    case _ => ()
  }

  /** Drawn again where the window about it changed, or what covers the screen did (`Host.edges`). */
  private[render] def edgesMoved(): Unit = if (past) invalidate()

  private def bleeding(child: View): Boolean = child match {
    case g: NodeGroup => g.bleeds
    case _ => false
  }

  override def onViewAdded(child: View): Unit = {
    super.onViewAdded(child)
    if (bleeding(child) && (this eq Host.root)) repast()
  }

  override def onViewRemoved(child: View): Unit = {
    super.onViewRemoved(child)
    if (bleeding(child) && (this eq Host.root)) repast()
  }

  // what bleeds is drawn by `drawPast`, before the rest and outside its cut
  override protected def drawChild(canvas: android.graphics.Canvas, child: View, time: Long): Boolean =
    if (past && bleeding(child)) false else super.drawChild(canvas, child, time)

  /** The render root's drawing while something in it bleeds: its ground and what bleeds over the whole window, or cut to
    * the screen while a dialog's sheet has the edges (`Host.edges`), which are the window's own ground then; and the rest
    * over them, cut to the screen as the root's outline cuts it otherwise. The cut is round the whole of the rest rather
    * than each child, as Android draws what is raised (a shadow) at the end of them all, outside a cut of its own. */
  private def drawPast(canvas: android.graphics.Canvas): Unit = {
    val behind = canvas.save()
    if (Host.edges.nonEmpty) cutToScreen(canvas)
    if (under != null) {
      getParent match {
        case holder: View =>
          val box = WindowBox.of(getTranslationX.toDouble, getTranslationY.toDouble, holder.getWidth.toDouble,
            holder.getHeight.toDouble, getScaleX.toDouble)
          under.setBounds(math.floor(box.x).toInt, math.floor(box.y).toInt, math.ceil(box.right).toInt,
            math.ceil(box.bottom).toInt)
        case _ => under.setBounds(0, 0, getWidth, getHeight)
      }
      under.draw(canvas)
    }
    var i = 0
    while (i < getChildCount) {
      val child = getChildAt(i)
      if (bleeding(child) && child.getVisibility == View.VISIBLE) super.drawChild(canvas, child, getDrawingTime)
      i += 1
    }
    canvas.restoreToCount(behind)
    val screen = canvas.save()
    cutToScreen(canvas)
    if (soft != null && soft.on) soft.draw(canvas) else super.dispatchDraw(canvas)
    canvas.restoreToCount(screen)
    if (Host.tint != null) canvas.drawPaint(Host.tint)
  }

  private def cutToScreen(canvas: android.graphics.Canvas): Unit =
    if (cutAt != null) canvas.clipRect(cutAt) else canvas.clipRect(0f, 0f, getWidth.toFloat, getHeight.toFloat)

  /** Whether what it draws overlaps itself (`Overlap`), read by Android as its drawing is recorded and used only while
    * it is seen through. Where it does not, Android fades it a draw at a time, at the screen's own pixels; where it does,
    * into a layer of its own size that the scaled root stretches (`Host.scaleRoot`), which softens the words in it. A
    * group drawn whole (an alpha of 1, no fading motion) is not looked through: Android never reads the answer then, and
    * its node records it again as it is first seen through (`RenderNode.setOpacity`). */
  override def hasOverlappingRendering(): Boolean =
    if (getAlpha >= 1f && !fading) true
    else Overlap.overlaps(kind(Array(NodeGroup.overlapBudget)))

  /** What its drawing is to `Overlap`, from its own ground and what it holds, looking through no more than `budget(0)`
    * more views (taken from it as they are looked at), past which it is taken to overlap. */
  private[render] def kind(budget: Array[Int]): Int = {
    val count = getChildCount
    budget(0) -= 1 + count
    if (budget(0) < 0 || blurred || (soft != null && soft.on) || fades._1 > 0f || fades._2 > 0f) Overlap.Overlaps
    else {
      val kinds = new Array[Int](count)
      val boxes = new Array[Float](count * 4)
      var drawn = 0
      var overlapping = false
      var i = 0
      while (!overlapping && i < count) {
        val child = getChildAt(i)
        if (child.getVisibility == View.VISIBLE && child.getAlpha > 0f) {
          val k = child match {
            case g: NodeGroup => g.kind(budget)
            case t: OutlinedText => t.kind
            case p: PictureView => Overlap.picture(p.grounded, p.blurred)
            case _ => Overlap.Overlaps
          }
          // a shadow is drawn under it, over whatever is beside it
          kinds(drawn) = if (child.getElevation > 0f || child.getTranslationZ > 0f) k | Overlap.Overlaps else k
          if (Overlap.overlaps(kinds(drawn))) overlapping = true
          child.getHitRect(hit)
          boxes(drawn * 4) = hit.left.toFloat
          boxes(drawn * 4 + 1) = hit.top.toFloat
          boxes(drawn * 4 + 2) = hit.right.toFloat
          boxes(drawn * 4 + 3) = hit.bottom.toFloat
          drawn += 1
        }
        i += 1
      }
      if (overlapping) Overlap.Overlaps
      else Overlap.group(grounded, kinds, drawn, Overlap.crosses(boxes, kinds, drawn, 1f))
    }
  }
  /** Its node, once it hears the pointer (`RenderNode.listen`). */
  private[render] var hearer: RenderNode = null

  override def onMeasure(widthSpec: Int, heightSpec: Int): Unit = {
    var i = 0
    while (i < getChildCount) {
      val child = getChildAt(i)
      val params = child.getLayoutParams
      child.measure(spec(params.width), spec(params.height))
      i += 1
    }
    // the render root drawn smaller than a unit to a pixel is laid out that much larger, so its edges are the window's
    val grown = if ((this eq Host.root) && Host.scale > 0.0 && Host.scale < 1.0) 1.0 / Host.scale else 1.0
    acrossToReach = View.MeasureSpec.getMode(widthSpec) == View.MeasureSpec.UNSPECIFIED
    downToReach = View.MeasureSpec.getMode(heightSpec) == View.MeasureSpec.UNSPECIFIED
    val (across, down) = reach()
    setMeasuredDimension(
      if (acrossToReach) across else math.ceil(View.getDefaultSize(0, widthSpec) * grown - 0.001).toInt,
      if (downToReach) down else math.ceil(View.getDefaultSize(0, heightSpec) * grown - 0.001).toInt)
  }

  // A group given no size (a container sized by nothing, a form) would be 0 by 0, and Android draws nothing in a view
  // with no room and sends it no touch, so what is in it was never seen: it is laid out over where its children reach
  // instead, as a `div` of no size shows what is in it. Its size to EveryUI is 0 all the same (`getWidth`).
  private var acrossToReach = false
  private var downToReach = false
  private def reach(): (Int, Int) = {
    var across = 0f
    var down = 0f
    var i = 0
    while (i < getChildCount) {
      val child = getChildAt(i)
      across = math.max(across, child.getTranslationX + child.getMeasuredWidth)
      down = math.max(down, child.getTranslationY + child.getMeasuredHeight)
      i += 1
    }
    (math.ceil(across).toInt, math.ceil(down).toInt)
  }

  /** A child moved (its translation): a group laid out over its children's reach is laid out again where they now
    * reach past it, or no longer to its edge. */
  private[render] def childMoved(): Unit = if (acrossToReach || downToReach) {
    val (across, down) = reach()
    if ((acrossToReach && across != getMeasuredWidth) || (downToReach && down != getMeasuredHeight)) requestLayout()
  }

  override def onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int): Unit = {
    var i = 0
    while (i < getChildCount) {
      val child = getChildAt(i)
      child.layout(0, 0, child.getMeasuredWidth, child.getMeasuredHeight)
      i += 1
    }
  }

  override def shouldDelayChildPressedState(): Boolean = false

  /** Where this is a scroll's (`RenderNode.setScrollable`), the way it scrolls: 1 down, 2 across, 0 not at all; and
    * what takes a finger's drag along it from whatever under it the finger went down on, told where it went down. */
  private[render] var scrollsAlong: Int = 0
  /** How strongly its ends fade (`RenderNode.setEdgeFade`): its start (left or top) and its end, 0 or 1. */
  private[render] var fades: (Float, Float) = (0f, 0f)
  override protected def getTopFadingEdgeStrength(): Float = fades._1
  override protected def getBottomFadingEdgeStrength(): Float = fades._2
  override protected def getLeftFadingEdgeStrength(): Float = fades._1
  override protected def getRightFadingEdgeStrength(): Float = fades._2
  private[render] var takeDrag: (MotionEvent, Float, Float) => Unit = null
  /** How far it has scrolled from its top or its left, and how far it can (`RenderNode.setScrolled`); `scrolledMost`
    * below 0 while it has not said, when it is taken to go either way. */
  private[render] var scrolledAt: Double = 0.0
  private[render] var scrolledMost: Double = -1.0
  /** Whether a drag along it can still scroll it `toward` (1 on, -1 back). */
  private[render] def goes(toward: Int): Boolean = scrolledMost < 0.0 || everyui.event.DragAxis.goes(scrolledAt, scrolledMost, toward)
  // where the finger went down, as each touch passes on to what is under it
  private var downX = 0f
  private var downY = 0f
  // the way this touch settled, once it went further than a tap may (everyui.event.DragAxis): 1 along this scroll, -1
  // across it, 0 not yet; and whether it was just taken, for the drag to be handed over once what had it is cancelled
  private var settled = 0
  private var taking = false

  /** A finger that moves along the scroll further than a tap may takes the drag from what it went down on, as a
    * ScrollView does: that is told it was cancelled (no tap, its press let go), and the scroll then hears it go down
    * where it did and every move after. Without it, a card a tap is heard on held every touch that began on it, and a
    * swipe scrolled nothing unless it began between the cards. The first move further than a tap may settles it for
    * the whole touch, as the shared scrolls settle their own drags (DragAxis, with the same slop, so both settle on
    * the same move): only one mostly along the scroll is taken, and one mostly across never is, so a page lets a rail
    * in it have a sideways swipe, and a slider across it its drag, and a rail lets the page have a swipe down. Nor is
    * a drag taken from a scroll the same way in this one, under the finger, that can still go the way the drag would
    * take it, nor from a page's web view that can (`scrollUnder`): the innermost that can has it, and one that cannot
    * (a table's rows as tall as they are, in a chat's message) leaves it to this. */
  override def onInterceptTouchEvent(e: MotionEvent): Boolean = scrollsAlong != 0 && takeDrag != null && {
    val action = e.getActionMasked
    if (action == MotionEvent.ACTION_DOWN) {
      downX = e.getRawX
      downY = e.getRawY
      settled = 0
      taking = false
      false
    }
    else if (action == MotionEvent.ACTION_MOVE && settled == 0) {
      settled = everyui.event.DragAxis.settle(e.getRawX - downX, e.getRawY - downY, scrollsAlong == 1,
        everyui.event.ScrollPress.slop * Host.touchScale)
      // the way the content under the finger would go: on, where the finger goes back up or left
      val toward = -math.signum(if (scrollsAlong == 1) e.getRawY - downY else e.getRawX - downX).toInt
      taking = settled > 0 && !NodeGroup.scrollUnder(this, scrollsAlong, downX, downY, toward)
      taking
    }
    else false
  }

  // the drag taken (`onInterceptTouchEvent`) handed to the scroll once the view that had it has heard it cancelled,
  // so its lift (heard at the root too) ends nothing the scroll starts
  override def dispatchTouchEvent(e: MotionEvent): Boolean = {
    // the root sees every touch whole, for the holds of what left it to others (`RenderNode.rootTouch`)
    val root = this eq Host.root
    if (root) {
      RenderNode.rootTouch(e, handed = false)
      TapReach.before(e)
    }
    val taken = super.dispatchTouchEvent(e)
    if (root) RenderNode.rootTouch(e, handed = true)
    // (kept for the small control the finger reaches, where nothing under it took the touch)
    val handled = (root && TapReach.after(e)) || taken
    if (taking) {
      taking = false
      takeDrag(e, downX, downY)
      true
    }
    else handled
  }

  /** A blur drawn by hand before Android 12 (SoftBlur), made when one is first asked for. */
  private var soft: SoftBlur = null

  def blur(sigma: Double): Unit = {
    if (soft == null) soft = new SoftBlur(this, c => drawSharp(c))
    soft.set(sigma)
  }

  private def drawSharp(canvas: android.graphics.Canvas): Unit = super.dispatchDraw(canvas)

  // where it cuts what it draws, its ground with it, at its exact edges (RenderNode.cutExactly), or null
  private var cutAt: android.graphics.RectF = null
  private[render] def cut(at: android.graphics.RectF): Unit = if (at != cutAt) {
    cutAt = at
    invalidate()
  }

  override def draw(canvas: android.graphics.Canvas): Unit =
    if (cutAt == null || past) super.draw(canvas)
    else {
      val saved = canvas.save()
      canvas.clipRect(cutAt)
      super.draw(canvas)
      canvas.restoreToCount(saved)
    }

  override def dispatchDraw(canvas: android.graphics.Canvas): Unit = if (past) drawPast(canvas) else {
    // a group drawing nothing of its own is not asked to `draw`, only this
    val saved = if (cutAt == null) -1 else canvas.save()
    if (cutAt != null) canvas.clipRect(cutAt)
    if (soft != null && soft.on) soft.draw(canvas) else super.dispatchDraw(canvas)
    // the root's tint, over everything drawn under it (Platform.tint)
    if (Host.tint != null && (this eq Host.root)) canvas.drawPaint(Host.tint)
    if (saved >= 0) canvas.restoreToCount(saved)
  }

  // what is inside changing means the blurred picture of it has to be taken again: Android 8 on says so here, and
  // draws only the child again unless the group asks to be drawn again too
  override def onDescendantInvalidated(child: View, target: View): Unit = {
    super.onDescendantInvalidated(child, target)
    if (soft != null && soft.on) {
      soft.changed()
      invalidate()
    }
  }

  // before Android 8 it is said here, on the way up, and every group on the way is drawn again anyway
  override def invalidateChildInParent(location: Array[Int], dirty: android.graphics.Rect): android.view.ViewParent = {
    if (soft != null && soft.on) soft.changed()
    super.invalidateChildInParent(location, dirty)
  }

  override def onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int): Unit = {
    super.onSizeChanged(w, h, oldw, oldh)
    if (soft != null) soft.changed()
  }

  private def spec(size: Int): Int =
    if (size >= 0) View.MeasureSpec.makeMeasureSpec(size, View.MeasureSpec.EXACTLY)
    else View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
}

object NodeGroup {
  /** How many views a group seen through looks through to say whether its drawing overlaps itself (`Overlap`), past
    * which it is taken to: a long answer's paragraphs and their lines are well inside it, and a whole screen faded is
    * drawn in a layer, as it always was. */
  val overlapBudget: Int = 512

  /** What `view` paints, or where it is, changed (its ground, a shadow, a blur, a child come or gone, moved or sized):
    * every group it is in that is seen through, itself too, records its drawing again, so it says again whether that
    * overlaps (`NodeGroup.hasOverlappingRendering`), which Android reads only as a group's drawing is recorded and
    * which a change inside it does not record again. A group drawn whole is left as it is, and looked at once it is seen
    * through. */
  def recheck(view: View): Unit = {
    var at: android.view.ViewParent = view match {
      case p: android.view.ViewParent => p
      case _ => view.getParent
    }
    while (at != null) {
      at match {
        case g: NodeGroup if g.getAlpha < 1f || g.fading => g.invalidate()
        case _ => ()
      }
      at = at.getParent
    }
  }

  /** Whether a scroll the way `along` goes (`NodeGroup.scrollsAlong`) that can still go `toward` (`NodeGroup.goes`)
    * lies inside `group` under the point `x`, `y` on the screen, where a finger went down: a list in a dialog's scroll,
    * a panel that scrolls in a list's row; or a page's web view whose page can still scroll `toward` (1 on, -1 back)
    * along it, or a field whose words can (`FieldView.scrolls`: a note or code to read in a page, a box of lines being
    * written in). A page that
    * scrolls keeps the drags along it while it has further to go that way, and one at its end, or
    * one that cannot scroll (a page sized to its box, `overflow: hidden`), leaves them to the scroll it is in: settled
    * as the drag is, so a drag that brings a page to its end stays the page's, and the next one past it is the scroll's.
    * What scrolls inside the page (a box of its own that overflows) is not seen from here, and a drag on it is the
    * scroll's. */
  private[render] def scrollUnder(group: ViewGroup, along: Int, x: Float, y: Float, toward: Int): Boolean =
    (0 until group.getChildCount).exists { i =>
      group.getChildAt(i) match {
        case page: android.webkit.WebView if page.getVisibility == View.VISIBLE && holds(page, x, y) =>
          toward != 0 && (if (along == 1) page.canScrollVertically(toward) else page.canScrollHorizontally(toward))
        // a field whose touches are its own (`FieldView.scrolls`: read-only, edited, or a box of lines that overflows)
        case field: FieldView if field.getVisibility == View.VISIBLE && holds(field, x, y) => field.scrolls(along, toward)
        case child: ViewGroup if child.getVisibility == View.VISIBLE && holds(child, x, y) =>
          (child match {
            case g: NodeGroup => g.scrollsAlong == along && g.takeDrag != null && g.goes(toward)
            case _ => false
          }) || scrollUnder(child, along, x, y, toward)
        case _ => false
      }
    }

  // where `view` shows on the screen, with every scale on the way to it (the root's, a web view's shrinking back) and
  // cut by what holds it: its own size times its own scale alone was the root's units read as the screen's pixels
  private[render] def holds(view: View, x: Float, y: Float): Boolean = {
    val shown = new android.graphics.Rect
    val window = Array(0, 0)
    view.getRootView.getLocationOnScreen(window)
    view.getGlobalVisibleRect(shown) && shown.contains(math.floor(x).toInt - window(0), math.floor(y).toInt - window(1))
  }
}

/** What the Activity hands the backend: itself, the render root, and how it was launched. */
object Host {
  var activity: Activity = null
  /** The User-Agent pictures are fetched with (Platform.identify); the platform's own when empty. */
  var agent: String = ""
  var root: NodeGroup = null
  /** The colours scaled over the whole root (`Platform.tint`), drawn last by it, or null where nothing is scaled. */
  var tint: Paint = null
  var freeze: Double = -1.0
  var viewportWidth: Double = -1.0
  var viewportHeight: Double = -1.0
  /** How much of the window the on-screen keyboard covers, in pixels from the bottom: what the app is laid out above
    * (`Platform.screenHeight`), as the web lays a page out in what the keyboard leaves (`interactive-widget`). */
  var keyboard: Int = 0
  /** Told as the keyboard comes, goes or changes height, and as the window changes size (`Platform.onResize`). */
  var keyboardMoved: List[() => Unit] = Nil
  /** The window has changed size (EveryUIActivity). */
  def resized(): Unit = keyboardMoved.foreach(f => f())

  /** What the window's status and navigation bars, a cutout and the screen's rounded corners leave of it, in pixels
    * from each edge (left, top, right, bottom): the safe area the app is laid out inside (`Platform.screenWidth`,
    * `screenHeight`), its root moved in by it, so nothing of it lies under a bar, the camera or a curve. None on a
    * television (its whole screen is the app's) or a pinned viewport. */
  var safe: (Int, Int, Int, Int) = (0, 0, 0, 0)

  /** The safe area from the window's insets, the app told where it changed. A rounded corner reaches in from the side
    * where the bars above and below leave less than its radius: by as much as its curve does at the bar's edge. */
  def safeFrom(insets: android.view.WindowInsets): Unit = {
    val found =
      if (Platform.remoteNavigation() || viewportWidth > 0.0) (0, 0, 0, 0)
      else if (android.os.Build.VERSION.SDK_INT >= 30) {
        val bars = insets.getInsets(android.view.WindowInsets.Type.systemBars() |
          android.view.WindowInsets.Type.displayCutout())
        var (left, right) = (bars.left, bars.right)
        if (android.os.Build.VERSION.SDK_INT >= 31) {
          import android.view.RoundedCorner.*
          def reach(position: Int, bar: Int): Int = Option(insets.getRoundedCorner(position)).map { corner =>
            val r = corner.getRadius.toDouble
            val dy = r - bar
            if (dy <= 0.0) 0 else math.ceil(r - math.sqrt(r * r - dy * dy)).toInt
          }.getOrElse(0)
          left = math.max(left, math.max(reach(POSITION_TOP_LEFT, bars.top), reach(POSITION_BOTTOM_LEFT, bars.bottom)))
          right = math.max(right, math.max(reach(POSITION_TOP_RIGHT, bars.top), reach(POSITION_BOTTOM_RIGHT, bars.bottom)))
        }
        (left, bars.top, right, bars.bottom)
      }
      else {
        // the window's bottom inset holds the keyboard too before Android 11, which is Host.keyboard's, not the bar's;
        // a cutout is Android 9's, read in no lambda, which would run its calls out of sight of the guard
        val cut = if (android.os.Build.VERSION.SDK_INT >= 28) insets.getDisplayCutout else null
        val (cutLeft, cutTop, cutRight, cutBottom) =
          if (android.os.Build.VERSION.SDK_INT >= 28 && cut != null)
            (cut.getSafeInsetLeft, cut.getSafeInsetTop, cut.getSafeInsetRight, cut.getSafeInsetBottom)
          else (0, 0, 0, 0)
        (math.max(insets.getSystemWindowInsetLeft, cutLeft), math.max(insets.getSystemWindowInsetTop, cutTop),
          math.max(insets.getSystemWindowInsetRight, cutRight),
          math.max(math.min(insets.getSystemWindowInsetBottom, insets.getStableInsetBottom), cutBottom))
      }
    if (found != safe) {
      safe = found
      if (root != null) {
        root.setTranslationX(safe._1.toFloat)
        root.setTranslationY(safe._2.toFloat)
        root.edgesMoved()
      }
      keyboardMoved.foreach(f => f())
    }
  }

  /** Whether the app has the whole window, no bars over it: a television's (EveryUIActivity says so as it opens). */
  var wholeWindow: Boolean = false
  /** Whether the app's root covers the window: not a phone's or a tablet's, laid out inside its bars with the window's
    * own ground behind them (`paintEdges`), nor a pinned viewport's, with the window round it. */
  def coversWindow: Boolean = wholeWindow && viewportWidth <= 0.0

  // whether the edges follow the theme yet
  private var paintingEdges = false
  /** What covers the screen the app is laid out in, a dialog's sheet (`Platform.setEdges`), as `#rrggbb`: the edges
    * painted in it rather than the theme's background, "" for none. */
  var edges: String = ""
  /** The window's ground behind the bars and round the safe area in the theme's background (or what covers the app's
    * screen, `edges`), and the bars' icons dark on a light one, light on a dark one, followed as the palette changes.
    * A picture behind the screens is drawn over it, but for a dialog's (`NodeGroup.drawPast`). */
  def paintEdges(): Unit = if (activity != null) {
    if (!paintingEdges) {
      paintingEdges = true
      everyui.theme.Theme.palette.attach(_ => paintEdges())
    }
    val window = activity.getWindow
    val ground = if (edges.nonEmpty) everyui.Color.fromHex(edges) else everyui.theme.Theme.background()
    window.getDecorView.setBackgroundColor(android.graphics.Color.parseColor(ground.toHex))
    val light =
      if (edges.isEmpty) everyui.theme.Theme.colorScheme() == "light"
      else ground.red * 0.2126 + ground.green * 0.7152 + ground.blue * 0.0722 > 0.5
    if (android.os.Build.VERSION.SDK_INT >= 30) Option(window.getInsetsController).foreach { bars =>
      val both = android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS |
        android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
      bars.setSystemBarsAppearance(if (light) both else 0, both)
    }
    else if (android.os.Build.VERSION.SDK_INT >= 23) {
      val decor = window.getDecorView
      val flag = android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
      decor.setSystemUiVisibility(if (light) decor.getSystemUiVisibility | flag else decor.getSystemUiVisibility & ~flag)
    }
  }

  /** The keyboard's height from the window's insets, the app told where it changed. */
  def keyboardInset(pixels: Int): Unit = if (pixels != keyboard) {
    keyboard = pixels
    keyboardMoved.foreach(f => f())
  }

  // the application's, not the activity's: the same file, and there with no activity (a home-screen widget's receiver)
  lazy val settings: android.content.SharedPreferences =
    everyui.activity.ServiceRuntime.context.getSharedPreferences("everyui", Context.MODE_PRIVATE)

  /** The key hook (Platform.onKey), fed by the activity. */
  var key: (String, Boolean) => Boolean = null
  /** The modifiers held with the key the activity is reporting (`Platform.modifiers`). */
  var modifiers: everyui.event.Modifiers = everyui.event.Modifiers(false, false, false, false)
  /** What Alt makes of the key the activity is reporting (`optionOf`). */
  var option: everyui.event.OptionKey = everyui.event.OptionKey.none
  /** The button of the pointer event being reported (`Platform.pointerButton`). */
  var pointerButton: Int = 0
  /** Whether the pointer event being reported is a touch on the screen (`Platform.pointerFinger`). */
  var pointerFinger: Boolean = false
  /** The embed the key the activity is reporting is meant for (`Platform.keyEmbed`). */
  var embedded: String = ""
  /** Whether the key the activity is reporting is one held down repeating (`Platform.keyRepeat`). */
  var repeat: Boolean = false
  /** Whether the app reads right to left (`Platform.setDirection`), and the text nodes that follow it. A text node is
    * made on whatever thread makes it (a row built on a worker, `Hop`), so the set is locked: two threads adding at once
    * broke its table, and the next walk over it went round it for good, the main thread with it. */
  var rtl: Boolean = false
  val aligned: java.util.Set[RenderNode] = java.util.Collections.synchronizedSet(
    java.util.Collections.newSetFromMap(new java.util.WeakHashMap[RenderNode, java.lang.Boolean]()))

  /** An Android key by the web's name: the remote's keys by their names, anything typed by its character. */
  def keyName(e: KeyEvent): String = {
    val code = e.getKeyCode
    if (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_NUMPAD_ENTER) "Enter"
    else if (code == KeyEvent.KEYCODE_BACK) "Back"
    // a mouse's forward button (a keyboard's Forward key), as a browser names it
    else if (code == KeyEvent.KEYCODE_FORWARD) "BrowserForward"
    else if (code == KeyEvent.KEYCODE_ESCAPE) "Escape"
    else if (code == KeyEvent.KEYCODE_DEL) "Backspace"
    else if (code == KeyEvent.KEYCODE_FORWARD_DEL) "Delete"
    else if (code == KeyEvent.KEYCODE_DPAD_UP) "ArrowUp"
    else if (code == KeyEvent.KEYCODE_DPAD_DOWN) "ArrowDown"
    else if (code == KeyEvent.KEYCODE_DPAD_LEFT) "ArrowLeft"
    else if (code == KeyEvent.KEYCODE_DPAD_RIGHT) "ArrowRight"
    // a remote's transport keys: a television's own play/pause button, and the ones a media remote adds
    else if (code == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) "MediaPlayPause"
    else if (code == KeyEvent.KEYCODE_MEDIA_PLAY) "MediaPlay"
    else if (code == KeyEvent.KEYCODE_MEDIA_PAUSE) "MediaPause"
    else if (code == KeyEvent.KEYCODE_MEDIA_STOP) "MediaStop"
    else if (code == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD) "MediaFastForward"
    else if (code == KeyEvent.KEYCODE_MEDIA_REWIND) "MediaRewind"
    else if (code == KeyEvent.KEYCODE_MEDIA_NEXT) "MediaTrackNext"
    else if (code == KeyEvent.KEYCODE_MEDIA_PREVIOUS) "MediaTrackPrevious"
    // the modifiers on their own, as the web names them (a double-tap is one pressed twice)
    else if (code == KeyEvent.KEYCODE_CTRL_LEFT || code == KeyEvent.KEYCODE_CTRL_RIGHT) "Control"
    else if (code == KeyEvent.KEYCODE_SHIFT_LEFT || code == KeyEvent.KEYCODE_SHIFT_RIGHT) "Shift"
    else if (code == KeyEvent.KEYCODE_ALT_LEFT || code == KeyEvent.KEYCODE_ALT_RIGHT) "Alt"
    else if (code == KeyEvent.KEYCODE_META_LEFT || code == KeyEvent.KEYCODE_META_RIGHT) "Meta"
    else if (e.getUnicodeChar > 0) e.getUnicodeChar.toChar.toString
    else KeyEvent.keyCodeToString(code)
  }

  /** What Alt makes of a letter or a digit (`Platform.optionKey`), by the keyboard's own map: most keys type nothing with
    * it (and go by no character then: "KEYCODE_T"), a few another character ("ç") or an accent waiting for its letter. */
  def optionOf(e: KeyEvent): everyui.event.OptionKey =
    if (!e.isAltPressed || e.isCtrlPressed || e.isMetaPressed) everyui.event.OptionKey.none
    else {
      val code = e.getKeyCode
      val bare = e.getUnicodeChar(0)
      val plain =
        if (code >= KeyEvent.KEYCODE_0 && code <= KeyEvent.KEYCODE_9) (code - KeyEvent.KEYCODE_0).toString
        else if (bare > 0 && Character.isLetter(bare)) bare.toChar.toLower.toString
        else ""
      val typed = e.getUnicodeChar
      if (plain.isEmpty) everyui.event.OptionKey.none
      else if ((typed & android.view.KeyCharacterMap.COMBINING_ACCENT) != 0)
        everyui.event.OptionKey(plain, everyui.event.OptionKey.Dead)
      else if (typed == 0 || typed.toChar.toLower.toString == plain) everyui.event.OptionKey(plain, "")
      else everyui.event.OptionKey(plain, typed.toChar.toString)
    }

  private val typefaces = mutable.Map.empty[String, Typeface]
  /** The pictures decoded so far, the ones wanted longest ago first. */
  private val bitmaps = mutable.LinkedHashMap.empty[String, Bitmap]
  private var bitmapBytes = 0L

  /** How much of the device's memory the pictures may hold between them. A television goes through hundreds of them
    * (a screen of rails is a hundred at once), and keeping every one for the life of the app was most of what it
    * took. What a view is drawing stays whole: letting a picture go here only drops this hold on it. */
  private lazy val bitmapBudget: Long = {
    val manager = activity.getSystemService(Context.ACTIVITY_SERVICE).asInstanceOf[android.app.ActivityManager]
    val memory = new android.app.ActivityManager.MemoryInfo
    manager.getMemoryInfo(memory)
    math.max(32L * 1024L * 1024L, math.min(64L * 1024L * 1024L, memory.totalMem / 32L))
  }

    def typeface(face: Face): Typeface =
    typefaces.getOrElseUpdate(face.file, Typeface.createFromAsset(activity.getAssets, "fonts/" + face.file))

  /** An APK asset, decoded at its own pixel size (assets are never density-scaled). */
  def bitmap(uri: String): Bitmap = held(uri).getOrElse {
    val in = activity.getAssets.open(uri)
    val decoded = try BitmapFactory.decodeStream(in) finally in.close()
    keep(uri, decoded)
    decoded
  }

  /** The picture at `uri`, now the most recently wanted. */
  private def held(uri: String): Option[Bitmap] = bitmaps.remove(uri).map { b =>
    bitmaps.put(uri, b)
    b
  }

  /** The picture at `uri` no longer kept: its source is gone (`FileAccess.release`), so none will ask for it again. */
  def forgetBitmap(uri: String): Unit = {
    val at = address(uri)
    letBitmapGo(at)
    sampledAt.remove(at)
    svgs.remove(at)
    ()
  }

  /** The bytes of each picture that moves and that Android can play, by its first frame, kept while anything holds that
    * (the pictures kept here, a view drawing it): what a view plays it from (`MovingPlayer`). Written on the loading
    * threads. */
  private val movings = java.util.Collections.synchronizedMap(new java.util.WeakHashMap[Bitmap, Array[Byte]]())

  /** The bytes to play the picture whose first frame is `b` from; None for a still one. */
  def movingBytes(b: Bitmap): Option[Array[Byte]] = Option(movings.get(b))

  // what keeping `b` takes: its pixels, and its file's bytes where it moves
  private def costOf(b: Bitmap): Long =
    b.getAllocationByteCount.toLong + movingBytes(b).map(_.length.toLong).getOrElse(0L)

  // the picture kept under `at` (as `address` has it) no longer
  private def letBitmapGo(at: String): Unit = bitmaps.remove(at).foreach(b => bitmapBytes -= costOf(b))

  /** What this backend keeps that can be had again let go, as memory is short (`MemoryTrim`): the pictures decoded
    * (each view drawing one keeps its own, and the next to ask decodes it again), the notices' pictures and the
    * widgets'. On the main thread. */
  def dropCaches(level: everyui.MemoryPressure): Unit = {
    bitmaps.clear()
    bitmapBytes = 0L
    NoticePicture.forget()
    WidgetViews.forget()
  }

  /** Each picture decoded smaller than its own size (`PictureSample`), by address: its own width and height, and the
    * power of two it was decoded at a fraction of. Written on the loading threads. */
  private val sampledAt = new java.util.concurrent.ConcurrentHashMap[String, (Int, Int, Int)]()

  /** The longest side a picture is decoded at where nothing says how large it is shown (`PictureSample.side`). */
  private def pictureSide: Int = {
    val metrics = android.content.res.Resources.getSystem.getDisplayMetrics
    PictureSample.side(metrics.widthPixels, metrics.heightPixels)
  }

  /** Whether `b`, held for `uri`, will do for a view `wide` by `high` pixels (0 where not known): any whole picture
    * will, and one decoded smaller unless the view would have it decoded larger. */
  private def fits(uri: String, b: Bitmap, wide: Int, high: Int): Boolean = {
    val sampled = sampledAt.get(uri)
    sampled == null || wide <= 0 || high <= 0 || (b.getWidth >= wide && b.getHeight >= high) ||
      PictureSample.of(sampled._1, sampled._2, wide, high, pictureSide) >= sampled._3
  }

  /** Keep `b` under `uri`, letting the longest-unwanted go until the rest fit the budget. */
  private def keep(uri: String, b: Bitmap): Unit = if (b != null && !bitmaps.contains(uri)) {
    bitmaps.put(uri, b)
    bitmapBytes += costOf(b)
    // less of it kept on a slower device (`everyui.perf.Quality`)
    val budget = (bitmapBudget.toDouble * everyui.perf.Quality.cache).toLong
    while (bitmapBytes > budget && bitmaps.size > 1) {
      // a downloaded picture goes before one of the APK's own: those are decoded again whenever they are wanted, the
      // smaller ones on the thread that draws, and a theme's backdrop let go under a rail of posters was decoded again
      // each time Home was walked
      val oldest = bitmaps.find(b => RenderNode.fetched(b._1)).getOrElse(bitmaps.head)
      bitmaps.remove(oldest._1)
      bitmapBytes -= costOf(oldest._2)
    }
  }

  /** A few threads fetch and decode every image between them, and never every core: a screen of artwork (a TV's rails:
    * a hundred posters at once) started a thread apiece, and the interface had nothing left to draw with. */
  private lazy val loaders: java.util.concurrent.ExecutorService =
    java.util.concurrent.Executors.newFixedThreadPool(math.max(2, Runtime.getRuntime.availableProcessors - 1), r => {
      val thread = new Thread(r, "everyui-images")
      thread.setDaemon(true)
      thread.setPriority(Thread.MIN_PRIORITY)
      thread
    })

  /** The one thread that does [[Platform.offThread]]'s work, at a background priority, so what it does never takes
    * the time the interface draws with. */
  lazy val work: java.util.concurrent.ExecutorService =
    java.util.concurrent.Executors.newSingleThreadExecutor(r => {
      val thread = new Thread(() => {
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND)
        r.run()
      }, "everyui-work")
      thread.setDaemon(true)
      thread
    })

  /** What is on its way, and everyone waiting on it. */
  private val pending = mutable.Map.empty[String, List[Bitmap => Unit]]

  /** The addresses whose latest download was answered that the picture is not there (a 404 or a 410, no such file),
    * each until it is downloaded again. Written on the loading threads. */
  private val missingAt: java.util.Set[String] =
    java.util.Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap[String, java.lang.Boolean]())

  /** Whether the latest download of the picture asked for as `asked` was answered that it is not there. */
  def notThere(asked: String): Boolean = missingAt.contains(address(asked))

  /** The HTTP status each address's latest download was refused with, until it is downloaded again. Written on the
    * loading threads. */
  private val refusedAt = new java.util.concurrent.ConcurrentHashMap[String, java.lang.Integer]()

  /** The HTTP status the latest download of the picture asked for as `asked` was refused with, where it was. */
  def refusal(asked: String): Option[Int] = Option(refusedAt.get(address(asked))).map(_.intValue)

  /** Why each address on a pinned origin (`Network.origins`) was last refused, until it is asked for again. Written on
    * the loading threads. */
  private val reasonAt = new java.util.concurrent.ConcurrentHashMap[String, everyui.network.OriginRefusal]()

  /** Why the latest download of the picture asked for as `asked`, on a pinned origin, was refused. */
  def reason(asked: String): Option[everyui.network.OriginRefusal] = Option(reasonAt.get(address(asked)))

  // the picture at `uri` and its type where it is on a pinned origin, from that origin's own client; None where it is not
  private def pinnedPicture(uri: String): Option[(Array[Byte], String)] = {
    missingAt.remove(uri)
    refusedAt.remove(uri)
    reasonAt.remove(uri)
    try everyui.network.PinnedFetch.good(uri, if (agent.nonEmpty) List("User-Agent" -> agent) else Nil).map { answer =>
      try (bytesOf(answer.body().byteStream()), Option(answer.header("Content-Type")).getOrElse(""))
      finally answer.close()
    }
    catch {
      case e: everyui.network.PinnedFailure =>
        reasonAt.put(uri, e.refusal)
        e.refusal match {
          case everyui.network.OriginRefusal.RefusedStatus(status) =>
            if (status >= 400) refusedAt.put(uri, status)
            if (status == 404 || status == 410) missingAt.add(uri)
          case _ => ()
        }
        throw e
    }
  }

  /** A bitmap by URI, then `done` on the main thread: at once from the cache or, for a small one, the APK; after a
    * download, or the decoding of a large one of the APK's own, on one of the loading threads (`null` if it cannot be
    * had). A site-absolute path is the APK's asset, or the app's server's where the APK holds none (`address`). */
  def bitmapThen(asked: String)(done: Bitmap => Unit): Unit = loaded(address(asked), 0, 0, done)

  /** As `bitmapThen`, for a view that draws it `wide` by `high` screen pixels (0 where not known yet): a picture larger
    * than that is decoded at a fraction of its size that is still no smaller (`PictureSample`), and one held smaller
    * than the view needs is decoded again. Where nothing says how large it is shown, a picture is decoded no larger
    * than twice the screen's longer side. */
  def bitmapFor(asked: String, wide: Int, high: Int)(done: Bitmap => Unit): Unit = loaded(address(asked), wide, high, done)

  /** Where `uri` is read from: a site-absolute path (`/api/portrait/3`) from the app's server (`Platform.origin`) where
    * the APK holds no asset there and there is a server to ask, else the asset; anything else as it is. */
  def address(uri: String): String =
    if (!uri.startsWith("/") || uri.startsWith("//")) uri
    else {
      // a packaged file by its path alone: a query (`?v=3`) is the server's to read
      val packaged = uri.stripPrefix("/").takeWhile(c => c != '?' && c != '#')
      val origin = Platform.origin()
      if (origin.isEmpty || packagedHere(packaged)) packaged else origin.stripSuffix("/") + uri
    }

  // whether the APK holds the asset at `path`, asked once each
  private def packagedHere(path: String): Boolean = packaged.getOrElseUpdate(path,
    try {
      activity.getAssets.open(path).close()
      true
    }
    catch { case _: java.io.IOException => false })
  private val packaged = mutable.Map.empty[String, Boolean]

  // the file at `uri` and its type, from the network or the device. On a loading thread
  private def downloaded(uri: String): (Array[Byte], String) = {
    val connection = new java.net.URL(uri).openConnection()
    if (agent.nonEmpty) connection.setRequestProperty("User-Agent", agent)
    // a network gone away leaves a read waiting for ever otherwise, and the loading threads with it: no
    // picture loads again until the app is restarted
    connection.setConnectTimeout(10000)
    connection.setReadTimeout(20000)
    missingAt.remove(uri)
    refusedAt.remove(uri)
    val in = try connection.getInputStream catch {
      case e: java.io.IOException =>
        // one the server says is not there (404, 410), or no such file, is said to be (`notThere`): Android's
        // connection throws a FileNotFoundException for every status from 400, so the status itself is read
        val gone = connection match {
          case http: java.net.HttpURLConnection =>
            val status = try http.getResponseCode catch { case _: java.io.IOException => -1 }
            if (status >= 400) refusedAt.put(uri, status)
            status == 404 || status == 410
          case _ => e.isInstanceOf[java.io.FileNotFoundException]
        }
        if (gone) missingAt.add(uri)
        throw e
    }
    // its bytes as they came, read again for the picture's size and then for the picture (`decode`)
    val bytes = try bytesOf(in) finally in.close()
    (bytes, Option(connection.getContentType).getOrElse(""))
  }

  private def loaded(uri: String, wide: Int, high: Int, done: Bitmap => Unit): Unit =
    held(uri).filter(b => fits(uri, b, wide, high)) match {
      case Some(b) => done(b)
      case None if uri.startsWith("http") || uri.startsWith("file:") =>
        elsewhere(uri, done) {
          val (bytes, kind) = pinnedPicture(uri).getOrElse(downloaded(uri))
          // below Full (`everyui.perf.Quality`) a picture with no transparency (a poster, a photo) is decoded in 16 bits
          // a pixel, half the memory and half the texture to upload; one with transparency is decoded as it is all the same
          val options = new BitmapFactory.Options()
          if (everyui.perf.Quality.compactPixels) options.inPreferredConfig = Bitmap.Config.RGB_565
          decode(uri, () => new java.io.ByteArrayInputStream(bytes), kind, options, wide, high, pictureSide, bytes)
        }
      // a picture written into its address (`data:image/svg+xml;base64,…`, `data:image/png;…`)
      case None if uri.startsWith("data:") =>
        elsewhere(uri, done) {
          everyui.image.DataAddress(uri).map { case (kind, bytes) =>
            decode(uri, () => new java.io.ByteArrayInputStream(bytes), kind, new BitmapFactory.Options(), wide, high,
              pictureSide, bytes)
          }.orNull
        }
      // a picture held in memory (`Files.source`): nothing kept of one released as it was decoded
      case None if everyui.file.HeldBytes.is(uri) =>
        elsewhere(uri, b => {
          if (everyui.file.HeldBytes(uri).isEmpty) forgetBitmap(uri)
          done(b)
        }) {
          everyui.file.HeldBytes(uri).map { case (kind, bytes) =>
            decode(uri, () => new java.io.ByteArrayInputStream(bytes), kind, new BitmapFactory.Options(), wide, high,
              pictureSide, bytes)
          }.orNull
        }
      // a document the person chose (FileAccess): a photo's full size is far more than a preview needs, so it is decoded
      // scaled down by halves to no more than twice `previewSide`
      case None if uri.startsWith("content:") =>
        elsewhere(uri, done) {
          val address = android.net.Uri.parse(uri)
          val resolver = activity.getContentResolver
          val kind = Option(resolver.getType(address)).getOrElse("")
          decode(uri, () => resolver.openInputStream(address), kind, new BitmapFactory.Options(), wide, high,
            previewSide * 2)
        }
      // one the APK does not hold measures 0 and is read on a loading thread, where its failure is a picture missing
      // rather than an exception out of whatever asked (an activity starting); so does an SVG, which has no pixels to
      // count until it is drawn
      case None if pixels(uri) > 0L && pixels(uri) <= decodedHere => done(bitmap(uri))
      case None =>
        elsewhere(uri, done) {
          decode(uri, () => activity.getAssets.open(uri), "", new BitmapFactory.Options(), wide, high, pictureSide)
        }
    }

  /** The SVGs drawn so far, by address: each drawn again larger for a view that shows it larger than it was
    * (`sharper`). Written on the loading threads. */
  private val svgs = new java.util.concurrent.ConcurrentHashMap[String, everyui.draw.VectorArt]()

  /** The picture `open` reads decoded: an SVG (by its address, the type it came as, or its first bytes) read as
    * VectorArt and drawn (`svgBitmap`), anything else by BitmapFactory with `options`, its size read first and the
    * picture decoded at a fraction of it (`PictureSample`: no smaller than a view `wide` by `high` pixels needs, no
    * longer than `side`); null where neither makes a picture of it, as BitmapFactory says nothing of why. `open` gives
    * the bytes from their start each time it is called, and `all` is every one of them where they are at hand. Those of
    * a picture that moves are kept with it (`movings`). On a loading thread. */
  private def decode(uri: String, open: () => java.io.InputStream, kind: String, options: BitmapFactory.Options,
                     wide: Int, high: Int, side: Int, all: Array[Byte] = null): Bitmap = {
    val in = new java.io.BufferedInputStream(open(), 64 * 1024)
    try {
      in.mark(everyui.image.SvgImage.sniffedBytes * 2)
      val head = headOf(in)
      in.reset()
      if (everyui.image.SvgImage.named(uri, kind) ||
        everyui.image.SvgImage.sniffed(everyui.image.DataAddress.text(head)))
        svgBitmap(uri, bytesOf(in))
      else {
        val bounds = new BitmapFactory.Options()
        bounds.inJustDecodeBounds = true
        BitmapFactory.decodeStream(in, null, bounds)
        val b = sampled(uri, open, options, bounds.outWidth, bounds.outHeight, PictureSample.of(bounds.outWidth,
          bounds.outHeight, wide, high, side))
        if (b != null) moves(uri, head, bounds.outWidth, bounds.outHeight)(if (all != null) all else allOf(open()))
          .foreach(bytes => movings.put(b, bytes))
        b
      }
    }
    finally in.close()
  }

  private def allOf(in: java.io.InputStream): Array[Byte] = try bytesOf(in) finally in.close()

  /** The bytes to play the picture at `uri` from, `w` by `h` pixels, which starts with `head`, where it moves and this
    * Android plays it (from 9; `MovingBytes`, `MovingSize`): `all` of them are read only where its first ones say it
    * may. One whose bytes cannot be had, or held, is drawn still. */
  private def moves(uri: String, head: Array[Byte], w: Int, h: Int)(all: => Array[Byte]): Option[Array[Byte]] =
    if (android.os.Build.VERSION.SDK_INT < 28 || !MovingBytes.mayMove(head) ||
      !MovingSize.plays(MovingBytes.isGif(head), w, h)) None
    else
      try {
        val bytes = all
        if (everyui.image.MovingPicture.moves(bytes)) Some(MovingBytes.paced(bytes)) else None
      }
      catch {
        case e: java.io.IOException => still(uri, e)
        case e: OutOfMemoryError => still(uri, e)
      }

  // a picture that moves, or may, drawn still, and why
  private def still(uri: String, why: Throwable): Option[Array[Byte]] = {
    Platform.log("images: " + everyui.log.LoggedAddress(uri) + " is drawn still (" + why.getClass.getSimpleName + ")")
    None
  }

  /** The moving picture `bytes`, asked for as `asked`, made ready to play in one view that draws it `wide` by `high`
    * screen pixels (0 where not known), on a loading thread; then `done` on the main one, with null where it cannot
    * be. */
  def moving(asked: String, bytes: Array[Byte], wide: Int, high: Int)(done: MovingDrawable => Unit): Unit =
    if (android.os.Build.VERSION.SDK_INT >= 28) loaders.execute(() => {
      val made =
        try MovingDecoder(bytes, wide, high)
        catch {
          case e: Exception =>
            still(asked, e)
            null
          case e: OutOfMemoryError =>
            still(asked, e)
            null
        }
      activity.runOnUiThread(() => done(made))
    })
    else done(null)

  /** The picture `open` reads, `w` by `h` pixels, decoded at 1/`sample` of its size, and its size remembered where
    * that is less than its own (`natural`). Memory running out as it is decoded is a critical pressure
    * (`shortOfMemory`: every cache of EveryUI's let go, and the app told) and the picture tried once more at half that;
    * running out again, the OutOfMemoryError goes on to `elsewhere`, which has the picture fail. */
  private def sampled(uri: String, open: () => java.io.InputStream, options: BitmapFactory.Options, w: Int, h: Int,
                      sample: Int): Bitmap = {
    def at(s: Int): Bitmap = {
      options.inSampleSize = s
      val in = new java.io.BufferedInputStream(open(), 64 * 1024)
      try BitmapFactory.decodeStream(in, null, options) finally in.close()
    }
    var used = sample
    val b =
      try at(sample)
      catch {
        case _: OutOfMemoryError =>
          Platform.log("images: out of memory decoding " + everyui.log.LoggedAddress(uri) + " (" + w.toString + "x" +
            h.toString + " at 1/" + sample.toString + "): EveryUI's caches let go, and tried at 1/" +
            (sample * 2).toString)
          shortOfMemory()
          used = sample * 2
          at(used)
      }
    if (b != null && used > 1) sampledAt.put(uri, (w, h, used)) else sampledAt.remove(uri)
    b
  }

  /** Memory gone short decoding on a loading thread: a critical pressure said on the main thread (`MemoryTrim`: every
    * cache of EveryUI's let go, this backend's pictures among them, and the app told), waited for, a moment at most,
    * before the picture is tried again smaller. */
  private def shortOfMemory(): Unit = {
    val told = new java.util.concurrent.CountDownLatch(1)
    new android.os.Handler(android.os.Looper.getMainLooper).post(() => try MemoryTrim.low() finally told.countDown())
    told.await(2L, java.util.concurrent.TimeUnit.SECONDS)
    ()
  }

  // the first bytes of `in`, enough to tell an SVG by (`SvgImage.sniffed`), or a picture that moves (`MovingBytes`)
  private def headOf(in: java.io.InputStream): Array[Byte] = {
    val head = new Array[Byte](everyui.image.SvgImage.sniffedBytes)
    var n = 0
    var read = 0
    while (n < head.length && read >= 0) {
      read = in.read(head, n, head.length - n)
      if (read > 0) n += read
    }
    head.take(n)
  }

  // the rest of `in` (an InputStream's own readAllBytes is Android 13's)
  private[render] def bytesOf(in: java.io.InputStream): Array[Byte] = {
    val out = new java.io.ByteArrayOutputStream()
    val buffer = new Array[Byte](16 * 1024)
    var read = in.read(buffer)
    while (read >= 0) {
      out.write(buffer, 0, read)
      read = in.read(buffer)
    }
    out.toByteArray
  }

  // all of `file`, and `bytes` as all of it: java.nio.file is Android 8's
  private[render] def fileBytes(file: java.io.File): Array[Byte] = {
    val in = new java.io.FileInputStream(file)
    try bytesOf(in) finally in.close()
  }
  private[render] def writeFile(file: java.io.File, bytes: Array[Byte]): Unit = {
    val out = new java.io.FileOutputStream(file)
    try out.write(bytes) finally out.close()
  }

  // the SVG `bytes` at `uri` drawn at its own size times the screen's density, and kept for drawing again; null where
  // it holds none
  private def svgBitmap(uri: String, bytes: Array[Byte]): Bitmap =
    everyui.image.SvgImage.art(everyui.image.DataAddress.text(bytes)) match {
      case Some(art) =>
        svgs.put(uri, art)
        val (nw, nh) = art.natural
        val (w, h) = everyui.image.SvgImage.pixels(art, nw * scale, nh * scale)
        svgBitmap(art, w, h)
      case None => null
    }

  /** `art` drawn in its own colours into a bitmap `w` by `h` pixels, clear where it draws nothing, with Android's
    * Canvas and Path (`AndroidArtPen`). On any thread. */
  def svgBitmap(art: everyui.draw.VectorArt, w: Int, h: Int): Bitmap = {
    val b = Bitmap.createBitmap(math.max(1, w), math.max(1, h), Bitmap.Config.ARGB_8888)
    art.paint(new AndroidArtPen(new android.graphics.Canvas(b)), b.getWidth.toDouble, b.getHeight.toDouble)
    b
  }

  /** The size of the picture asked for at `asked` as the app lays it out: an SVG's own (`VectorArt.natural`),
    * anything else its pixels, its own where it was decoded smaller (`sampledAt`). */
  def natural(asked: String, b: Bitmap): (Double, Double) = {
    val at = address(asked)
    Option(svgs.get(at)).map(_.natural).getOrElse {
      val sampled = sampledAt.get(at)
      if (sampled != null && b.getWidth < sampled._1) (sampled._1.toDouble, sampled._2.toDouble)
      else (b.getWidth.toDouble, b.getHeight.toDouble)
    }
  }

  /** The SVG asked for at `asked` drawn at least as large as a view `wide` by `high` (in layout units) shows it on
    * the screen: the one held where it is large enough, else drawn again and held in its place. None where it is no
    * SVG drawn. On the main thread. */
  def sharper(asked: String, wide: Double, high: Double): Option[Bitmap] = {
    val uri = address(asked)
    Option(svgs.get(uri)).map { art =>
      val (w, h) = everyui.image.SvgImage.pixels(art, math.max(0.0, wide) * scale, math.max(0.0, high) * scale)
      held(uri) match {
        case Some(b) if b.getWidth >= w && b.getHeight >= h => b
        case _ =>
          val b = svgBitmap(art, w, h)
          letBitmapGo(uri)
          keep(uri, b)
          b
      }
    }
  }

  /** `load` on one of the loading threads, then everyone waiting on `uri` on the main thread: one load per address,
    * however many ask for it, since a rail shows the same artwork more than once, and each picture asks twice over
    * (its natural size, then its pixels). A load that came to nothing without an exception had something that was no
    * picture (`SvgImage.undecoded`), and an SVG drawn without some of it says so; each logged once. Memory running out
    * as it loads (`sampled` having let EveryUI's caches go and tried smaller once already) is the picture failing, told
    * through `everyui.error.Errors` on the main thread, never the end of the process. A picture loaded again larger
    * for a view (`bitmapFor`) takes the place of the one held. */
  private def elsewhere(uri: String, done: Bitmap => Unit)(load: => Bitmap): Unit = pending.get(uri) match {
    case Some(waiting) => pending(uri) = done :: waiting
    case None =>
      pending(uri) = List(done)
      loaders.execute(() => {
        var thrown = false
        var outOfMemory: Throwable = null
        val b =
          try load
          catch {
            case t: Exception =>
              Platform.logError("Loading " + everyui.log.LoggedAddress(uri), unaddressed(t, uri, 8))
              thrown = true
              null
            case t: OutOfMemoryError =>
              outOfMemory = unaddressed(t, uri, 0)
              thrown = true
              null
          }
        activity.runOnUiThread(() => {
          if (outOfMemory != null) everyui.error.Errors.report("Loading " + everyui.log.LoggedAddress(uri), outOfMemory)
          if (b == null && !thrown) everyui.image.SvgImage.undecoded(uri)
          Option(svgs.get(uri)).foreach(art => everyui.image.SvgImage.drawn(uri, art))
          if (b != null) letBitmapGo(uri)
          keep(uri, b)
          pending.remove(uri).getOrElse(Nil).reverse.foreach(_(b))
        })
      })
  }

  // `t` with `uri` in its words (and its causes', `depth` of them) as a log shows the address (`LoggedAddress`), its
  // stack as it was: a failed connection names the address it was asked for, a signed one's signature with it
  private def unaddressed(t: Throwable, uri: String, depth: Int): Throwable = {
    val said = Option(t.getMessage).map(_.replace(uri, everyui.log.LoggedAddress(uri)))
    val copy = new Exception(t.getClass.getName + said.map(": " + _).getOrElse(""))
    copy.setStackTrace(t.getStackTrace)
    Option(t.getCause).filter(c => depth > 0 && (c ne t)).foreach(c => copy.initCause(unaddressed(c, uri, depth - 1)))
    copy
  }

  /** The most pixels one of the APK's own pictures may have and still be decoded on the thread that asked for it: an
    * icon, a mark or a weather glyph is, so it is drawn along with whatever asked for it. A picture the size of the
    * screen (a theme's backdrop, 1920 by 1080) is decoded on a loading thread as a download is: decoding it on the
    * thread that draws held a television's frame for 40ms, and what shows one keeps what it had until it has come. */
  private val decodedHere: Long = 1000L * 1000L
  /** The side a chosen document's picture is shown at, at most (a preview beside its name). */
  private val previewSide: Int = 256

  /** Each asset's size in pixels, read once from its header: 0 for one BitmapFactory cannot read (an SVG), and for one
    * that moves, so that it too is read on a loading thread, which keeps its bytes. */
  private val assetPixels = mutable.Map.empty[String, Long]

  private def pixels(uri: String): Long = assetPixels.getOrElseUpdate(uri,
    try {
      val in = activity.getAssets.open(uri)
      try {
        val bounds = new BitmapFactory.Options
        bounds.inJustDecodeBounds = true
        BitmapFactory.decodeStream(in, null, bounds)
        if ((bounds.outMimeType == "image/gif" || bounds.outMimeType == "image/webp") && assetMoves(uri, bounds)) 0L
        else math.max(0, bounds.outWidth).toLong * math.max(0, bounds.outHeight).toLong
      } finally in.close()
    } catch { case _: java.io.IOException => 0L })

  private def assetMoves(uri: String, bounds: BitmapFactory.Options): Boolean = {
    val in = activity.getAssets.open(uri)
    val head = try headOf(in) finally in.close()
    moves(uri, head, bounds.outWidth, bounds.outHeight)(allOf(activity.getAssets.open(uri))).nonEmpty
  }

  /** Layout units to screen pixels: the display's density, so a TV or a phone is laid out in the same units its own
    * apps are (1 on a launch that pins a viewport, whose frame is compared pixel for pixel), times the size the app is
    * drawn at (everyui.theme.UiScale). */
  var scale: Double = 1.0
  /** The display's density, or 1 on a launch that pins a viewport: `scale` before the size the app is drawn at. */
  var density: Double = 1.0
  /** `scale` as the touch or the pointer's move being heard began (the activity takes it), so one that changes the size
    * the app is drawn at as it is heard is the same place to every view it reaches. */
  var touchScale: Double = 1.0

  /** The render root scaled from its top left by `density` times the size the app is drawn at, and what is drawn at
    * the screen's own pixels under it (an embed's web view, a page's, a video's surface) shrunk back by as much again. */
  def scaleRoot(): Unit = if (root != null) {
    scale = density * everyui.theme.UiScale()
    root.setPivotX(0f)
    root.setPivotY(0f)
    root.setScaleX(scale.toFloat)
    root.setScaleY(scale.toFloat)
    unscale(root)
    root.requestLayout()
  }
  /** Each web view under `view` drawn into the window while the screen is tinted, so the tint reaches its video too.
    * From Android 13 a web view's video can be a plane of its own, under the window where the page shows it, which
    * nothing the window draws can scale: a layer of the web view's own keeps its video in the window, and costs a
    * frame of the app's for each of the video's, so it is there only while there is a tint. Before Android 13 a web
    * view's video is always in the window. */
  def tintPages(view: View): Unit = if (android.os.Build.VERSION.SDK_INT >= 33) view match {
    case page: android.webkit.WebView =>
      val layer = if (tint != null) View.LAYER_TYPE_HARDWARE else View.LAYER_TYPE_NONE
      if (page.getLayerType != layer) page.setLayerType(layer, null)
    case group: ViewGroup =>
      var i = 0
      while (i < group.getChildCount) {
        tintPages(group.getChildAt(i))
        i += 1
      }
    case _ => ()
  }

  /** A page's web view (Nodes.web), or an embed's, shrunk back from its top left by as much as it is laid out larger (EmbedView.scaleOf),
    * so it is drawn as large as its box. */
  private[render] def shrinkPage(page: android.webkit.WebView): Unit = {
    val by = (1.0 / EmbedView.scaleOf(page)).toFloat
    page.setPivotX(0f)
    page.setPivotY(0f)
    page.setScaleX(by)
    page.setScaleY(by)
  }

  private def unscale(view: View): Unit = view match {
    case page: android.webkit.WebView => shrinkPage(page)
    case surface: android.view.SurfaceView if surface.getParent.isInstanceOf[VideoFrame] =>
      surface.setScaleX((1.0 / scale).toFloat)
      surface.setScaleY((1.0 / scale).toFloat)
      surface.getParent.requestLayout()
    case group: ViewGroup =>
      var i = 0
      while (i < group.getChildCount) {
        unscale(group.getChildAt(i))
        i += 1
      }
    case _ => ()
  }
  /** The path the app is at: `--es path /somewhere` to start there, then wherever it last pushed. */
  var path: String = ""
  /** The paths it has been at (`Platform.pushPath`), from the one it started at: made when it is first asked for. */
  private[everyui] var history: everyui.app.PathHistory = null
  private[everyui] def paths: everyui.app.PathHistory = {
    if (history == null) history = new everyui.app.PathHistory(path)
    history
  }

  /** The history in an activity's saved state, where the app listens to its path: an app that does not (a screen
    * manager's, which keeps its own) starts again where it was launched, as it did. */
  def savePaths(state: android.os.Bundle): Unit = if (history != null && history.listened) {
    import scala.jdk.CollectionConverters.*
    state.putStringArrayList(pathsKey, new java.util.ArrayList[String](history.entries.asJava))
    state.putInt(pathAtKey, history.index)
  }

  /** An activity made again, at the path its history is at: the process's own history where the process outlived the
    * last activity and the app listens to its path, or else the one the last activity saved. */
  def resumePaths(saved: android.os.Bundle): Unit = {
    import scala.jdk.CollectionConverters.*
    val kept =
      if (history != null) Option(history).filter(_.listened)
      else Option(saved).flatMap(s => Option(s.getStringArrayList(pathsKey))).map(entries =>
        everyui.app.PathHistory.restored(entries.asScala.toList, saved.getInt(pathAtKey)))
    kept.foreach { h =>
      history = h
      path = h.current
    }
  }

  /** The app to start at `path` alone, as a launch with no saved state does: the last run's paths let go. Before the app
    * has run, so nothing listens to them yet. */
  def startAt(path: String): Unit = {
    history = null
    this.path = path
  }

  private val pathsKey = "everyui.paths"
  private val pathAtKey = "everyui.pathAt"
}

/** Backend node factories. */

/** What a page calls to say something back to the app.
  *
  * A class of its own rather than an anonymous one: `addJavascriptInterface` finds the method by reflection, which
  * means the name has to survive the shrinker (see the keep rule in proguard-rules.pro), and a named class is what
  * a rule can name. The page is on its own thread; the app is not, so what it says is handed to the one that draws.
  */
class WebBridge(node: RenderNode) {
  @android.webkit.JavascriptInterface
  def postMessage(message: String): Unit =
    Host.activity.runOnUiThread(new Runnable {
      override def run(): Unit = node.webSaid(message)
    })
}
object Nodes {
  /** A rich document's editing surface (everyui.rich.RichTextEditor): none here yet (`Platform.richEditing`). */
  def richEditor(): RenderNode = container()

  /** A form (`everyui.form.Form`): a container here. */
  def form(kind: String): RenderNode = container()

  /** The Activity's content view. */
  def root(): RenderNode = {
    val made = new RenderNode(Host.root)
    RenderNode.rootNode = made
    made
  }

  /** A video: a [[VideoFrame]], holding the view the player draws into. */
  def video(): RenderNode = {
    val frame = new VideoFrame(Host.activity)
    val node = new RenderNode(frame)
    node.media = Some(new ExoMedia(Some(frame)))
    node
  }

  /** A page of the web, drawn in place.
    *
    * `bridge` is the name of an object the page can call to say things back: `<bridge>.postMessage("...")`. It is
    * named by whoever builds the view rather than fixed here, since the page and the app have to agree on it and
    * neither of them is this layer. */
  def web(bridge: String): RenderNode = {
    // the one made ready by WebView.prewarm, where there is one
    val view = WebWarm.take().getOrElse(new android.webkit.WebView(Host.activity))
    // (the engine loaded now: what earlier runs left of pages' own profiles deleted, once)
    WebFresh.sweep()
    val node = new RenderNode(view)
    dress(node, view, bridge)
    node
  }

  /** `view` made ready to be `node`'s page: its settings, its bridge named `bridge`, its sandbox, its downloads. */
  private[render] def dress(node: RenderNode, view: android.webkit.WebView, bridge: String): Unit = {
    node.webBridge = bridge
    val settings = view.getSettings
    settings.setJavaScriptEnabled(true)
    settings.setDomStorageEnabled(true)
    // an embed that will not start until it is touched is an embed that never starts on a television
    settings.setMediaPlaybackRequiresUserGesture(false)
    view.setBackgroundColor(android.graphics.Color.BLACK)
    // the keys are the app's: a page that took them would swallow the remote (lent where the app says so: `focusWeb`)
    view.setFocusable(false)
    view.setFocusableInTouchMode(false)
    // and where an app gives them to it all the same, said (WebView.focusedPage)
    view.setOnFocusChangeListener((_, has) => node.webFocus(has))
    // laid out at its own CSS pixels and shrunk back, so a CSS pixel of the page is a unit of the app's (EmbedView.scaleOf)
    Host.shrinkPage(view)
    // in the window while the screen is tinted (Host.tintPages)
    Host.tintPages(view)
    val said = new WebBridge(node)
    view.addJavascriptInterface(said, bridge)
    // and what the page posts to its parent (itself, here) heard through it too, as the web hears a framed page
    PageParent.lend(view, bridge)
    node.webSandbox = new WebSandbox(view, bridge, said)
    // what the page downloads, saved where its sandbox allows it, and its Blobs named and kept for the saving
    view.setDownloadListener(new PageDownloads(view, node, () => node.webSandbox.downloads))
    PageBlob.lend(view)
  }

  /** An embed's box (everyui.component.Embed): for a `site`, an [[EmbedView]] running it; otherwise a plain group
    * for the app to put a view of its own in. */
  def embed(name: String, site: everyui.component.EmbedSite): RenderNode =
    if (site == null) container()
    else {
      val view = new EmbedView(Host.activity, name, site)
      Host.tintPages(view)
      new RenderNode(view)
    }

  /** Sound: an empty view, with nothing to draw. */
  def audio(): RenderNode = {
    val node = new RenderNode(new View(Host.activity))
    node.media = Some(new ExoMedia(None))
    node
  }

  /** A container — a [[NodeGroup]] other nodes are appended to. */
  def container(): RenderNode = new RenderNode(new NodeGroup(Host.activity))

  /** A drawing (everyui.draw.Drawing): paths on a canvas of its own. */
  def drawing(): RenderNode = new RenderNode(new DrawingView(Host.activity))

  /** A paragraph of styled runs (`everyui.component.RichText`): a text node here, which draws them. */
  def richText(): RenderNode = text()

  /** A text node — a single-line `TextView` with no padding of its own. */
  def text(): RenderNode = {
    val t = new OutlinedText(Host.activity)
    t.setIncludeFontPadding(false)
    if (android.os.Build.VERSION.SDK_INT >= 28) t.setFallbackLineSpacing(false)
    t.setPadding(0, 0, 0, 0)
    t.setMaxLines(1)
    t.setHorizontallyScrolling(true)
    // wrapped the plain greedy way every other backend wraps, rather than by a TextView's own high-quality strategy,
    // which breaks the same words somewhere else
    t.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_SIMPLE)
    t.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NONE)
    t.setTextColor(android.graphics.Color.parseColor("#1c1b1f"))
    t.setTextSize(TypedValue.COMPLEX_UNIT_PX, 32.0f)
    // fractional glyph advances, so text measures as it does in a browser rather than snapped to whole pixels
    t.setPaintFlags(t.getPaintFlags | Paint.SUBPIXEL_TEXT_FLAG | Paint.LINEAR_TEXT_FLAG)
    val node = new RenderNode(t)
    Host.aligned.add(node)
    node.applyAlign()
    node
  }

  /** A Material Icons glyph, by codepoint, `size` pixels. */
  def icon(glyph: String, size: Double): RenderNode = {
    val node = text()
    node.setFont("Material Icons", 400, size)
    node.setText(glyph)
    node
  }

  /** A text field — an `EditText`, hiding what is typed for a secret — with no box or padding of its own. */
  def input(secure: Boolean): RenderNode = {
    val e = new FieldView(Host.activity)
    e.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE | android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI)
    e.setBackground(null)
    e.setPadding(0, 0, 0, 0)
    e.setIncludeFontPadding(false)
    e.setSingleLine(true)
    e.setInputType(if (secure) android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
      else RenderNode.prose)
    e.setTextSize(TypedValue.COMPLEX_UNIT_PX, 16.0f)
    // from where the root reads, not the edit style's left: an empty field's caret starts at the right in Arabic
    e.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START)
    // its return key the app's from the start, as every platform's is (`RenderNode.acting`), whether or not the app
    // listens for the keyboard's end or its action
    RenderNode.acting(e)
    new RenderNode(e)
  }

  /** A link: a container; its click follows it. */
  def link(): RenderNode = container()

  /** A drop-down draws itself here: its node is a line of text. */
  def select(): RenderNode = text()

  /** A box of lines to type in — a multi-line `EditText` — with no box or padding of its own. */
  def textArea(): RenderNode = {
    val node = input(false)
    node.view match {
      case e: FieldView =>
        e.box = true
        e.setSingleLine(false)
        e.setInputType(RenderNode.prose | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE)
        e.setGravity(android.view.Gravity.TOP | android.view.Gravity.START)
      case _ => ()
    }
    node
  }

  /** An image node — an `ImageView` stretched to its box. */
  def image(uri: String, width: Double, height: Double): RenderNode = {
    val i = new PictureView(Host.activity)
    i.setScaleType(ImageView.ScaleType.FIT_XY)
    val node = new RenderNode(i)
    node.setWidth(width)
    node.setHeight(height)
    node.setImageSource(uri)
    node
  }
}

/** The handful of non-render platform services the slice needs. */
object Platform {
  /** The sizes of `nodes` (`MeasuredFeature`'s batch), each read in turn. */
  def sizesOf(nodes: List[RenderNode]): List[(Double, Double)] = nodes.map(_.getSize())

  /** Logcat, tag `everyui`. */
  // (an address's secrets masked, a stream's token with them, whatever is logged: everyui.log.Redact)
  def log(message: String): Unit = Log.i("everyui", everyui.log.Redact("[ui] " + message))

  /** A failure with its cause: logcat gets the stack, an address's secrets in it masked as well. */
  def logError(message: String, t: Throwable): Unit = {
    Log.i("everyui", everyui.log.Redact("[ui] ERROR " + message + ": " + t.toString))
    Log.e("everyui", everyui.log.Redact(message + "\n" + Log.getStackTraceString(t)))
  }

  def ticks(): Double = System.nanoTime() / 1.0e6

  /** Hear each frame drawn as Android measured it, `f(ms, buildMs)`, on a thread of its own ([[FrameTimings]]); false
    * before Android 7, where the app times its own frames instead. */
  def frameTimings(f: (Double, Double) => Unit): Boolean = FrameTimings.watch(f)

  /** Packaged as APK assets. */
  def imagePath(name: String): String = "images/" + name

  /** The window, in pixels — or the viewport the launch asked for (`--es viewport 1920x1080`). */
  def kind: PlatformKind = PlatformKind.Android
  /** An Android TV is driven by its remote; a phone or tablet by touch. */
  // a box that is a television by its features (leanback) though its UI mode says otherwise counts as one too, as
  // Flutter's probe has it
  def remoteNavigation(): Boolean =
    Host.activity.getSystemService(Context.UI_MODE_SERVICE).asInstanceOf[android.app.UiModeManager].getCurrentModeType == android.content.res.Configuration.UI_MODE_TYPE_TELEVISION ||
      Host.activity.getPackageManager.hasSystemFeature("android.software.leanback")
  def touchSupport(): Boolean = Host.activity.getPackageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_TOUCHSCREEN)
  def pointerSupport(): Boolean = false
  def keyboardSupport(): Boolean = Host.activity.getResources.getConfiguration.keyboard != android.content.res.Configuration.KEYBOARD_NOKEYS

  /** The shared ScrollContainer scrolls. */
  def nativeScroll(): Boolean = false
  /** The browser (or the app that owns the address) at `url`. A television may have no browser at all, and then there
    * is nothing to open it with: nothing happens, as a link that cannot open does nothing elsewhere, rather than the
    * app coming down. `done` is told whether something took it. */
  def openUrl(url: String, done: Boolean => Unit = _ => ()): Unit = {
    val opened = try {
      Host.activity.startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)))
      true
    }
    catch { case t: Throwable => log("openUrl: nothing opens " + url + " (" + t.toString + ")"); false }
    done(opened)
  }
  /** An app has no page to leave: the browser opens `url`. */
  def navigate(url: String): Unit = openUrl(url)
  /** The activity's title (what the recents screen calls it). */
  /** A page's description of itself (`everyui.seo.SEO`): only its title has a place here. */
  def setSEO(meta: everyui.seo.SEO): Unit = setTitle(meta.title)
  /** The first screen is drawn: nothing was standing in for it. */
  def drawn(): Unit = ()
  /** Whether a component's size is read in a batch before the frame is drawn (`MeasuredFeature`) rather than at once:
    * here it is read at once. */
  def measuresInBatches: Boolean = false
  /** Whether a line of words held to a limit is cut there with an ellipsis, and wrapping words wrapped there, by the
    * platform itself, with nothing measured (`TextView`): not here, where the words are measured and cut. */
  def cutsAtLimit: Boolean = false
  def beforePaint(f: () => Unit): Unit = f()
  /** `f` once the page has been painted at least once: here, at once, there being no page painted before the app. */
  def afterFirstPaint(f: () => Unit): Unit = f()

  def setTitle(title: String): Unit = if (Hop.offThread) Hop(() => setTitle(title)) else Host.activity.setTitle(title)
  /** Whether a `Backdrop` plays a video behind a screen (`videoSource`): not here, where it keeps its picture. */
  def backdropVideo(): Boolean = false

  /** A light tick under the finger (`everyui.event.Haptics`): the view system's own, a frequent segment's (Android 14 on)
    * or a clock's, which asks for no permission and which the person's touch feedback setting turns off. */
  def hapticTick(): Unit = if (Hop.offThread) Hop(() => hapticTick()) else if (Host.root != null) {
    Host.root.performHapticFeedback(
      if (android.os.Build.VERSION.SDK_INT >= 34) android.view.HapticFeedbackConstants.SEGMENT_FREQUENT_TICK
      else android.view.HapticFeedbackConstants.CLOCK_TICK)
    ()
  }

  /** Whether people ask for less motion (`everyui.motion.ReduceMotion`): animations removed, or their duration scale
    * set to none, in the accessibility or developer settings. */
  def reduceMotion(): Boolean =
    try android.provider.Settings.Global.getFloat(Host.activity.getContentResolver,
      android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1.0f) == 0.0f
    catch { case _: Throwable => false }
  /** The setting as it changes, read again as the app comes back to the front from the settings. */
  def watchReduceMotion(f: Boolean => Unit): Unit = onResume(() => f(reduceMotion()))
  /** "dark" or "light": the system's dark theme on or off (the configuration's night mode). */
  def systemColorScheme(): String =
    try {
      val night = Host.activity.getResources.getConfiguration.uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK
      if (night == android.content.res.Configuration.UI_MODE_NIGHT_YES) "dark" else "light"
    } catch { case _: Throwable => "dark" }
  /** The scheme as the person changes it: told as the configuration changes (the app takes a change of night mode
    * itself, `configChanges`), and read again as it comes back to the front. */
  def watchColorScheme(f: String => Unit): Unit = {
    configured = configured :+ (() => f(systemColorScheme()))
    onResume(() => f(systemColorScheme()))
  }
  private var configured: List[() => Unit] = Nil
  /** How much longer than an app's own time people asked to be given to read or act (Android's "Time to take action",
    * Android 10 on): 1 as it comes. */
  def timeScale(): Double =
    try {
      if (android.os.Build.VERSION.SDK_INT >= 29) {
        val am = Host.activity.getSystemService(android.content.Context.ACCESSIBILITY_SERVICE)
          .asInstanceOf[android.view.accessibility.AccessibilityManager]
        math.max(1.0, am.getRecommendedTimeoutMillis(10000,
          android.view.accessibility.AccessibilityManager.FLAG_CONTENT_TEXT |
            android.view.accessibility.AccessibilityManager.FLAG_CONTENT_CONTROLS) / 10000.0)
      } else 1.0
    } catch { case _: Throwable => 1.0 }
  /** The font size the person chose in the system's settings, 1 as it comes (the configuration's font scale). */
  def systemTextScale(): Double =
    try Host.activity.getResources.getConfiguration.fontScale.toDouble catch { case _: Throwable => 1.0 }
  /** The font size as the person changes it: told as the configuration changes (where the app takes `fontScale` among
    * its `configChanges`; else the activity is made again), and read again as it comes back to the front. */
  def watchTextScale(f: Double => Unit): Unit = {
    configured = configured :+ (() => f(systemTextScale()))
    onResume(() => f(systemTextScale()))
  }
  /** The activity's configuration changed (`EveryUIActivity.onConfigurationChanged`). */
  def configurationChanged(): Unit = configured.foreach(_())
  /** `words` read out by TalkBack when it next can, where it is on (a new message in a chat). */
  def announce(words: String): Unit = if (Hop.offThread) Hop(() => announce(words)) else if (RenderNode.reading && Host.root != null) Host.root.announceForAccessibility(words)
  /** At once: TalkBack has no other way to say it than `announce`. */
  def alert(words: String): Unit = announce(words)
  /** The app named (`NaboTV (tv.nabo.app)`) to the servers its pictures come from, as their User-Agent: a map's tile
    * server refuses the platform's own `Dalvik/…`. */
  def identify(app: String): Unit = Host.agent = app
  /** The screen kept on (while something is shown that is meant to be watched without a touch), or let sleep. */
  /** Whether this device can go on playing in a corner of whatever the viewer does next. */
  /** Whether this platform has a browser engine to lend a page (Nodes.web). Only what is actually implemented
    * says yes: a platform that answered yes and drew nothing would leave a viewer on a black screen. */
  def webViews(): Boolean = true
  /** The engine started now and a web view made ready for the next page (WebWarm), at a moment the app chooses
    * rather than as the first page is shown. */
  def prewarmWeb(): Unit = WebWarm.prewarm()
  /** Whether a sound or a video of `contentType` plays `in` a WebView's page or a player: by the device's own decoders
    * (MediaDecoders), which both use. */
  def canPlay(contentType: String, in: everyui.media.PlayIn): Boolean = MediaDecoders.decodes(contentType)
  /** Whether a web guest runs in an embed here: in a web view of its own (EmbedView). */
  def embeds(): Boolean = true
  /** Why what is behind a WebView does not show through it where its page is clear (`WebView.seenThrough`): None, as
    * Android's web view is drawn clear in place. */
  def webNotSeenThrough(): Option[String] = None
  /** Whether a WebView says where its page has gone and asks of where it goes (`WebView.followsAddress`,
    * `stopsNavigations`): through its client (PageClient). */
  def webFollowsAddress(): Boolean = true
  def webStopsNavigations(): Boolean = true
  /** Why a WebView's page has no profile of its own here (`WebView.whyNotFresh`; WebFresh), None where it has. */
  def webNotFresh(): Option[String] = WebFresh.why
  /** The same of an embed's guest (`Embed.seenThrough`): None. */
  def embedNotSeenThrough(): Option[String] = None

  def corners(): Boolean =
    Host.activity.getPackageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE)

  /** Put what is playing into that corner. True when the platform took it. */
  def toCorner(): Boolean =
    try {
      // its parameters are Android 8's; Android 7 (a television's) takes it with none
      if (android.os.Build.VERSION.SDK_INT >= 26)
        Host.activity.enterPictureInPictureMode(new android.app.PictureInPictureParams.Builder().build())
      else if (android.os.Build.VERSION.SDK_INT >= 24) {
        Host.activity.enterPictureInPictureMode()
        true
      }
      else false
    }
    catch {
      case t: Throwable =>
        log("corner: " + t.getMessage)
        false
    }

  /** What to do when the app is at the front again after being away — another app had the screen, or the device
    * came back from sleep. An app that was left showing something it only shows when nobody is there (a
    * screensaver) wants to know, because somebody is there now. */
  def onResume(f: () => Unit): () => Unit = {
    resumers = resumers :+ f
    () => resumers = resumers.filterNot(_ eq f)
  }

  /** Said by the platform when it happens: a frame first, which also runs a frame loop left waiting while away. */
  def resumed(): Unit = {
    everyui.task.Frames.resumed()
    resumers.foreach(f => f())
  }

  private var resumers: List[() => Unit] = Nil

  /** What to do when the app goes away from the front: another app has the screen, or the device is going to sleep.
    * A player wants to know, because nobody is watching it now. Returns what stops it being told. */
  def onAway(f: () => Unit): () => Unit = {
    aways = aways :+ f
    () => aways = aways.filterNot(_ eq f)
  }

  /** Said by the platform when it happens. */
  def away(): Unit = aways.foreach(f => f())

  private var aways: List[() => Unit] = Nil

  /** `f` told as the platform says memory is short, on the main thread, after EveryUI's own caches are let go
    * (`everyui.perf.MemoryPressures`): Android's onTrimMemory and onLowMemory, the application's and the activity's
    * (`MemoryTrim`, `TrimPressure`), and memory running out as a picture is decoded. Returns what stops it being told. */
  def onMemoryPressure(f: everyui.MemoryPressure => Unit): () => Unit = {
    MemoryTrim.watch(everyui.activity.ServiceRuntime.context)
    everyui.perf.MemoryPressures.listen(f)
  }

  /** The app asks before it is left while `guard` answers true, or any other guard does: here Back from the first
    * screen (one nothing in the app takes) asks Stay or Leave, and Leave sends the app to the background, as Back
    * there does from Android 12. Home and the recent apps leave it without asking. What removes it. */
  def leaveGuard(guard: () => Boolean): () => Unit = everyui.app.LeaveGuards.add(guard)
  /** Guarded while `flag` is set. */
  def leaveGuardWhile(flag: reactify.Val[Boolean]): () => Unit = everyui.app.LeaveGuards.addWhile(flag)

  /** Leave the app as Back from its first screen does: to the background, still running (`moveTaskToBack`), asked first
    * while it is guarded (`leaveGuard`: Stay keeps it). Whether the app is left so here, true whatever the person then
    * answers; false with no activity. `quit` ends it instead. (0.1.119) */
  def leaveApp(): Boolean = if (Hop.offThread) {
    Hop(() => {
      leaveApp()
      ()
    })
    true
  } else Option(Host.activity).exists { activity =>
    everyui.activity.LeaveBack.leave(activity)
    true
  }

  /** Every colour on the screen scaled, channel by channel (1 each leaves it as it is): a picture dimmed, or its blue
    * pulled down for the night, the video with it. The root draws the scale last, over all it holds, as a colour
    * multiplied into what is under it (PorterDuff's MULTIPLY, Skia's modulate: the blend unit's own, with nothing
    * copied), so a video's TextureView is scaled like everything else. Not a colour filter on a layer of the root:
    * a layer drew the whole window offscreen and then again, a web view's page offscreen once more within it, and
    * on Android 13 and later took a web view's video off its overlay, so every frame of a playing page became a
    * whole frame of the app's. Nothing is drawn where nothing is scaled. */
  def tint(red: Double, green: Double, blue: Double): Boolean = {
    def channel(v: Double): Int = math.round(math.max(0.0, math.min(1.0, v)) * 255.0).toInt
    Host.tint =
      if (red >= 0.999 && green >= 0.999 && blue >= 0.999) null
      else {
        val paint = new Paint()
        paint.setColor(android.graphics.Color.rgb(channel(red), channel(green), channel(blue)))
        paint.setXfermode(new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.MULTIPLY))
        paint
      }
    Host.tintPages(Host.root)
    // the root drawn again, with the scale or without
    Host.root.invalidate()
    true
  }

  def keepAwake(on: Boolean): Unit = if (Hop.offThread) Hop(() => keepAwake(on)) else {
    val flag = android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
    if (on) Host.activity.getWindow.addFlags(flag) else Host.activity.getWindow.clearFlags(flag)
  }
  /** A count of what is new on the app's icon: none set here, a launcher showing a dot or a count for the app's
    * notifications (`showNotice`) on its own. */
  def setBadge(count: Int): Unit = ()
  /** Whether the person lets the app show notifications (`showNotice`): read again as the app comes back to the front.
    * Refused on a television, which shows none. */
  def notificationPermission: reactify.Val[everyui.Permission] = Notices.permission
  /** The system's prompt for notifications (Android 13 and later; before, they are on unless the person turned them
    * off); best from something the person did. `notificationPermission` changes with the answer. */
  def askNotificationPermission(): Unit = Notices.ask()
  /** `notice` posted as a notification; nothing while the permission is not given, or while the app is in front and
    * `notice.onlyWhenHidden`. A tap on it brings the app to the front and runs `onClick` (`Notices`). */
  def showNotice(notice: everyui.push.Notice, onClick: () => Unit): Unit = Notices.show(notice, onClick)

  /** Whether copyText reaches a clipboard: it does. */
  def clipboard(): Boolean = true
  /** Whether people select text with a pointer (`Component.selectable`): not here. */
  def selectsText(): Boolean = false
  def selectedText(): String = ""
  /** The words selected, as HTML and as text (`Clipboard.selection`): none here. */
  def selectedRich(): Option[(String, String)] = None
  def copyText(text: String): Unit = {
    val manager = Host.activity.getSystemService(Context.CLIPBOARD_SERVICE).asInstanceOf[android.content.ClipboardManager]
    manager.setPrimaryClip(android.content.ClipData.newPlainText("everyui", text))
  }
  /** `text` on the clipboard, then `done` told whether it was put there: false where the system refused it. */
  def copyThen(text: String, done: Boolean => Unit): Unit = done(
    try {
      copyText(text)
      true
    }
    catch { case _: Exception => false })
  /** `html` and `text` on the clipboard together: an app that takes styled words pastes the HTML, any other the text. */
  def copyRich(html: String, text: String): Unit = {
    val manager = Host.activity.getSystemService(Context.CLIPBOARD_SERVICE).asInstanceOf[android.content.ClipboardManager]
    manager.setPrimaryClip(android.content.ClipData.newHtmlText("everyui", text, html))
  }

  /** No address bar, but a path all the same: `--es path` to start at a screen, and whatever the app pushes after, kept
    * as a browser keeps its history (`everyui.app.PathHistory`), across the activity being made again. */
  def path(): String = Host.path
  def pushPath(path: String): Unit = {
    Host.paths.push(path)
    Host.path = path
  }
  /** The path after a step back or forward through the history (`historyBack`, or a Back nothing in the app took). */
  def onPath(f: String => Unit): Unit = Host.paths.listen(f)

  /** Run `f` on the main thread, soon: how a reply from another thread reaches the components. */
  /** Back a path, which the app hears (`onPath`): whether there was one. The screen manager keeps its own history
    * here, and never asks. */
  def historyBack(): Boolean = arrive(Host.paths.back())

  /** No address bar: the path is the app's alone, set in place of the one it had. */
  def replacePath(path: String): Unit = {
    Host.paths.replace(path)
    Host.path = path
  }

  /** The history started afresh at the path showing, as at a launch there: nothing to go back or forward to, so a Back
    * nothing in the app takes leaves it. The app is told nothing, its path being the same. (0.1.119) */
  def clearPaths(): Unit = Host.paths.clear()

  /** Forward a path, as `historyBack`. */
  def historyForward(): Boolean = arrive(Host.paths.forward())

  /** Whether there is a path to go back to, or forward to again (`everyui.app.PathHistory`): for an app's own Back and
    * Forward buttons. */
  def canGoBack: reactify.Val[Boolean] = Host.paths.canBack
  def canGoForward: reactify.Val[Boolean] = Host.paths.canForward
  /** A step back or forward through the paths, as the system's Back takes one: whether there was one. */
  def back(): Boolean = historyBack()
  def forward(): Boolean = historyForward()

  private def arrive(step: Option[String]): Boolean = step match {
    case Some(path) =>
      Host.path = path
      Host.paths.tell(path)
      true
    case None => false
  }

  /** A value kept for this window alone: the app has one, so for this run of it. "" when there is none. */
  def windowSetting(name: String): String = windowSettings.getOrElse(name, "")

  /** Keep `value` under `name` for this run; "" forgets it. */
  def saveWindowSetting(name: String, value: String): Unit =
    windowSettings = if (value.isEmpty) windowSettings - name else windowSettings + (name -> value)

  private var windowSettings: Map[String, String] = Map.empty

  /** The time zone the device is in, as IANA names it ("America/Chicago"). */
  def timeZone(): String = {
    val now = java.util.TimeZone.getDefault
    val kept = zoneNow
    if (kept != null && kept.getID != now.getID) zoneNow = now
    now.getID
  }

  /** `f` told as the time zone changes (everyui.date.TimeZones). What stops it being told. */
  def onTimeZone(f: () => Unit): () => Unit = everyui.date.TimeZones.onChange(f)

  /** An address the app will have only later opened once it does: nothing here refuses an open that comes late. */
  def openUrlLater(waiting: String = ""): everyui.app.UrlTarget =
    new everyui.app.UrlTarget(url => openUrl(url), () => ())

  /** A moment marked (everyui.perf.Marks), logged where the app was launched with `marks=1`, for a check to read. */
  def marked(name: String, at: Double): Unit = if (launchArg("marks") == "1") log("[mark] " + name + " " + at.toString)
  /** A check a harness reads (`everyui.access.Access.expose`): a web page's alone, so nothing here. */
  def expose(name: String, f: () => String, json: Boolean): Unit = ()

  /** What to do as the app's window gets the focus: as it first has it, once the app has started (from 0.1.119), and
    * back from another window in front of it. What stops it being told. */
  def onFocus(f: () => Unit): () => Unit = {
    focusers = focusers :+ f
    () => focusers = focusers.filterNot(_ eq f)
  }

  /** What to do as the app's window loses the focus to another, though it may still be in sight. */
  def onBlur(f: () => Unit): () => Unit = {
    blurrers = blurrers :+ f
    () => blurrers = blurrers.filterNot(_ eq f)
  }

  /** Whether the app's window has the focus now, as the activity was last told (`onWindowFocusChanged`): not with a
    * dialog of the system's, the notification shade or another app's window over it. */
  def windowFocused(): Boolean = windowHasFocus

  /** Said by the platform as the window gets the focus (`has`) or loses it; told once each way. */
  def windowFocus(has: Boolean): Unit = {
    // whether or not it is a change: an activity made again has a window of its own
    if (has) RenderNode.windowFocused()
    if (has != windowHasFocus) {
      windowHasFocus = has
      (if (has) focusers else blurrers).foreach(f => f())
    }
  }

  // not until Android says so, so the first focus the window gets is told too
  private var windowHasFocus: Boolean = false
  private var focusers: List[() => Unit] = Nil
  private var blurrers: List[() => Unit] = Nil

  /** What to do as the app is closed for good. Only what can be done at once, then and there. What stops it being
    * told. */
  def onClose(f: () => Unit): () => Unit = {
    closers = closers :+ f
    () => closers = closers.filterNot(_ eq f)
  }

  /** Said by the platform as the app is closed. */
  def closing(): Unit = closers.foreach(f => f())

  private var closers: List[() => Unit] = Nil

  /** One activity draws the app: a second window of it is not opened. */
  def openWindow(path: String, geometry: Option[everyui.WindowGeometry] = None, name: String = ""): Boolean = false

  /** Whether a rich document is edited in place here (everyui.rich.RichTextEditor): not yet, its Markdown instead. */
  def richEditing(): Boolean = false

  /** What the window shows outside the screen the app is laid out in (behind a phone's bars, round a cutout), as a
    * dialog's sheet covers the screen: `hex`, or the theme's background for "", the bars' icons drawn to be read on it
    * (`Host.paintEdges`). */
  def setEdges(hex: String): Unit = if (Hop.offThread) Hop(() => setEdges(hex)) else if (Host.edges != hex) {
    Host.edges = hex
    Host.paintEdges()
    if (Host.root != null) Host.root.edgesMoved()
  }

  /** Whether a page declares the theme's colour scheme: there is no page here, so nothing is declared. */
  def declareColorScheme(on: Boolean): Unit = ()

  /** Which build is running: the version its package was installed with. */
  def buildId(): String = appVersionName()

  /** The app cannot start itself again into a new build here: an update is installed (`installApp`). */
  def reload(): Boolean = false

  private val onlineNow = reactify.Var[Boolean](true)
  private var followingNetwork = false

  /** Whether the device has a network, as Android says (its default network there or gone): false is sure, true only
    * that there is one, not that the server answers. Followed only where the app's manifest asks for
    * ACCESS_NETWORK_STATE, and always true where it does not. */
  def online: reactify.Val[Boolean] = {
    if (!followingNetwork && Host.activity != null) {
      followingNetwork = true
      followNetwork()
    }
    onlineNow
  }

  private def followNetwork(): Unit = try {
    val activity = Host.activity
    val allowed = activity.checkSelfPermission(android.Manifest.permission.ACCESS_NETWORK_STATE) ==
      android.content.pm.PackageManager.PERMISSION_GRANTED
    if (allowed && android.os.Build.VERSION.SDK_INT >= 24) {
      val manager = activity.getSystemService(Context.CONNECTIVITY_SERVICE)
        .asInstanceOf[android.net.ConnectivityManager]
      onlineNow @= manager.getActiveNetwork != null
      manager.registerDefaultNetworkCallback(new android.net.ConnectivityManager.NetworkCallback {
        override def onAvailable(network: android.net.Network): Unit = later(() => onlineNow @= true)
        override def onLost(network: android.net.Network): Unit = later(() => onlineNow @= false)
      })
    }
  }
  catch { case t: Throwable => logError("network: it cannot be followed", t) }

  /** An ARB file's messages (everyui.i18n.Arb). */
  def parseMessages(arb: String): Map[String, String] = everyui.i18n.Arb.parse(arb)

  /** A text file among the APK's assets (a translation), at once; or one at an http(s) URL (an SVG icon), read off the
    * thread that draws and answered on it; "" if it is not there. */
  def readText(path: String, done: String => Unit): Unit =
    if (path.startsWith("http://") || path.startsWith("https://")) offThread(() => {
      val text =
        try everyui.network.PinnedFetch.good(path).map(answer => textOf(answer.body().byteStream())).getOrElse {
          val connection = new java.net.URL(path).openConnection()
          connection.setConnectTimeout(10000)
          connection.setReadTimeout(30000)
          textOf(connection.getInputStream)
        } catch { case _: Exception => "" }
      later(() => done(text))
    })
    else done(try textOf(Host.activity.getAssets.open(path)) catch { case _: Exception => "" })

  // all of a stream, as UTF-8, closed after
  private def textOf(in: java.io.InputStream): String = {
    // not InputStream.readAllBytes: Android has no such method before API 33, and the televisions this runs
    // on are older than that
    try {
      val out = new java.io.ByteArrayOutputStream()
      val buffer = new Array[Byte](8192)
      var read = in.read(buffer)
      while (read != -1) {
        out.write(buffer, 0, read)
        read = in.read(buffer)
      }
      new String(out.toByteArray, java.nio.charset.StandardCharsets.UTF_8)
    } finally in.close()
  }

  /** The character at a Unicode code point, as a string. */
  def fromCodePoint(codePoint: Int): String = new String(Character.toChars(codePoint))

  /** The device's language, as a BCP 47 tag (`en-US`). */
  /** What it is, as its maker names it ("NVIDIA SHIELD Android TV"). */
  def deviceModel(): String = RenderNode.maker(android.os.Build.MANUFACTURER, android.os.Build.MODEL, false)

  /** Whether this device opens a streaming service's own app itself, rather than needing another to do it. */
  /** The hardware facts a performance report cannot be read without, each as a name and a value: the processor's
    * instruction set (a 32-bit stick and a 64-bit box can share a name), the Android release, the memory there is,
    * what is free, what this process may use, whether the device says it is short, and the display's refresh rate.
    * Whatever the platform will not say is left out. */
  def deviceProfile(): List[(String, String)] = {
    var facts: List[(String, String)] = Nil
    try Option(android.os.Build.SUPPORTED_ABIS).flatMap(_.headOption).foreach(a => facts = facts :+ ("abi" -> a))
    catch { case _: Throwable => () }
    facts = facts :+ ("sdk" -> android.os.Build.VERSION.SDK_INT.toString)
    Option(android.os.Build.VERSION.RELEASE).foreach(r => facts = facts :+ ("release" -> r))
    try {
      val manager = Host.activity.getSystemService(Context.ACTIVITY_SERVICE).asInstanceOf[android.app.ActivityManager]
      val memory = new android.app.ActivityManager.MemoryInfo
      manager.getMemoryInfo(memory)
      facts = facts ++ List("ramMb" -> (memory.totalMem / (1024L * 1024L)).toString,
        "availMb" -> (memory.availMem / (1024L * 1024L)).toString, "lowMem" -> memory.lowMemory.toString,
        "heapMb" -> manager.getMemoryClass.toString)
    } catch { case _: Throwable => () }
    try facts = facts :+ ("refreshHz" -> math.round(Host.activity.getWindowManager.getDefaultDisplay.getRefreshRate).toString)
    catch { case _: Throwable => () }
    facts
  }

  /** What the device says of itself at launch (`everyui.perf.Perf.device`): its model, the OpenGL ES version it draws
    * with, its memory and what this app may use of it, its cores, and whether it calls itself a low-memory device. */
  def deviceHint(): everyui.perf.DeviceHint = {
    val manager = Host.activity.getSystemService(Context.ACTIVITY_SERVICE).asInstanceOf[android.app.ActivityManager]
    val memory = new android.app.ActivityManager.MemoryInfo
    manager.getMemoryInfo(memory)
    val gl = try Option(manager.getDeviceConfigurationInfo).map(c => "GLES " + c.getGlEsVersion) catch { case _: Throwable => None }
    everyui.perf.DeviceHint(
      model = Some(deviceModel()),
      graphicsPlatform = gl,
      ramMb = Some((memory.totalMem / (1024L * 1024L)).toInt),
      appMemoryMb = Some(manager.getMemoryClass),
      cores = Some(Runtime.getRuntime.availableProcessors),
      lowRam = Some(manager.isLowRamDevice))
  }
  /** "low" while Android says the device is short of memory (and would start ending background processes), else
    * "normal". */
  def memoryLevel(): String = try {
    val manager = Host.activity.getSystemService(Context.ACTIVITY_SERVICE).asInstanceOf[android.app.ActivityManager]
    val memory = new android.app.ActivityManager.MemoryInfo
    manager.getMemoryInfo(memory)
    if (memory.lowMemory) "low" else "normal"
  } catch { case _: Throwable => "" }
  /** The share of the heap this app may have that is in use. */
  def memoryUsedPct(): Int = {
    val r = Runtime.getRuntime
    ((r.totalMemory - r.freeMemory).toDouble * 100.0 / r.maxMemory.toDouble).toInt
  }
  /** Its memory in words, for `everyui.perf.FrameLog`: the heap in use and what it may grow to. */
  def memoryNote(): String = {
    val r = Runtime.getRuntime
    val used = (r.totalMemory - r.freeMemory).toDouble
    "heap " + everyui.perf.FrameLog.megabytes(used) + " of " + math.round(r.maxMemory.toDouble / 1048576.0).toString +
      " MB (" + math.round(used * 100.0 / r.maxMemory.toDouble).toString + "%)"
  }

  /** How often the display is drawn, in Hz, for where a frame counts as dropped (`everyui.perf.QualityPolicy`): the
    * display's own (Display.getRefreshRate), or 0 where it cannot be read. */
  def refreshRate(): Double =
    try Host.activity.getWindowManager.getDefaultDisplay.getRefreshRate.toDouble catch { case _: Throwable => 0.0 }
  /** How many errors nothing caught this run has seen (a thread's uncaught exception), counted from the first time it
    * is asked: what was uncaught before still goes where it went (the handler there was, else the console). */
  def errorsSeen(): Int = {
    hearUncaught
    uncaught.get
  }
  /** Turns cut off by the platform (a Roku's): none here. */
  def turnsCutOff(): Int = 0
  /** `f` told the message and the stack of every exception a thread throws and nothing catches, before it goes where
    * it went (the handler there was: Android's crash, else the console). */
  def onUncaught(f: (String, String) => Unit): Unit = {
    hearUncaught
    uncaughtHooks = uncaughtHooks :+ f
  }
  /** The launch beacon and the other certification beacons a Roku channel sends (`beacon`): none here. */
  def launchComplete(): Unit = ()
  def beacon(name: String): Unit = ()
  /** Whether the viewer is signed in: told to a Roku (its Roku Event Dispatcher, certification's 4.3); nothing here. */
  def signedIn(on: Boolean): Unit = ()
  /** `t`'s stack as the JVM prints it, with what caused it. */
  def stackOf(t: Throwable): String = {
    val out = new java.io.StringWriter
    t.printStackTrace(new java.io.PrintWriter(out))
    out.toString
  }
  @volatile private var uncaughtHooks: List[(String, String) => Unit] = Nil
  private val uncaught = new java.util.concurrent.atomic.AtomicInteger(0)
  private lazy val hearUncaught: Unit = {
    val before = Thread.getDefaultUncaughtExceptionHandler
    Thread.setDefaultUncaughtExceptionHandler((thread: Thread, t: Throwable) => {
      uncaught.incrementAndGet()
      uncaughtHooks.foreach(f => try f(t.toString, stackOf(t)) catch { case _: Throwable => () })
      if (before != null) before.uncaughtException(thread, t)
      else {
        System.err.print("Exception in thread \"" + thread.getName + "\" ")
        t.printStackTrace(System.err)
      }
    })
  }

  /** Whether this platform can take a picture of the app's own window (`everyui.capture.Snapshot`): its views are drawn
    * again, or its window copied, with no leave to ask. */
  def screenshots: Boolean = SnapshotAccess.supported()

  /** What the app is showing, as a PNG in base64, no more than 1920 across; "" where it cannot be had, and where the app
    * marked its window secure (FLAG_SECURE). The app's own drawing: a video on the display's own plane never passes
    * through it, and a TextureView's draws nothing into a canvas of the app's, so the picture is not in it (as a Flutter
    * app's platform views are not in its shot). */
  def screenshot(): String =
    try {
      val root = Host.root
      if (SnapshotAccess.secure() || root.getWidth <= 0 || root.getHeight <= 0) ""
      else {
        val scale = math.min(1.0, 1920.0 / root.getWidth)
        val bitmap = Bitmap.createBitmap(math.max(1, (root.getWidth * scale).toInt),
          math.max(1, (root.getHeight * scale).toInt), Bitmap.Config.ARGB_8888)
        val canvas = new android.graphics.Canvas(bitmap)
        canvas.scale(scale.toFloat, scale.toFloat)
        root.draw(canvas)
        val out = new java.io.ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        bitmap.recycle()
        android.util.Base64.encodeToString(out.toByteArray, android.util.Base64.NO_WRAP)
      }
    } catch { case t: Throwable => logError("screenshot: could not draw the app", t); "" }

  def launchesApps(): Boolean = true

  /** Whether it can play `codec` (a media server's name for it: "hevc", "ac3"), with a decoder of its own or by passing
    * the sound through: see [[Codecs]], or a codec string (`hvc1.2.4.L153.B0`), or HDR the screen
    * shows ("hdr10", "hlg", "dolbyvision"). */
  def decodes(codec: String): Boolean = Codecs.plays(everyui.component.MediaFormat.of(codec, "", "", "", 0))
  /** Whether it can play `codec` in `container` ("mkv", "mp4", "ts"; "" for any), at `profile` ("main", "main 10",
    * "high"), `level` ("5.1", or a server's "51" or HEVC "153") and `bitDepth` (10 asks the ten-bit profile where none
    * is named), each "" or 0 for any: a decoder that lists that profile at that level or above ([[Codecs]]). */
  def decodes(codec: String, container: String, profile: String = "", level: String = "", bitDepth: Int = 0): Boolean =
    Codecs.plays(everyui.component.MediaFormat.of(codec, container, profile, level, bitDepth))

  /** Whether this copy may install a newer build of itself ([[AppInstaller]]): the viewer's "install unknown apps". */
  def canInstallApps(): Boolean = AppInstaller.allowed
  /** Where that is given. */
  def openInstallSettings(): Unit = AppInstaller.openSettings()
  /** The APK at `url`, fetched and handed to the system's installer, which asks the viewer; `done` hears nothing when it
    * has it, or what went wrong: a file that is not this app, signed by the same key and no older, is refused.
    * `everyui.update.SelfUpdate` is the one to use, and this is kept for the apps that have it. */
  def installApp(url: String, progress: Double => Unit, done: Option[String] => Unit): Unit =
    AppInstaller.install(url, progress, done)
  // only a browser says which of a site's own apps are installed
  def relatedApps(): everyui.async.Task[Option[List[everyui.RelatedApp]]] = everyui.async.Task.pure(None)

  /** Something large was let go: nothing to do where the runtime collects on its own. */
  def collect(): Unit = ()
  /** Whether `blur` is drawn: it is, but below Full (`everyui.perf.Quality`). */
  def blurs(): Boolean = everyui.perf.Quality.effects
  /** Whether text can hold emoji: yes, where the app ships an emoji face for what the television's own fonts lack. */
  def emoji(): Boolean = true
  /** Whether it can listen: a speech recognizer to turn what is said into words ([[Dictation]]). */
  def dictation(): Boolean = Dictation.available

  /** One utterance, as words: `heard` hears them as they come (each time the whole of what is heard so far) and
    * whether they are settled, `ended` that it is over. What comes back stops it. */
  def dictate(heard: (String, Boolean) => Unit, ended: () => Unit): () => Unit = Dictation.listen(heard, ended)

  /** Where this device can be reached on its own network, for another to play to; "" where it has no such need. */
  def localAddress(): String = ""
  def deviceSerial(): String = ""

  /** Whether this is a build made to be tried, not one people are given (CONSUMING, "A build made to be tried"): one
    * whose manifest says it can be debugged, which a store takes none of. Known from the activity's `onCreate` on. */
  def debugBuild: Boolean =
    (Host.activity.getApplicationInfo.flags & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0

  /** Where the app came from (a store's package name), and which build it is. */
  def installStore(): String =
    try Option(Host.activity.getPackageManager.getInstallerPackageName(Host.activity.getPackageName))
      .getOrElse("")
    catch { case _: Throwable => "" }

  def appVersion(): Int =
    try Host.activity.getPackageManager.getPackageInfo(Host.activity.getPackageName, 0).versionCode
    catch { case _: Throwable => 0 }

  /** The release the build says it is (the manifest's versionName, "2.0.0"), or "" where it cannot be read. */
  def appVersionName(): String =
    try Option(Host.activity.getPackageManager.getPackageInfo(Host.activity.getPackageName, 0).versionName).getOrElse("")
    catch { case _: Throwable => "" }

  /** The device's own caption settings (Settings → Accessibility → Captions): its colours, the edge round the letters and the
    * size, as the system's own players draw subtitles. */
  def captionStyle(): Option[everyui.text.CaptionStyle] =
    try {
      val manager = Host.activity.getSystemService(android.content.Context.CAPTIONING_SERVICE)
        .asInstanceOf[android.view.accessibility.CaptioningManager]
      val style = manager.getUserStyle
      def colour(argb: Int): everyui.Color =
        new everyui.Color((argb >> 16) & 0xff, (argb >> 8) & 0xff, argb & 0xff, (argb >>> 24) & 0xff)
      val edge = style.edgeType match {
        case 1 => "outline"
        case 2 => "shadow"
        case 3 => "raised"
        case 4 => "depressed"
        case _ => "none"
      }
      Some(everyui.text.CaptionStyle(colour(style.foregroundColor), colour(style.backgroundColor),
        colour(style.windowColor), edge, colour(style.edgeColor), manager.getFontScale.toDouble))
    }
    catch { case _: Throwable => None }

  def language(): String = java.util.Locale.getDefault.toLanguageTag

  /** The app's language: the platform chooses its own faces for the script, so there is nothing to do. */
  def setLanguage(code: String): Unit = ()

  /** The root's layout direction, which fields take, and the side every text starts on. */
  def setDirection(rtl: Boolean): Unit = if (Hop.offThread) Hop(() => setDirection(rtl)) else {
    Host.rtl = rtl
    Host.root.setLayoutDirection(if (rtl) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR)
    // over a copy, so a node made meanwhile on a worker waits only for the copy; by its iterator: Iterable.forEach is
    // Android 7's
    val each = Host.aligned.synchronized(new java.util.ArrayList[RenderNode](Host.aligned)).iterator
    while (each.hasNext) each.next().applyAlign()
  }

  /** `f` on a thread that does not draw, for work a frame should not wait on (a large document parsed or written);
    * whatever it hands back goes by `later`. A failure is logged, told (`Errors.onCallbackThrow`, as
    * "Platform.offThread") and goes no further: it must not take the app down. */
  def offThread(f: () => Unit): Unit = Host.work.execute(() =>
    try f() catch { case t: Throwable => everyui.error.Errors.callbackThrew("Platform.offThread", t) })

  /** Whether this is the thread that draws, the main thread: where a change to what is drawn is made at once (`Hop`). */
  def onDrawingThread(): Boolean = android.os.Looper.myLooper() eq android.os.Looper.getMainLooper
  /** Whether `node` is read on the main thread rather than here: here is another thread and the view is in the window,
    * where its changes are on their way to the main thread (`Hop`), so what it measures here is what it was. */
  def readsLater(node: RenderNode): Boolean = Hop.needed(node)

  def later(f: () => Unit): Unit = {
    if (everyui.debug.Debug.events) everyui.debug.DebugEvents.later()
    new android.os.Handler(android.os.Looper.getMainLooper).post(() => guarded("Platform.later", f))
  }
  /** `f` once what is running now is done: `later` here. */
  def afterTurn(f: () => Unit): Unit = later(f)
  /** `f` on the UI thread once `seconds` have passed. */
  def after(seconds: Double, f: () => Unit): Unit = {
    if (everyui.debug.Debug.events) everyui.debug.DebugEvents.after(seconds)
    new android.os.Handler(android.os.Looper.getMainLooper).postDelayed(() => guarded("Platform.after", f), math.max(0L, (seconds * 1000.0).toLong))
  }
  // A callback run on the main thread for the app (`later`, `after`): a throw out of it, which would reach the main
  // looper and end the process, caught, counted (`errorsSeen`) and told (`Errors.onCallbackThrow`), and the app goes
  // on; an OutOfMemoryError too, what failed to be allocated being nothing held. Only the VM's own breakdowns go on.
  private def guarded(where: String, f: () => Unit): Unit =
    try f() catch {
      case t: Throwable =>
        if (t.isInstanceOf[InternalError] || t.isInstanceOf[UnknownError]) throw t
        uncaught.incrementAndGet()
        everyui.error.Errors.callbackThrew(where, t)
    }

  /** A value kept across launches (the app's shared preferences), or "" when there is none. */
  def setting(name: String): String = Host.settings.getString(name, "")
  /** Keep `value` under `name`; "" forgets it. */
  def saveSetting(name: String, value: String): Unit = {
    val edit = Host.settings.edit()
    if (value.isEmpty) edit.remove(name) else edit.putString(name, value)
    edit.apply()
  }
  /** Keep `value` under `name` on disk before this returns ("" forgets it), where `saveSetting` writes it after: the
    * shared preferences' `commit`, for what must outlive a crash a moment later (a crash-loop counter). Whether it was
    * written. Run off the main thread where it can be, as it waits for the disk. */
  def saveSettingNow(name: String, value: String): Boolean =
    try {
      val edit = Host.settings.edit()
      if (value.isEmpty) edit.remove(name) else edit.putString(name, value)
      edit.commit()
    } catch { case t: Throwable => logError("The setting " + name + " was not written", t); false }

  /** A value that must not be readable off the device (a session's token), kept across launches encrypted under a
    * keystore key ([[Secrets]]), or "" when there is none. The keystore is asked the first time only, which can take
    * seconds on the main thread just after the device wakes: `secretThen` reads one without holding it. */
  def secret(name: String): String = Secrets.get(name)
  /** The secret kept under `name`, told to `got` on the main thread: at once where it has been read already, and
    * otherwise once it is opened off the main thread, so the keystore never holds the thread that draws. Asked at
    * launch for a secret the app will want, it has it ready. */
  def secretThen(name: String, got: String => Unit): Unit = Secrets.cached(name) match {
    case Some(value) if onDrawingThread() => got(value)
    case _ => offThread(() => {
      val value = Secrets.get(name)
      later(() => got(value))
    })
  }
  /** Keep `value` under `name`, sealed; "" forgets it. */
  def saveSecret(name: String, value: String): Unit = Secrets.put(name, value)

  /** The device's own store of documents (see [[everyui.store.Store]]). Files under the app's cache directory
    * rather than the settings, which hold a handful of small values and read the whole of themselves to do it.
    * Android empties a cache directory when it wants the room back, which is what a cache is for. */
  private def storeSafe(name: String): String =
    name.map(c => if (c.isLetterOrDigit || c == '.' || c == '-') c else '_')
  private def storeDir(space: String): java.io.File = {
    val dir = new java.io.File(everyui.activity.ServiceRuntime.context.getCacheDir, "everyui-store/" + storeSafe(space))
    dir.mkdirs()
    dir
  }
  private def storeFile(space: String, key: String): java.io.File =
    new java.io.File(storeDir(space), storeSafe(key) + ".json")

  def storeGet(space: String, key: String, got: Option[String] => Unit): Unit = got(
    try {
      val file = storeFile(space, key)
      if (!file.isFile) None
      else {
        val text = readUtf8(file)
        if (text.isEmpty) None else Some(text)
      }
    } catch { case _: Throwable => None })

  /** A file's text, by plain `java.io`: `java.nio.file` is Android 8's, and the store must keep documents back to 6. */
  private def readUtf8(file: java.io.File): String = {
    val in = new java.io.FileInputStream(file)
    try {
      val out = new java.io.ByteArrayOutputStream
      val buffer = new Array[Byte](8192)
      var n = in.read(buffer)
      while (n > 0) {
        out.write(buffer, 0, n)
        n = in.read(buffer)
      }
      new String(out.toByteArray, "UTF-8")
    } finally in.close()
  }

  private def writeUtf8(file: java.io.File, text: String): Unit = {
    val out = new java.io.FileOutputStream(file)
    try out.write(text.getBytes("UTF-8")) finally out.close()
  }

  def storePut(space: String, key: String, value: String, done: () => Unit): Unit = {
    try writeUtf8(storeFile(space, key), value)
    catch { case _: Throwable => () }
    done()
  }

  def storeDelete(space: String, key: String, done: () => Unit): Unit = {
    try storeFile(space, key).delete() catch { case _: Throwable => () }
    done()
  }

  def storeKeys(space: String, got: List[String] => Unit): Unit = got(
    Option(storeDir(space).listFiles()).getOrElse(Array.empty[java.io.File]).toList
      .map(_.getName).filter(_.endsWith(".json")).map(n => n.substring(0, n.length - 5)))

  def storeClear(space: String, done: () => Unit): Unit = {
    Option(storeDir(space).listFiles()).getOrElse(Array.empty[java.io.File])
      .foreach(f => try f.delete() catch { case _: Throwable => () })
    done()
  }

  /** Android's version, as its settings show it ("14", "9"). */
  def osVersion(): String = Option(android.os.Build.VERSION.RELEASE).getOrElse("")

  /** What this device calls itself: the name its owner gave it ("Bedroom TV") where there is one, and what it is
    * otherwise. The name is what a person picking a television out of a list is looking for. */
  def deviceName(): String = {
    val named =
      try Option(android.provider.Settings.Global.getString(Host.activity.getContentResolver, "device_name"))
        .map(_.trim).getOrElse("")
      catch { case _: Throwable => "" }
    if (named.nonEmpty) named else RenderNode.maker(android.os.Build.MANUFACTURER, android.os.Build.MODEL, true)
  }

  /** Android has text fields of its own. */
  def nativeInput(): Boolean = true
  /** Only a platform without text fields asks its keyboard for a value. */
  def editText(title: String, value: String, secure: Boolean, done: String => Unit): Unit = ()
  /** `editText` for a field asking for `autofill` (`Autofill.token`), and holding digits where `numeric` (a PIN, a
    * code), which say nothing more here. */
  def editField(title: String, value: String, secure: Boolean, autofill: String, numeric: Boolean,
                done: String => Unit): Unit = editText(title, value, secure, done)

  /** A registered face loads from the APK's `assets/fonts/` when first used. */
  def registerFont(face: Face): Unit = ()
  /** A colour emoji face for where the system has none (`Faces.colorEmoji`): the system draws its own here, so none
    * is taken. */
  def registerColorEmoji(face: Face): Boolean = false

  /** The window in the app's units: its pixels over `Host.scale` (the density times the size the app is drawn at), or
    * a pinned viewport over the size the app is drawn at. */
  def screenWidth(): Double =
    if (Host.viewportWidth > 0.0) Host.viewportWidth / everyui.theme.UiScale()
    else (windowPixels()._1 - Host.safe._1 - Host.safe._3).toDouble / Host.scale
  /** The window across in dp, before the size the app is drawn at (everyui.theme.UiScale), which the device's text
    * size is held to: its pixels over the density alone, or a pinned viewport. */
  def screenRoom(): Double =
    if (Host.viewportWidth > 0.0) Host.viewportWidth
    else (windowPixels()._1 - Host.safe._1 - Host.safe._3).toDouble / Host.density
  /** Less what the on-screen keyboard covers while it is up (Host.keyboard), so a field at the bottom (a composer) is
    * laid out above it; and both, less what the bars, a cutout and the corners take (`safeArea`). */
  def screenHeight(): Double =
    if (Host.viewportHeight > 0.0) Host.viewportHeight / everyui.theme.UiScale()
    else (windowPixels()._2 - Host.safe._2 - math.max(Host.safe._4, Host.keyboard)).toDouble / Host.scale
  /** The screen's safe area, in the app's units: what a phone's bars, its camera's cutout and its rounded corners take
    * from each edge (`Host.safe`), which the app is already laid out inside. None on a television. */
  def safeArea(): everyui.layout.Insets = everyui.layout.Insets(Host.safe._2 / Host.scale, Host.safe._3 / Host.scale,
    Host.safe._4 / Host.scale, Host.safe._1 / Host.scale)
  /** The whole window in the app's units, from the render root's top left, where it reaches past the safe area the app is
    * laid out in: a phone's or a tablet's, the same while a keyboard is up. None on a television, whose screen is the
    * window, or a pinned viewport. */
  def windowBox(): Option[everyui.spatial.Rect] =
    if (remoteNavigation() || Host.viewportWidth > 0.0) None
    else {
      val (wide, high) = windowPixels()
      Some(WindowBox.of(Host.safe._1.toDouble, Host.safe._2.toDouble, wide.toDouble, high.toDouble, Host.scale))
    }
  /** The app drawn `factor` times its size (everyui.theme.UiScale), over the density it is already scaled by. */
  def setUiScale(factor: Double): Unit = if (Hop.offThread) Hop(() => setUiScale(factor)) else Host.scaleRoot()

  /** Screen pixels to a layout unit: the window's real width over the width it is laid out in — the display's density,
    * or whatever a `--es viewport` launch set the layout to. */
  def pixelRatio(): Double = {
    val laid = screenWidth()
    if (laid > 0.0) (windowPixels()._1 - Host.safe._1 - Host.safe._3).toDouble / laid else 1.0
  }

  /** The window's size in pixels: Android 11's window metrics, and before them the display's real size — which, the
    * app being edge to edge and full screen, is the same thing. */
  private def windowPixels(): (Int, Int) =
    if (android.os.Build.VERSION.SDK_INT >= 30) {
      val bounds = Host.activity.getWindowManager.getCurrentWindowMetrics.getBounds
      (bounds.width, bounds.height)
    }
    else {
      val metrics = new android.util.DisplayMetrics
      Host.activity.getWindowManager.getDefaultDisplay.getRealMetrics(metrics)
      (metrics.widthPixels, metrics.heightPixels)
    }

  /** `--es freeze <seconds>` on the launch intent: step the animation that far on a virtual clock and stop
    * (tools/check.sh). Negative when absent. */
  def freezeSeconds(): Double = Host.freeze

  /** `--es name value` on the launch intent (or `--ei`, `--ez`: any extra that is text, a number or a Boolean, as
    * text), its data as "data" (`LaunchParams`), or "", as for a word `launchWords` says does not count. */
  def launchArg(name: String): String =
    LaunchParams.counted(launchParams(Host.activity.getIntent), launchWords).getOrElse(name, "")

  /** Which of the words a launch says count, by name (`path`, `data`, `debug`, the app's own), for `launchArg`, `onLaunch`
    * and what EveryUI itself reads (`freeze`, `viewport`, `debug` and the rest): every one until the app says otherwise.
    * Any app can launch this one with words of its own, and so can a page's `intent:` link, so a release says which it
    * answers. The activity reads some before the app runs: there it is `EveryUIActivity.launchWords`, overridden, that
    * says so, and sets this. (0.1.126)
    *
    * {{{
    *   class MainActivity extends EveryUIActivity {
    *     override def launchWords: String => Boolean = name => name == "path" || name == "data"
    *   }
    * }}} */
  @volatile var launchWords: String => Boolean = _ => true

  /** What `intent` says to the app (`LaunchParams.of`): its extras that are text, numbers or Booleans, and its data.
    * An extra that cannot be read (a Parcelable of a class this process does not have) is left out. */
  private[everyui] def launchParams(intent: android.content.Intent): Map[String, String] =
    if (intent == null) Map.empty
    else {
      import scala.jdk.CollectionConverters.*
      val extras = Option(intent.getExtras).toList.flatMap { bundle =>
        bundle.keySet.asScala.toList.flatMap(key =>
          try Option(bundle.get(key): Any).map(v => key -> v)
          catch { case _: Throwable => None })
      }.toMap
      LaunchParams.of(extras, Option(intent.getDataString))
    }

  /** Each launch that reaches the app once it is running, with what it was launched with: here an intent to the
    * running activity (`onNewIntent`, or an activity made anew in the running process for it) with extras or data, as
    * `launchParams` reads them. One with none (the launcher's icon again) is not one. `launchArg` reads the new
    * intent's from then on. Returns what stops it being told. */
  def onLaunch(f: Map[String, String] => Unit): () => Unit = {
    launchers = launchers :+ f
    () => launchers = launchers.filterNot(_ eq f)
  }

  /** Said by the activity for a new intent's string extras: those that count (`launchWords`), where any do. */
  def launched(params: Map[String, String]): Unit = {
    val counted = LaunchParams.counted(params, launchWords)
    if (counted.nonEmpty) launchers.foreach(f => f(counted))
  }

  private var launchers: List[Map[String, String] => Unit] = Nil

  /** Which of `ids`, Android package names, are installed here: only those the app's manifest names in its
    * `<queries>` can be seen from Android 11 on, the rest read as absent. */
  def installedApps(ids: List[String]): List[String] = ids.filter { id =>
    try {
      Host.activity.getPackageManager.getApplicationInfo(id, 0)
      true
    }
    catch {
      case _: Throwable => false
    }
  }

  /** The Jellyfin, Emby and Plex servers on the local network that answer within `seconds` ([[MediaServerSearch]]),
    * heard by `found` on the UI thread. */
  def findMediaServers(seconds: Double, found: List[everyui.MediaServer] => Unit): Unit =
    MediaServerSearch.find(seconds, found)

  /** Finish the activity (a demo that is done); the process follows (EveryUIActivity.onDestroy). */
  def quit(): Unit = Host.activity.finish()

  /** `millis` since the epoch as local `yyyy-MM-dd HH:mm:ss`. */
  def localDateTime(millis: Long): String = localFormat.get.apply(millis, zone())

  private val localFormat = new ThreadLocal[LocalFormat] {
    override def initialValue(): LocalFormat = new LocalFormat
  }

  /** How far the device's clock is ahead of UTC at `millis`, in milliseconds (everyui.date.LocalClock keeps it). */
  def zoneOffset(millis: Long): Long = zone().getOffset(millis).toLong

  /** The first moment after `millis` the zone's offset changes, from its rules (Android 8 on); Long.MaxValue where it
    * never does, and `millis` where this cannot say (LocalClock checks a span at its ends instead). */
  def zoneChangeAfter(millis: Long): Long = ZoneWatch.changeAfter(zone().getID, millis)

  // the default zone, kept: TimeZone.getDefault is a synchronized copy each time. Read again by `timeZone` and as
  // Android says the zone changed (ZoneWatch)
  @volatile private var zoneNow: java.util.TimeZone = null

  private def zone(): java.util.TimeZone = {
    val z = zoneNow
    if (z != null) z
    else {
      val now = java.util.TimeZone.getDefault
      zoneNow = now
      now
    }
  }

  private[render] def zoneChanged(): Unit = zoneNow = null

  /** No page to be served from: an app names its server (`--es live`). */
  def webSocketOrigin(): String = ""
  /** Where this app's server is, to resolve its relative URLs against: nothing here comes from a server, so what the app
    * set as the setting "everyui.origin" ("https://example.com"), else "". */
  def origin(): String = setting("everyui.origin")

  /** The frozen frame is complete. The check reads it from logcat and screenshots the device itself. */
  def frozen(): Unit = ()

  /** Called whenever the root changes size (a rotation, a resized window). */
  /** Every key the activity sees, by the web's name, pressed or released. */
  def onKey(f: (String, Boolean) => Boolean): Unit = Host.key = (name: String, pressed: Boolean) => {
    // a press timed to the frame that answers it, where it is measured
    if (pressed && everyui.perf.Perf.on) everyui.perf.Perf.keyed()
    f(name, pressed)
  }
  /** The modifiers held with the key being reported (a keyboard's; a remote holds none), as the activity reads them. */
  def modifiers(): everyui.event.Modifiers = Host.modifiers
  /** What Alt makes of the key being reported, on a keyboard's letter or digit (`Host.optionOf`). */
  def optionKey(): everyui.event.OptionKey = Host.option
  /** The button of the pointer event being reported: 0 the primary (a finger), 1 the middle, 2 the secondary. */
  /** Which of the platform's pointer events is being reported, the same for each component one climbs through: not
    * told here (-1), so a moment's time stands for it (`Pointer.blocks`). */
  def pointerEvent(): Long = -1L
  def pointerButton(): Int = Host.pointerButton
  /** Whether the pointer event being reported is a finger (or a stylus) on the screen (`PointerEvent.finger`). */
  def pointerFinger(): Boolean = Host.pointerFinger
  /** The embed the key being reported is meant for, "" for none: the one whose web view has the focus
    * (`Host.embedded`, as the activity reads it; never for Back, which is the app's). */
  def keyEmbed(): String = Host.embedded
  /** Whether the key being reported is one held down repeating: a press whose repeat count is past 0. */
  def keyRepeat(): Boolean = Host.repeat
  /** Whether the key being reported belongs to an input method composing words: never, since a keyboard on the screen
    * composes through the field itself and sends no keys for it. */
  def keyComposing(): Boolean = false
  /** Shortcuts are made with Ctrl on Android. */
  def commandKey(): Boolean = false

  /** `f` told as the window changes size, and as the on-screen keyboard comes, goes or changes height. */
  def onResize(f: () => Unit): Unit = {
    Host.root.addOnLayoutChangeListener((_, l, t, r, b, oldL, oldT, oldR, oldB) =>
      if (r - l != oldR - oldL || b - t != oldB - oldT) f()
    )
    Host.keyboardMoved = Host.keyboardMoved :+ f
  }

  /** A number from 0 up to 1, at random. */
  def random(): Double = math.random()
  def sqrt(x: Double): Double = math.sqrt(x)
  def pow(x: Double, y: Double): Double = math.pow(x, y)
  def sin(x: Double): Double = math.sin(x)
  def cos(x: Double): Double = math.cos(x)

  /** A site-absolute asset path (`/images/icon.png`) is that path inside the APK's assets. */
  /** A site-absolute path (`/images/icon.png`, `/api/portrait/3`): the APK's asset at that path where it holds one,
    * else the app's server's (`Host.address`). */
  def resolvePath(path: String): String = if (path.startsWith("/")) Host.address(path) else path

  /** Decode `uri` and report its natural size (an SVG's own, `Host.natural`), 0 x 0 where it cannot be had or
    * decoded. */
  def loadImage(uri: String, loaded: (Double, Double) => Unit): Unit = Host.bitmapThen(uri)(b =>
    if (b == null) {
      // one the server says is not there is asked again only a few times (`everyui.image.PictureLoad`)
      if (Host.notThere(uri)) everyui.image.PictureLoad.missing(uri)
      Host.refusal(uri).foreach(s => everyui.image.PictureLoad.refused(uri, s))
      Host.reason(uri).foreach(why => everyui.image.PictureLoad.refusedAs(uri, why))
      loaded(0.0, 0.0)
    }
    else {
      val (w, h) = Host.natural(uri, b)
      loaded(w, h)
    })

  /** The picture at `uri` as `across` by `down` cells, each its average colour (0xRRGGBB, row by row): what words over
    * it are judged against (`everyui.access.Access`). Scaled to eight times as fine and each cell's pixels averaged,
    * so a star does not make a cell. Nothing where it will not load. */
  def pictureCells(uri: String, across: Int, down: Int, read: List[Int] => Unit): Unit =
    Host.bitmapThen(uri)(b => if (b == null) read(Nil) else {
      val (w, h) = (across * 8, down * 8)
      val small = Bitmap.createScaledBitmap(b, w, h, true)
      val px = new Array[Int](w * h)
      small.getPixels(px, 0, w, 0, 0, w, h)
      if (!(small eq b)) small.recycle()
      read((0 until across * down).toList.map { cell =>
        val (cx, cy) = (cell % across, cell / across)
        var (r, g, bl) = (0, 0, 0)
        for (j <- 0 until 8; i <- 0 until 8) {
          val argb = px((cy * 8 + j) * w + cx * 8 + i)
          r += (argb >> 16) & 0xff
          g += (argb >> 8) & 0xff
          bl += argb & 0xff
        }
        ((r / 64) << 16) | ((g / 64) << 8) | (bl / 64)
      })
    })

  /** Bundled faces load synchronously from the APK. */
  def loadFont(family: String, weight: Int, loaded: () => Unit): Unit = {
    Host.typeface(Faces(family, weight))
    loaded()
  }

  def whenFontsReady(f: () => Unit): Unit = f()

  /** Run `tick` once per display frame. */
  /** Frames on demand (`everyui.task.Frames`): the app asks for each frame it needs, and the Choreographer calls on
    * it for none while nothing moves or changes. */
  def framesOnDemand(): Boolean = true
  /** `f` once, on the next display frame, on the main thread whatever thread asks. A Choreographer is a thread's own:
    * asked for on a thread without a Looper (OkHttp's, a pool's) it throws, and on one with a Looper the frame goes
    * to that thread's, and is lost with it. Either left the frame loop waiting on a frame that never came. */
  def nextFrame(f: () => Unit): Unit = onMainFrame(new Choreographer.FrameCallback {
    override def doFrame(frameTimeNanos: Long): Unit = f()
  })
  def animate(tick: () => Unit): Unit = onMainFrame(new Choreographer.FrameCallback {
    override def doFrame(frameTimeNanos: Long): Unit = {
      tick()
      Choreographer.getInstance.postFrameCallback(this)
    }
  })

  private lazy val mainHandler = new android.os.Handler(android.os.Looper.getMainLooper)
  /** How many frames were asked for off the main thread, the first few logged with where from. */
  private var offMain = 0

  private def onMainFrame(callback: Choreographer.FrameCallback): Unit =
    if (android.os.Looper.myLooper() eq android.os.Looper.getMainLooper) Choreographer.getInstance.postFrameCallback(callback)
    else {
      // what woke the loop changed what is drawn off the main thread, which Android does not allow: said, so it is found
      offMain += 1
      if (offMain <= 5) log("frames: woken off the main thread, the frame asked for there: " + new WokeFrom)
      mainHandler.post(() => Choreographer.getInstance.postFrameCallback(callback))
    }
}

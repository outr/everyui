package everyui.render

import everyui.font.{Face, Faces}
import everyui.PlatformKind
import everyui.event.PointerKind
import everyui.qt.{Abi, Host, Ids, Settings}

/** **The one invention.** The abstract render node, Qt edition: a widget of the Qt layer's (everyui_qt.cpp, behind the
  * C ABI in everyui.h), known by its number, behind the get/set/append surface `Prop` is built against. A box is an
  * EuiBox, words an EuiText laid out by QTextLayout, a picture an EuiImage, a field a QLineEdit, a box of lines a
  * QPlainTextEdit, a player Qt Multimedia's.
  *
  * The shared UI layer names only this type; every backend's has the same signature, chosen by source root at compile
  * time. Every method takes explicit parens. */
class RenderNode(val sg: Long, val kind: Int) {
  private var left: Double = 0.0
  private var top: Double = 0.0
  private def text: Boolean = kind == Ids.Text
  private def field: Boolean = kind == Ids.Field || kind == Ids.Secret || kind == Ids.Area
  private def player: Boolean = kind == Ids.Video || kind == Ids.Audio
  // the size the app gave it, -1 for none; whether its words wrap at a width (setWhiteSpace), and where words with no
  // width of their own wrap, kept to their box (setTextLimit), 0 for nowhere
  private var explicitWidth: Double = -1.0
  private var explicitHeight: Double = -1.0
  private var wrapping: Boolean = false
  private var wrapLimit: Double = 0.0
  // the face and its size, and the line the app asked for (setLineHeight, 0 for the face's own)
  private var fontFamily: String = ""
  private var fontWeight: Int = 400
  private var fontSize: Double = 0.0
  private var italic: Boolean = false
  private var ownLineHeight: Double = 0.0
  // the cut the layer makes as it draws the words (setTextCut), as last asked: "" for none
  private var cutAsked: String = ""
  private var released: Boolean = false

  private def f64(prop: Int, v: Double): Unit = Abi.eui_set_f64(sg, prop, v)
  private def i32(prop: Int, v: Int): Unit = Abi.eui_set_i32(sg, prop, v)
  private def flag(prop: Int, on: Boolean): Unit = Abi.eui_set_i32(sg, prop, if (on) 1 else 0)
  private def words(prop: Int, s: String): Unit = Host.setStr(sg, prop, s)

  def getText(): String = Host.getStr(sg, Ids.TextP)
  def setText(text: String): Unit = words(Ids.TextP, text)

  def getX(): Double = left
  def setX(x: Double): Unit = {
    left = x
    f64(Ids.X, x)
  }

  def getY(): Double = top
  def setY(y: Double): Unit = {
    top = y
    f64(Ids.Y, y)
  }

  /** Radians, clockwise, about the node's own centre: drawn so by its effect (EuiEffect). */
  def getRotation(): Double = rotation
  def setRotation(radians: Double): Unit = {
    rotation = radians
    f64(Ids.Rotation, radians)
  }
  private var rotation: Double = 0.0

  /** Drawn larger or smaller about its own centre. */
  def setScale(factor: Double): Unit = f64(Ids.Scale, factor)

  def setFontSize(size: Double): Unit = {
    fontSize = size
    f64(Ids.FontSize, size)
    line()
  }

  /** `"#rrggbb"` or `"#rrggbbaa"`. */
  def setColor(hex: String): Unit = words(Ids.Color, hex)

  /** A bundled face (`assets/fonts/`, registered with Qt at launch) by family and CSS weight, size in pixels: the file
    * Faces chooses for them, its italic where the words are slanted and one is registered (Faces.italic); with no
    * family, the system's face at that weight. */
  def setFont(family: String, weight: Int, size: Double): Unit = {
    fontFamily = family
    fontWeight = weight
    fontSize = size
    face()
  }

  private def face(): Unit = {
    val slanted = if (italic && fontFamily.nonEmpty) Faces.italic(fontFamily, fontWeight) else None
    val chosen = if (fontFamily.isEmpty) None else Some(slanted.getOrElse(Faces(fontFamily, fontWeight)))
    val family = chosen.map(_.family).getOrElse("")
    val weight = chosen.map(_.weight).getOrElse(fontWeight)
    // (words' and a field's face and line at once, laid out again once)
    if (text || field) {
      val (height, baseline) = lineOf()
      Abi.eui_set_font(sg, family, weight, fontSize, if (italic && slanted.isEmpty) 1 else 0, height, baseline)
    }
    else {
      words(Ids.FontFamily, family)
      i32(Ids.FontWeight, weight)
      if (fontSize > 0.0) f64(Ids.FontSize, fontSize)
      flag(Ids.Italic, italic && slanted.isEmpty)
    }
  }

  // a line of words that do not wrap as tall as the face's shared line (everyui.font.Face: what every backend lays such
  // a line out by), its baseline where that line has it; words that wrap at the face's own spacing, as JavaFX lays out a
  // paragraph; and either at the line the app asked for, where it asked
  private def line(): Unit = if (text || field) {
    val (height, baseline) = lineOf()
    f64(Ids.LineHeight, height)
    f64(Ids.Baseline, baseline)
  }
  // the line's height and baseline as `line` sets them
  private def lineOf(): (Double, Double) = {
    val face = if (wrapping) None else Some(Faces(fontFamily, fontWeight))   // (Open Sans's line for no family, as on JavaFX)
    (if (ownLineHeight > 0.0) ownLineHeight else face.filter(_ => fontSize > 0.0).map(_.lineHeight(fontSize)).getOrElse(0.0),
      if (ownLineHeight > 0.0) 0.0 else face.filter(_ => fontSize > 0.0).map(_.baseline(fontSize)).getOrElse(0.0))
  }

  /** Always: a node here is measured where it is (only the web's are measured in batches). */
  def onPage: Boolean = true

  /** Words are as wide as the app made them; else as they are whole, or as the width they wrap at where they pass it
    * (`setTextLimit`); words the layer cut (`setTextCut`) as it drew them, read from it. Anything else is as wide as it
    * was made. */
  def getWidth(): Double =
    if (explicitWidth >= 0.0) explicitWidth
    else if (!text) 0.0
    else if (cutAsked.nonEmpty) Abi.eui_get_f64(sg, Ids.DrawnWidth)   // (as the layer cut them: setTextCut)
    else {
      val whole = textWidth()
      if (wrapping && wrapLimit > 0.0 && whole > wrapLimit) wrapLimit else whole
    }
  /** How wide the words are whole, on their lines, whatever width the node is given: as QTextLayout lays them out. */
  def textWidth(): Double = if (text) Host.measure(sg, -1.0)._1 else 0.0
  def getSize(): (Double, Double) = (getWidth(), getHeight())
  /** Words are as tall as the app made them; wrapping at a width (their own, or the limit they are held to), as tall
    * as their lines are there; else their lines at the face's line each. */
  def getHeight(): Double =
    if (explicitHeight >= 0.0) explicitHeight
    else if (!text) 0.0
    else if (cutAsked.nonEmpty) Abi.eui_get_f64(sg, Ids.DrawnHeight)
    else if (wrapping && (explicitWidth > 0.0 || wrapLimit > 0.0))
      math.ceil(Host.measure(sg, if (explicitWidth > 0.0) explicitWidth else wrapLimit)._2)
    else if (wrapping) math.ceil(Host.measure(sg, -1.0)._2)   // words that wrap measure in whole pixels, as JavaFX's do
    else Host.measure(sg, -1.0)._2

  def append(child: RenderNode): Unit = Abi.eui_append(sg, child.sg)
  def insert(child: RenderNode, index: Int): Unit = Abi.eui_insert(sg, child.sg, index)

  /** Detach from the parent, if attached. */
  def remove(): Unit = Abi.eui_remove(sg)

  /** Done with for good (`Component.dispose`): the library deletes its widget, and what heard it is forgotten. A
    * write that comes after it reaches no node and does nothing. */
  def dispose(): Unit = if (!released) {
    released = true
    if (player) releaseMedia()
    if (guest.nonEmpty) releaseEmbed()
    if (webPage.nonEmpty) releaseWeb()
    letGo.foreach(f => f())
    letGo = Nil
    Platform.embedNames.remove(sg)
    Host.forget(sg)
    Abi.eui_node_free(sg)
  }

  // ---- media: Qt Multimedia's QMediaPlayer (FFmpeg underneath: HLS, files, every common codec), its video drawn by
  // the node, its subtitles handed to EveryUI to draw (the cues), where the build has everyui-qt-media (`QtMedia`);
  // else a box whose source fails at once ----
  /** Headers the player sends: Qt Multimedia's player takes none of its own, so the address carries what it needs. */
  def setMediaHeaders(headers: Map[String, String]): Unit = ()
  // of a server held to a key, which a video is refused from here, and of a player that cannot be told
  def setMediaReaches(reaches: Option[String => Boolean]): Unit = ()
  def setMediaRetries(on: Boolean): Unit = ()
  def setMediaSource(url: String): Unit = {
    words(Ids.MediaSource, if (url.isEmpty) "" else Platform.address(url))
  }
  def setMediaStart(seconds: Double): Unit = f64(Ids.MediaStart, seconds)
  /** Subtitles beside the file's own: Qt Multimedia opens one source at a time, so they are not offered here. */
  def setMediaSidecars(sidecars: List[everyui.component.MediaSidecar]): Unit = ()
  def setMediaPlaying(playing: Boolean): Unit = flag(Ids.MediaPlaying, playing)
  def setMediaLoop(loop: Boolean): Unit = flag(Ids.MediaLoop, loop)
  def setMediaMuted(muted: Boolean): Unit = flag(Ids.MediaMuted, muted)
  /** 0 to 1. */
  def setMediaVolume(volume: Double): Unit = f64(Ids.MediaVolume, volume)
  def setMediaRate(rate: Double): Unit = f64(Ids.MediaRate, rate)
  def mediaRates(): Boolean = QtMedia.found.nonEmpty
  /** Whether the media has enough in hand to play to its end without stopping: the player fetches as it plays. */
  def mediaPlaysThrough(): Boolean = true
  def setMediaCenterMix(db: Double): Unit = ()
  def mediaCenterMixes(): Boolean = false
  def mediaCenterMixing(): Boolean = false
  def setMediaAids(clarity: Double, night: Double): Unit = ()
  def mediaAidsSupported(): Boolean = false
  def mediaAidsHeard(): Boolean = false
  def setMediaBuffering(named: String): Unit = ()
  def setMediaCached(cached: Boolean): Unit = ()
  /** Waiting for something to play: opening, or buffering with the playhead standing still. */
  def mediaBuffering(): Boolean = Abi.eui_get_f64(sg, Ids.MediaWaiting) != 0.0
  def mediaBandwidth(): Long = 0L
  def mediaSize(): (Double, Double) = (Abi.eui_get_f64(sg, Ids.MediaVideoWidth), Abi.eui_get_f64(sg, Ids.MediaVideoHeight))
  /** The subtitles' words now, as the player reads them from the chosen track; EveryUI draws them. */
  def mediaCues(): String = Abi.eui_media_info(sg, 0)
  def mediaCueList(): List[everyui.component.MediaCue] = Nil
  def mediaRetry(): Option[everyui.component.MediaRetry] = None
  def setNowPlaying(about: everyui.component.NowPlaying): Unit = ()
  def setMediaSpectrum(on: Boolean): Unit = ()
  def mediaBands(): List[Double] = Nil
  /** Whether it plays on in a corner of the screen while the app shows something else: never of a player here. */
  def mediaInCorner(): Boolean = false

  // ---- a page of the web: Qt WebEngine's, where the build has everyui-qt-web (`WebPage`, Platform.webViews); else
  // an empty box ----
  private[render] var webPage: Option[WebPage] = None
  def setWebSource(url: String): Unit = webPage.foreach(_.source(url))
  // what the page shows, told as it comes (WebView.painted, loaded): by Qt WebEngine's load alone, which says no first
  // paint; where the build has no engine, nothing is told and the view takes both as true at once
  def webReportsLoads(): Boolean = webPage.nonEmpty
  def onWebPainted(f: () => Unit): Unit = ()
  def onWebLoaded(f: () => Unit): Unit = webPage.foreach(_.onLoaded(f))
  def setWebGround(ground: everyui.Color): Unit = webPage.foreach(_.ground(ground))
  def setWebAgent(agent: String): Unit = webPage.foreach(_.agent(agent))
  def setWebSandbox(flags: Option[Set[String]]): Unit = webPage.foreach(_.sandbox(flags))
  def setWebClear(clear: Boolean): Unit = webPage.foreach(_.clear(clear))
  def runWebScript(script: String): Unit = webPage.foreach(_.run(script))
  def onWebMessage(f: String => Unit): Unit = webPage.foreach(_.hear(f))
  def setWebHearSandboxed(on: Boolean): Unit = webPage.foreach(_.hearSandboxed(on))
  def askWeb(id: Int, request: String): Boolean = webPage.exists(_.ask(id, request))
  def onWebReply(f: (Int, String) => Unit): Unit = webPage.foreach(_.onReply(f))
  def onWebFrameMessage(f: Option[(String, String) => Unit]): Unit = webPage.foreach(_.onFrames(f))
  def onWebDownload(f: everyui.component.WebDownload => Unit): Unit = webPage.foreach(_.onDownload(f))
  def onWebAddress(f: String => Unit): Unit = webPage.foreach(_.onAddress(f))
  // whether its page has the keyboard (WebView.focusedPage), told as the engine's view takes the focus or loses it
  def onWebFocus(f: () => Unit): Unit = webPage.foreach(_.onFocus(f))
  def webHasFocus(): Boolean = webPage.exists(_.focused)
  // the page given the keyboard (WebView.focusPage); Qt takes it back itself, as its focus moves or a press is elsewhere
  def webTakesFocus(): Boolean = webPage.nonEmpty
  def focusWeb(on: Boolean): Unit = if (on) webPage.foreach(_.focus())
  def setWebStopAt(f: Option[String => Boolean]): Unit = webPage.foreach(_.stopAt(f))
  // (Qt WebEngine always has a profile to give: `refused` is never told)
  def setWebFresh(on: Boolean, refused: String => Unit): Unit = webPage.foreach(_.fresh(on))
  // ---- a rich document's editing surface: none here (Platform.richEditing); the editor edits its Markdown ----
  def setRichDoc(doc: everyui.rich.RichDoc, selection: everyui.rich.RichRange): Unit = ()
  def setRichLook(look: everyui.rich.RichLook, placeholder: String, readOnly: Boolean): Unit = ()
  def setRichGhost(at: everyui.rich.RichPos, lines: List[String]): Unit = ()
  def onRichInput(f: everyui.rich.RichInput => Unit): Unit = ()
  def onRichKeys(f: everyui.event.KeyEvent => Boolean): Unit = ()
  def onRichHeight(f: Double => Unit): Unit = ()
  def focusRich(selection: everyui.rich.RichRange): Unit = ()
  def richSelection(): Option[everyui.rich.RichRange] = None
  def releaseWeb(): Unit = {
    webPage.foreach(_.release())
    webPage = None
  }

  /** What lets go of something drawn in this node apart from it as it is disposed (a call's picture: QtCalls). */
  private[render] var letGo: List[() => Unit] = Nil

  // ---- an embed (everyui.component.Embed, Nodes.embed): a web guest in a web view of its own, where the build has
  // Qt WebEngine (`WebGuest`); else its fallback shows ----
  private[render] var guest: Option[WebGuest] = None
  def embedId(): String = guest.map(_.id).getOrElse("")
  def embedRuntime(): String = guest.map(_.id).getOrElse("")
  def embedSend(message: String): Unit = guest.foreach(_.send(message))
  def onEmbedMessage(f: String => Unit): Unit = guest.foreach(_.hear(f))
  def focusEmbed(on: Boolean): Unit = guest.foreach(_.focus(on))
  def onEmbedFocus(f: Boolean => Unit): Unit = guest.foreach(_.onFocus(f))
  def releaseEmbed(): Unit = {
    guest.foreach(_.release())
    guest = None
  }

  /** What to hear and read this in: the first audio track in `audio`'s language, and subtitles in `text`'s, chosen as
    * the tracks are known. */
  def setMediaLanguages(audio: String, text: String): Unit = {
    wantText = text.trim
    words(Ids.MediaLanguages, everyui.component.MediaTrack.languageTag(audio.trim) + " ")
  }
  private var wantText = ""

  /** The tracks the player found: its audio, video and subtitles. */
  def mediaTracks(): List[everyui.component.MediaTrack] =
    Abi.eui_media_tracks(sg).split('\n').toList.filter(_.nonEmpty).map { line =>
      val p = line.split("\t", -1)
      everyui.component.MediaTrack(p(1), p(0), p.lift(2).getOrElse(""), p.lift(3).getOrElse(""), p.lift(4).getOrElse(""))
    }
  // the text language asked for, from the tracks it turned out to have; without one found there, the captions as the
  // app chose them, else as the device has them (none on a Linux desktop)
  private def chooseText(): Unit = {
    val tracks = mediaTracks()
    val tag = everyui.component.MediaTrack.languageTag(wantText)
    val asked =
      if (wantText.isEmpty || textChosen) None
      else tracks.find(t => t.kind == "text" && everyui.component.MediaTrack.languageTag(t.language) == tag)
    asked match {
      case Some(t) => words(Ids.MediaTrack, "text " + t.id)
      case None => showCaptions(tracks)
    }
  }
  private def showCaptions(tracks: List[everyui.component.MediaTrack]): Unit = {
    val choice =
      if (textChosen) everyui.component.TextChoice.fromTrack(Some(textChoice))
      else everyui.component.TextChoice.TextFromDevice
    val id = everyui.text.Captions.choose(choice, CaptionAccess.device(), tracks).getOrElse("")
    words(Ids.MediaTrack, "text " + (if (id.isEmpty) "off" else id))
  }
  private var textChosen = false
  private var textChoice = ""
  /** What the player decoded: the sound's and the picture's codecs, the sound tracks, and the last failure. */
  def mediaDiagnostics(): everyui.component.MediaDiagnostics = everyui.component.MediaDiagnostics(
    Abi.eui_media_info(sg, 2), Abi.eui_media_info(sg, 3),
    mediaTracks().filter(_.kind == "audio").map(_.name).mkString(", "), Abi.eui_media_info(sg, 1))
  /** A track to hear or read, by its id ("" reads none). The text track chosen is the app's choice from then on. */
  def selectMediaTrack(kind: String, id: String): Unit =
    if (kind == "text") {
      textChosen = true
      textChoice = id
      showCaptions(mediaTracks())
    }
    else if (id.nonEmpty) words(Ids.MediaTrack, kind + " " + id)
  def setMediaText(choice: everyui.component.TextChoice): Unit = choice match {
    case everyui.component.TextChoice.TextFromDevice =>
      textChosen = false
      textChoice = ""
      showCaptions(mediaTracks())
    case other => selectMediaTrack("text", everyui.component.TextChoice.asTrack(other).getOrElse(""))
  }
  def setMediaCover(cover: Boolean): Unit = flag(Ids.MediaCover, cover)
  def setMediaDirect(direct: Boolean): Unit = ()
  def setMediaEffect(effect: Boolean): Unit = ()
  def getMediaPosition(): Double = Abi.eui_get_f64(sg, Ids.MediaPosition)
  def getMediaDuration(): Double = Abi.eui_get_f64(sg, Ids.MediaDuration)
  def seekMedia(seconds: Double): Unit = f64(Ids.MediaPosition, seconds)
  /** The player's news: `ready`, `ended`, `error`, and `cues` as its subtitles change; the text track is chosen as it is
    * ready and as its tracks are found. */
  def onMediaEvent(f: String => Unit): Unit = Host.listen(sg, Ids.Media, e => {
    if (e == "ready" || e == "tracks") chooseText()
    if (e != "tracks") f(e)
  })
  def releaseMedia(): Unit = words(Ids.MediaSource, "")

  def setWidth(width: Double): Unit = {
    explicitWidth = width
    f64(Ids.Width, width)
  }
  def setHeight(height: Double): Unit = {
    explicitHeight = height
    f64(Ids.Height, height)
  }

  /** `"#rrggbb"`, or `""` for transparent. */
  def setBackgroundColor(hex: String): Unit = words(Ids.Background, hex)
  def setRadius(radius: Double): Unit = f64(Ids.Radius, radius)

  /** Whether the pointer is over it as what is under a still one moves: the platform's enter and leave alone here. */
  def onOver(told: Boolean => Unit): Unit = ()
  def watchesOnly(kind: PointerKind, only: Boolean): Unit = ()
  /** A pointer event of `kind`, in the window's coordinates, bubbling up from the widget under the pointer. */
  def onPointer(kind: PointerKind, f: (Double, Double) => Unit): Unit = {
    val event = kind.toString match {
      case "Down" => Ids.Down
      case "Up" => Ids.Up
      case "Click" => Ids.Click
      case "Move" => Ids.Move
      case "Enter" => Ids.Enter
      case "Leave" => Ids.Leave
      case "Wheel" => Ids.Wheel
      case "Menu" => Ids.Menu
      case _ => -1
    }
    if (event > 0) Host.listenPointer(sg, event, (x, y) => f(Host.pointerUnscaled(x), Host.pointerUnscaled(y)))
  }

  /** The shared ScrollContainer shifts the content; the node only clips. */
  def setScrollable(vertical: Boolean, horizontal: Boolean): Unit = ()
  def setScrollLeft(x: Double): Unit = ()
  def onScrolled(f: () => Unit): Unit = ()
  def setLeftToRight(): Unit = ()
  def setScrollbarColor(hex: String): Unit = ()
  def setScrollbarShown(shown: Boolean): Unit = ()
  /** The shared ScrollContainer turns a wheel turned down over a rail along it (`wheelAlong`): nothing for the node. */
  def setWheelAlong(on: Boolean): Unit = ()
  def setCulled(culled: Boolean, found: () => Unit): Unit = ()
  /** Its ends faded to clear over `start` and `end` pixels (its left and right, or its top and bottom), showing what is
    * behind: drawn through a gradient mask over the widget (EuiEffect). */
  def setEdgeFade(horizontal: Boolean, start: Double, end: Double): Unit =
    words(Ids.Fade, if (start <= 0.0 && end <= 0.0) "" else (if (horizontal) "1 " else "2 ") + start.toString + " " + end.toString)
  def setScrollTop(y: Double): Unit = ()
  /** How far the node has scrolled its own overflow: a box of lines its words (`InputView.scrolled`; down by its lines,
    * each a line's height); nothing else, where the ScrollContainer shifts the content. */
  def scrolled(horizontal: Boolean): Double =
    if (kind != Ids.Area) 0.0 else Abi.eui_get_f64(sg, if (horizontal) Ids.ScrolledX else Ids.ScrolledY)
  def scrollSmoothly(to: Double, horizontal: Boolean): Unit = ()
  def setVisible(visible: Boolean): Unit = flag(Ids.Visible, visible)
  def setLaidOutHidden(on: Boolean): Unit = ()
  def setOpacity(opacity: Double): Unit = f64(Ids.Opacity, opacity)
  /** Cut to its box: a widget's children are, always; and its rounded corners cut too, where it has them. */
  def setClip(width: Double, height: Double): Unit = flag(Ids.Clip, true)
  def setBoxClip(on: Boolean, width: Double, height: Double): Unit = flag(Ids.Clip, on)
  def setTooltip(text: String): Unit = words(Ids.Tooltip, text)
  def textWidthGuess(): Double = -1.0
  /** What shows its name, and its description, on the screen: AT-SPI's labelled-by and described-by relations (and on
    * the other node label-for and description-for). */
  def setLabelledBy(label: Option[RenderNode]): Unit = words(Ids.LabelledBy, label.map(_.sg.toString).getOrElse(""))
  def setDescribedBy(by: Option[RenderNode]): Unit = words(Ids.DescribedBy, by.map(_.sg.toString).getOrElse(""))
  /** What a screen reader hears of it after its name: its accessible description, with "unavailable" while out of use
    * and "busy" while it is being updated, as the JavaFX desktop says them. */
  def setDescription(text: String): Unit = {
    help = text
    sayHelp()
  }
  private var help = ""
  private var busyNow = false
  private var outOfUse = false
  private var invalidNow = false
  private def sayHelp(): Unit = words(Ids.Description, List(if (outOfUse) everyui.i18n.Words.unavailable else "", help,
    if (busyNow) everyui.i18n.Words.busy else "").filter(_.nonEmpty).mkString(". "))
  /** A wrong value: AT-SPI's own invalid state. */
  def setInvalid(on: Boolean): Unit = {
    invalidNow = on
    sayState()
  }
  def setUpdating(on: Boolean): Unit = {
    busyNow = on
    sayHelp()
    sayState()
  }

  def setPositionType(name: String): Unit = ()

  /** `"normal"`, `"pre-wrap"` and `"pre-line"` wrap words at their width (their own, or the limit they are held to);
    * anything else keeps the lines they were written with. A box of lines: "pre" and "nowrap" keep each line whole. */
  def setWhiteSpace(value: String): Unit =
    if (text) {
      wrapping = value == "normal" || value == "pre-wrap" || value == "pre-line"
      flag(Ids.Wrap, wrapping)
      line()
      if (!wrapping && wrapLimit > 0.0) {
        wrapLimit = 0.0
        f64(Ids.WrapLimit, 0.0)
      }
    }
    else if (kind == Ids.Area) flag(Ids.Wrap, value != "nowrap" && value != "pre")
  /** How many columns apart a tab's stops are in its words. */
  def setTabSize(columns: Int): Unit = i32(Ids.TabSize, math.max(1, math.min(16, columns)))

  /** The picture the node draws, or none: the last one asked for, never one that came after another was. A file of
    * the app's once a thread of the layer's has decoded it; one from the network once it has come and been decoded
    * (`Pictures`). */
  def setImageSource(uri: String): Unit = {
    pictured.ask(uri)
    if (uri.isEmpty) words(Ids.ImageP, "")
    // (one that fails leaves the one drawn before it, and is told)
    else Pictures.shown(uri)(name => if (!released && drawn.came(uri, name.nonEmpty)) words(Ids.ImageP, name))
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
  /** Whether its picture moves, where it has more than one frame (an animated GIF, a WebP where Qt's plugin is): played by
    * the layer itself while the node is seen, each frame decoded off the thread that draws at the size it is drawn; off,
    * it keeps the frame it shows, and goes on from there. */
  def setImagePlaying(on: Boolean): Unit = flag(Ids.ImagePlaying, on)
  /** Whether its picture is smoothed as it is drawn larger than it is, or each of its pixels a square. */
  def setImageSmooth(on: Boolean): Unit = flag(Ids.ImageSmooth, on)
  /** `f` told whether the picture drawn has more than one frame to play: at once, then as that changes. */
  def hearImageMoves(f: Boolean => Unit): Unit = {
    Host.onNodeEvent(sg, Ids.PictureMoves, (moves, _, _) => f(moves != 0.0))
    f(Abi.eui_get_i32(sg, Ids.ImageMoves) != 0)
  }
  /** The picture in one colour (`"#rrggbb"`), its transparency kept, or as it is for `""`. */
  def setTint(hex: String): Unit = words(Ids.Tint, hex)

  def setTouchDrags(on: Boolean): Unit = ()
  /** Drawn past the edges of the screen, to the window's: there is nothing past them here (`Platform.windowBox`). */
  def setPastScreen(on: Boolean): Unit = ()
  def setTouchScrolls(on: Boolean): Unit = ()
  def setScrolled(at: Double, furthest: Double): Unit = ()
  /** Its words, and those under it, selected by a drag (a double click's word, a third click's words, Shift and a click
    * carrying it on) and copied by Ctrl+C, under the I-beam; what answers a click in it keeps its words its own. The
    * layer selects them and lights them (everyui_qt.cpp), and tells a press on them to `Pointer.pressedText`, so that a
    * drag of the app's (a list's row) does not start there (`TextSelection`). */
  def setSelectable(on: Boolean): Unit = {
    if (on) TextSelection.heard
    flag(Ids.Selectable, on)
  }
  /** Every word in it selected, as the browser's Select All selects a page's. */
  def selectText(): Unit = flag(Ids.Words, true)
  /** Whether words are selected and the selection reaches into it. */
  def holdsSelection(): Boolean = Abi.eui_get_i32(sg, Ids.Words) != 0
  /** What it is when selected words are copied (`Component.copyAs`), which `TextSelection` reads off the layer's
    * outline of the selection as a copy is made. */
  def setCopyAs(tag: String): Unit = words(Ids.CopyAs, tag)
  /** The pointer's shape over it, by CSS's names. */
  def setCursor(name: String): Unit = words(Ids.Cursor, name)
  /** A drawing's figures (everyui.draw.Drawing), as an SVG document the box draws at its size (QSvgRenderer): each
    * path filled and stroked as it says, its ends and joins round. */
  def setFigures(figures: List[everyui.draw.Figure]): Unit = words(Ids.Figures,
    if (figures.isEmpty) "" else RenderNode.svg(figures, 0.0, 0.0))
  def setBorder(width: Double, hex: String): Unit = {
    f64(Ids.BorderWidth, width)
    words(Ids.BorderColor, hex)
  }
  /** A radial gradient, its centre `x`, `y` and its radius in pixels, its stops from the centre out. */
  def setRadialGradient(x: Double, y: Double, radius: Double, width: Double, height: Double, stops: String): Unit =
    words(Ids.GradientP, if (stops.isEmpty) "" else "radial " + x + " " + y + " " + radius + " " + stops)
  /** No mask: drawn whole, as on the JavaFX desktop. */
  def setMask(angle: Double, x: Double, y: Double, radius: Double, stops: String): Unit = ()
  def setShadowLayers(layers: String): Unit = ()
  def setBackdropBlur(radius: Double): Unit = ()

  /** A linear gradient over the box (`everyui.Gradient`'s encoding), across it by a CSS angle, or none for `""`. */
  def setGradient(angle: Double, stops: String): Unit = words(Ids.GradientP, if (stops.isEmpty) "" else "linear " + angle + " " + stops)
  /** The letters painted with a gradient. */
  def setTextGradient(angle: Double, stops: String): Unit = words(Ids.TextGradient, if (stops.isEmpty) "" else "linear " + angle + " " + stops)
  /** Qt keeps its own backing store: nothing to cache. */
  def setCached(cached: Boolean): Unit = ()
  def setMotionOwner(owner: () => String): Unit = ()
  /** Its motion (`Component.motion`): each track run by the layer itself (stepped on the layer's one clock, repeating),
    * run only while the node is shown in the window, it and everything it is in; stopped, what it moved is the node's
    * own again. */
  def setMotion(tracks: List[everyui.motion.Track]): Unit = Abi.eui_motion(sg, tracks.map { t =>
    t.property + " " + t.seconds + " " + t.delay + " " + t.keys.map(k => k.at.toString + ":" + k.a + ":" + k.b).mkString(" ")
  }.mkString("\n"))
  /** A soft shadow under the box, or none for `""`, drawn by the box it is in. */
  def setShadow(x: Double, y: Double, blur: Double, hex: String): Unit =
    words(Ids.Shadow, if (hex.isEmpty) "" else x.toString + " " + y.toString + " " + blur.toString + " " + hex)
  /** Drawn `share` darker (0 as it is): the stand-in for a blur not drawn (`everyui.perf.Quality`). */
  def setDarken(share: Double): Unit = f64(Ids.Darken, share)
  /** A gaussian blur of deviation `radius`, over the node and what it holds. */
  def setBlur(radius: Double): Unit = f64(Ids.Blur, radius)
  /** Each line `px` tall, its baseline as the face places it in a line that tall; 0 for the face's own line. */
  def setLineHeight(px: Double): Unit = {
    ownLineHeight = px
    line()
  }
  def setFontAxes(opticalSizing: String, variations: String): Unit = ()
  /** Extra space after each letter, in pixels: the measured width takes it. */
  def setLetterSpacing(px: Double): Unit = f64(Ids.LetterSpacing, px)
  /** Slanted: the family's italic face where one is registered (Faces.italic), else Qt's slant of the face. */
  def setItalic(on: Boolean): Unit = if (on != italic) {
    italic = on
    face()
  }
  /** A link is followed by its click; nothing shows its address. */
  def setHref(href: String, newTab: Boolean): Unit = ()
  def setOptions(labels: List[String]): Unit = ()
  def setDropDown(background: String, text: String, highlight: String, chosen: String, edge: String,
                  inset: Double): Unit = ()
  /** Styled runs (`Nodes.richText`, a `RichText`'s node): each in its own face, size, colour and background, struck or
    * underlined, a picture an em and a quarter square, a link underlined and followed by `follow` as it is clicked. */
  def setRuns(runs: List[everyui.text.TextRun], follow: String => Unit): Unit = {
    following = follow
    runsDrawn = runs.toVector
    if (!hearsLinks) {
      hearsLinks = true
      Host.listen(sg, Ids.Link, href => following(href))
    }
    Abi.eui_runs_clear(sg)
    runs.foreach { r =>
      val flags = (if (r.italic) 1 else 0) | (if (r.underline) 2 else 0) | (if (r.strike) 4 else 0) |
        (if (r.letterSpacing.nonEmpty) 8 else 0)
      val family = if (r.family.isEmpty) "" else Faces(r.family, if (r.weight > 0) r.weight else fontWeight).family
      Abi.eui_run_add(sg, r.text, family, r.weight, r.size, flags, r.color, if (r.mark.nonEmpty) r.mark else r.background,
        r.letterSpacing.getOrElse(0.0), r.href, if (r.image.isEmpty) "" else Pictures.inWords(r.image))
    }
  }
  /** Whether the pictures among its runs' words that have more than one frame (a custom emoji, a GIF) move: off until
    * told. The layer
    * plays each in a node of its own over its place, while it is seen, so the words are not painted again for a frame */
  def setRunsPlaying(on: Boolean): Unit = flag(Ids.ImagePlaying, on)
  private var following: String => Unit = _ => ()
  private var hearsLinks = false
  // the runs handed it last (`setRuns`), as the layer has them, one for one
  private var runsDrawn: Vector[everyui.text.TextRun] = Vector.empty
  /** The run drawn under `x`, `y` in its own box, in the app's units, where there is one: on a line's letters only
    * (`eui_run_at`), so a link wrapped over two lines is found on either and nothing between lines or beside them. */
  def runAt(x: Double, y: Double): Option[everyui.text.TextRun] =
    if (runsDrawn.isEmpty) None
    else {
      val i = Abi.eui_run_at(sg, x, y)
      if (i >= 0 && i < runsDrawn.size) Some(runsDrawn(i)) else None
    }
  /** Where the words from character `from` up to `to` of its runs' words are drawn, in its own box, in the app's units
    * (`eui_run_boxes`): a rectangle for each stretch of one direction on each line. */
  def wordBoxes(from: Int, to: Int): Vector[everyui.spatial.Rect] =
    if (runsDrawn.isEmpty || to <= from) Vector.empty
    else {
      var out = new Array[Double](4 * 16)
      var n = Abi.eui_run_boxes(sg, from, to, out)
      if (n * 4 > out.length) {
        out = new Array[Double](n * 4)
        n = math.min(n, Abi.eui_run_boxes(sg, from, to, out))
      }
      (0 until n).toVector.map(i => everyui.spatial.Rect(out(i * 4), out(i * 4 + 1), out(i * 4 + 2), out(i * 4 + 3)))
    }
  /** A shadow behind the letters, `blur` its spread, or none for `""`. */
  def setTextShadow(x: Double, y: Double, blur: Double, hex: String): Unit =
    words(Ids.TextShadow, if (hex.isEmpty) "" else x.toString + " " + y.toString + " " + blur.toString + " " + hex)
  /** An edge round the letters, `width` each side, laid outside them so it never eats into them, or none for "". */
  def setTextOutline(width: Double, hex: String): Unit = words(Ids.TextOutline, if (hex.isEmpty) "" else width.toString + " " + hex)
  /** What the node is to a screen reader (AT-SPI, through Qt's accessibility): its role, by ARIA's name, and its name;
    * a heading's level. */
  def setSemantics(role: String, level: Int, label: String): Unit = {
    words(Ids.A11yRole, role)
    i32(Ids.HeadingLevel, level)
    named = false
    rowSaid = false
    ownName = label
    words(Ids.A11yLabel, label)
  }
  private var named = false
  private var rowSaid = false
  private var ownName = ""
  /** Its state to a screen reader: checked, expanded, selected, its value within its range, and its description. */
  def setSemanticState(range: Option[everyui.component.types.SemanticRange], checked: Option[Boolean],
                       expanded: Option[Boolean], selected: Option[Boolean], sort: String,
                       current: Boolean, description: String): Unit = {
    state = List(checked.map(c => "checked=" + (if (c) 1 else 0)), expanded.map(e => "expanded=" + (if (e) 1 else 0)),
      selected.orElse(if (current) Some(true) else None).map(s => "selected=" + (if (s) 1 else 0)),
      range.map(r => "value=" + r.now + " min=" + r.min + " max=" + r.max)).flatten.mkString(" ")
    sayState()
    if (description.nonEmpty || help.nonEmpty) setDescription(description)
  }
  private var state = ""
  private def sayState(): Unit = words(Ids.SemanticState, state +
    (if (outOfUse) " disabled=1" else "") + (if (busyNow) " busy=1" else "") + (if (invalidNow) " invalid=1" else "") +
    (if (focusedNow) " focused=1" else ""))
  private var focusedNow = false
  /** What a reader that reads no tree of its own is told as the focus lands here (`everyui.access.Spoken`): nothing
    * here, where the reader reads the platform's own tree (`accessibleFocus`). */
  def readerFocus(describer: () => String, spoken: () => String): Unit = ()
  /** The focus landed here: a screen reader is told so (AT-SPI's focus moves to it), and hears its name, worked out by
    * `name` where it was given none (`Access.nameOf`: the words inside it, its tooltip). A field takes Qt's focus itself. */
  def accessibleFocus(click: () => Unit, name: () => String): Unit = {
    if (!field && !rowSaid && (ownName.isEmpty || named)) {
      named = true
      words(Ids.A11yLabel, name())
    }
    focusedNow = true
    sayState()
    focusedNow = false
  }
  /** The row under a list's cursor (`VirtualList`), named to a screen reader as the list's own name while it has the
    * focus. */
  def setActiveRow(row: RenderNode, name: () => String): Unit = {
    rowSaid = true
    words(Ids.A11yLabel, name())
  }
  /** A field's list of completions: while a row of it is lit the field is named by that row, and given its own name
    * back as the list closes. */
  def setCompletionList(on: Boolean, list: Option[RenderNode], active: Option[RenderNode], name: () => String): Unit =
    if (active.nonEmpty) {
      completionSaid = true
      words(Ids.A11yLabel, name())
    }
    else if (completionSaid) {
      completionSaid = false
      words(Ids.A11yLabel, ownName)
    }
  private var completionSaid = false
  /** A press takes no focus from a field here: Qt moves it only to a widget that takes it. */
  def holdFocusOnPress(): Unit = ()
  /** A ring in `hex` round the node, where the focus layer draws one for it (`Focus.ring`), its own shape, `width` wide
    * and `offset` outside it (each Qt's own, 2 and 1.5, where negative); "" takes it away. */
  def setFocusRing(hex: String, radius: Double, width: Double, offset: Double): Unit = words(Ids.FocusRing,
    if (hex.isEmpty) "" else hex + " " + radius.toString + " " + width.toString + " " + offset.toString)
  /** A picture's words for a screen reader. */
  def setAlt(text: String): Unit = {
    words(Ids.A11yRole, "img")
    words(Ids.A11yLabel, text)
  }

  /** "start", "center" or "end", by the reading direction: the window's (`Platform.setDirection`), or the words' own. */
  def setTextAlign(align: String): Unit = words(Ids.TextAlign, align)
  /** Which way the words run: "" the window's, "auto" their own (the first letter with a direction), "ltr" or "rtl". */
  def setTextDirection(value: String): Unit = words(Ids.Direction, value)
  /** Words break a word too long for their line where they must already. */
  def setWrapAnywhere(on: Boolean): Unit = ()
  /** Words that wrap are measured whole on one line here already, and wrap only at a width or a limit. */
  def setTextWhole(on: Boolean): Unit = ()
  /** Words that wrap and are given no width of their own wrap at `width` where they would run past it (kept to their
    * box), as wide. */
  def setTextLimit(width: Double, lines: Int): Unit = if (text && wrapping && explicitWidth < 0.0) {
    wrapLimit = 0.0
    if (width > 0.0 && textWidth() > width) wrapLimit = width
    f64(Ids.WrapLimit, wrapLimit)
  }
  /** Words cut by the layer itself as it draws them (`TextView`'s cut): a line held to `width` with an ellipsis at its
    * `side` ("end", "start" or "middle"), or the lines wrapped words take cut at `lines` with one at the end; none for 0
    * and 0. Qt's own elision (`QFontMetricsF::elidedText`) at the width the words are drawn at, once a change, so no try
    * is written and measured from here, each a layout (DESIGN.md: "Qt cuts words itself"). Words take every cut. */
  def setTextCut(width: Double, lines: Int, side: String): Boolean = text && {
    val asked = if (width > 0.0 || lines > 0) width.toString + " " + lines.toString + " " + side else ""
    if (asked != cutAsked) {
      cutAsked = asked
      words(Ids.Cut, asked)
    }
    true
  }
  /** Whether the layer's cut (`setTextCut`) cut the words short. */
  def textElided(): Boolean = cutAsked.nonEmpty && Abi.eui_get_i32(sg, Ids.Elided) != 0
  /** The words as the layer draws them: as it cut them, where it did; else as they were set. */
  def drawnText(): String = if (cutAsked.nonEmpty) Host.getStr(sg, Ids.Cut) else getText()
  def wrapsToLimit(): Boolean = true
  def textMeasurable(ready: () => Unit): Boolean = true

  def getValue(): String = if (field) Host.getStr(sg, Ids.Value) else getText()
  def setValue(value: String): Unit = if (field) words(Ids.Value, value) else setText(value)
  def setPlaceholder(text: String): Unit = words(Ids.Placeholder, text)
  def setInputAction(action: String): Unit = ()
  // what a field asks for (`Autofill.token`): nothing here fills fields, as on the JavaFX desktop
  def setAutofill(token: String, section: String, name: String, passkey: Boolean, literal: Boolean,
    numeric: Boolean): Unit = ()
  def onSubmit(f: () => Unit): Unit = ()
  def formDone(saved: Boolean): Unit = ()
  def setHiddenUsername(username: String): Unit = ()
  /** Every edit of a field, with its new contents. */
  def onValue(f: String => Unit): Unit = if (field) Host.listen(sg, Ids.ValueE, f)
  /** A paste into a field (Ctrl+V, Shift+Insert, the context menu's Paste), put to `f` with its words before they land:
    * as they are, others in their place, or none. */
  def onPaste(f: String => everyui.component.types.PasteAction): Unit = if (field) Host.onPaste(sg, said => f(said) match {
    case everyui.component.types.PasteAction.Insert => false
    case everyui.component.types.PasteAction.InsertText(other) =>
      replaceInput(getSelectionStart(), getSelectionEnd(), other)
      true
    case everyui.component.types.PasteAction.Ignore => true
  })
  /** The pictures and files of a paste into a field, handed to `f` where `wanted` says, the paste taken. */
  def onPasteFiles(wanted: () => Boolean, f: List[everyui.file.PickedFile] => Unit): Unit =
    if (field) Host.onPasteFiles(sg, paths => wanted() && {
      f(paths.flatMap(FileAccess.picked))
      true
    })
  /** A field taking the keyboard focus itself (a click on it). */
  def onInputFocus(f: () => Unit): Unit = if (field) Host.listen(sg, Ids.FocusIn, _ => {
    if (selectsOnFocus) selectAllInput()
    f()
  })
  def onInputDone(f: () => Unit): Unit = if (field) Host.listen(sg, Ids.FocusOut, _ => f())
  def onInputAction(f: () => Unit): Unit = if (field) Host.listen(sg, Ids.Action, _ => f())
  /** All of what a field holds chosen, so what is typed next replaces it. */
  def selectAllInput(): Unit = if (field) Abi.eui_select(sg, 0, getValue().length)
  /** All of what a field holds chosen as it takes the keyboard, or not. */
  def setSelectOnFocus(on: Boolean): Unit = if (!hearsFocus && on && field) {
    hearsFocus = true
    Host.listen(sg, Ids.FocusIn, _ => if (selectsOnFocus) Host.after(0.0, () => selectAllInput()))
    selectsOnFocus = on
  } else selectsOnFocus = on
  private var selectsOnFocus = false
  private var hearsFocus = false
  /** Whether an input method is composing words in the field: Qt keeps them out of its words until it commits them
    * (its preedit), so never. */
  def inputComposing(): Boolean = false
  /** Where a field's caret is, in characters from the start. */
  def getCaret(): Int = Abi.eui_get_i32(sg, Ids.Caret)
  def setCaret(at: Int): Unit = if (field) Abi.eui_select(sg, at, at)
  def getSelectionStart(): Int = Abi.eui_get_i32(sg, Ids.SelectionStart)
  def getSelectionEnd(): Int = Abi.eui_get_i32(sg, Ids.SelectionEnd)
  def setSelection(start: Int, end: Int): Unit = if (field) Abi.eui_select(sg, start, end)
  /** `start` to `end` replaced by `words`, the caret after them. */
  def replaceInput(start: Int, end: Int, words: String): Unit = if (field) {
    val now = getValue()
    val (a, b) = (math.max(0, math.min(start, now.length)), math.max(0, math.min(end, now.length)))
    setValue(now.substring(0, math.min(a, b)) + words + now.substring(math.max(a, b)))
    setCaret(math.min(a, b) + words.length)
  }
  /** What is chosen in a field, told as it changes. */
  def onSelection(f: (Int, Int) => Unit): Unit = if (field) Host.onSelection(sg, f)
  /** Out of use, or back in it: a field keeps its words but takes no typing; anything else says so to a reader. */
  def setDisabled(disabled: Boolean): Unit = {
    if (field) flag(Ids.Disabled, disabled)
    outOfUse = disabled
    sayHelp()
    sayState()
  }
  /** Put up over everything as a dialog (`Modal`): what is under it is passed over by a reader (`setReaderHidden`). */
  def setModal(on: Boolean): Unit = ()
  /** Passed over by a screen reader, with all it holds (under a dialog): out of AT-SPI's tree, its parent's children
    * without it, and not shown to one that holds it still. */
  def setReaderHidden(hidden: Boolean): Unit = flag(Ids.ReaderHidden, hidden)
  /** An embed whose guest paints its ground itself (`Embed.groundByGuest`): under raster its page is seen through, as
    * though its own box had a translucent ground, though the box draws none. */
  def setGroundByGuest(on: Boolean): Unit = flag(Ids.GuestGround, on)
  /** Read-only, or editable again: a field shows its words, which can be chosen and copied, but takes no typing. */
  def setReadOnly(on: Boolean): Unit = flag(Ids.ReadOnly, on)
  /** Whether a box of lines keeps a turn of the wheel its words cannot take while they overflow (`ScrollChain.Contain`),
    * rather than the layer passing it on to the page. */
  /** A box of lines' words' height as its field lays them out and draws them, in the app's units, told at once and as
    * it changes (its words, its width, its face): what a growing TextArea is as tall as. Qt's line heights are not a
    * TextView's (its face drawn at whole pixels), so measured by a TextView the box came out a line short and scrolled. */
  def onWordsHeight(f: Double => Unit): Unit =
    if (kind == Ids.Area) Host.onNodeEvent(sg, Ids.WordsHeight, (h, _, _) => f(h))
  /** Where a box of lines' caret is in its box, the top and the height of its line in the app's units (its words'
    * scroll taken), its words scrolled first to show it where `show`; (0, 0) for anything else. */
  def caretLine(show: Boolean): (Double, Double) = if (kind != Ids.Area) (0.0, 0.0) else {
    val out = new Array[Double](2)
    if (Abi.eui_caret_line(sg, if (show) 1 else 0, out) == 1) (out(0), out(1)) else (0.0, 0.0)
  }

  def setScrollContained(on: Boolean): Unit = if (kind == Ids.Area) flag(Ids.Contained, on)
  /** Give a field the keyboard, or take it back to the window. */
  def focusInput(on: Boolean): Unit = if (field) Abi.eui_focus(sg, if (on) 1 else 0)
}

object RenderNode {
  /** `figures` as an SVG document `w` by `h` (of no size of its own for 0: a drawing's, which the layer draws in its
    * own units over the box): each path filled and stroked as it says, its ends and joins round. */
  def svg(figures: List[everyui.draw.Figure], w: Double, h: Double): String = {
    def paint(c: Option[everyui.Color]): String = c.fold("none")(c => "rgb(" + c.redInt + "," + c.greenInt + "," + c.blueInt + ")")
    def alpha(name: String, c: Option[everyui.Color]): String = c.fold("")(c => " " + name + "=\"" + c.alpha.toString + "\"")
    "<svg xmlns=\"http://www.w3.org/2000/svg\"" +
      (if (w > 0.0) " width=\"" + w + "\" height=\"" + h + "\" viewBox=\"0 0 " + w + " " + h + "\"" else "") + ">" +
      figures.map(f => "<path d=\"" + f.path.svg + "\" fill=\"" + paint(f.fill) + "\"" + alpha("fill-opacity", f.fill) +
        " stroke=\"" + paint(f.stroke) + "\"" + alpha("stroke-opacity", f.stroke) + " stroke-width=\"" + f.width +
        "\" stroke-linecap=\"round\" stroke-linejoin=\"round\" fill-rule=\"" + (if (f.evenOdd) "evenodd" else "nonzero") +
        "\"/>").mkString + "</svg>"
  }

  /** How many lines `text` was written with: one, and one more for each line break. */
  def lineCount(text: String): Int = text.count(_ == '\n') + 1
}

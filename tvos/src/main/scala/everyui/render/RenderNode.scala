package everyui.render

import everyui.font.{Face, Faces}
import everyui.PlatformKind
import everyui.event.PointerKind
import everyui.tvos.*

/** **The one invention.** The abstract render node, tvOS edition: a UIKit view behind a get/set/append surface
  * that `Prop` can be built against — the Roku backend's twin, facade for facade (`everyui.tvos.facades`,
  * implemented by `swift/runtime/UniversalRuntime.swift`), compiled to Swift by everyui's compiler.
  *
  * The shared UI layer names only this type. Its DOM twin
  * (`web/.../everyui/render/RenderNode.scala`) has the identical signature
  * over an `Element` — same names, same arities — so `Component` and `Label`
  * compile unchanged against either. Selection is by SOURCE ROOT at compile
  * time (the Scala.js / Scala Native pattern), not by subtyping, so neither
  * backend pays for dispatch.
  *
  * Every method takes explicit parens. A paren-less getter on another user
  * instance is ambiguous with a field read in the emitted code
  * (`node.getText` would yield the function ref, not call it).
  */
class RenderNode(val sg: SGNode) {
  // Every position change goes through this node, so it keeps its own coordinates and writes the view's
  // position in one step rather than reading it back on every write.
  private var left: Double = uiGetX(sg)
  private var top: Double = uiGetY(sg)
  // A text node's face and size, once set: its box comes from them rather than from the label's own metrics.
  private var fontUri: String = ""
  private var fontSize: Double = 0.0
  private var lineHeight: Double = 0.0
  // Whether it is a label (Nodes.text and its kin), and the words it was last given: how many lines they were written
  // with is how tall it is where it does not wrap.
  private[render] var text: Boolean = false
  // Whether it is a field of the platform's own (an iPhone's or an iPad's: Nodes.input, Nodes.textArea), as big as the
  // app makes it, whose words the person types in it
  private[render] var field: Boolean = false
  private var words: String = ""
  // The size the app gave it, -1 for none; whether its words wrap at a width (setWhiteSpace), and where words with no
  // width of their own wrap, kept to their box (setTextLimit), 0 for nowhere.
  private var explicitWidth: Double = -1.0
  private var explicitHeight: Double = -1.0
  private var wrapping: Boolean = false
  private var wrapLimit: Double = 0.0
  // where its lines sit (setTextAlign) and which way its words run (setTextDirection)
  private var textAlign: String = "start"
  private var textDirection: String = ""

  def getText(): String = uiGetText(sg)
  def setText(text: String): Unit = {
    words = text
    styled = Nil
    handed = Nil
    uiSetText(sg, text)
  }

  def getX(): Double = left
  def setX(x: Double): Unit = {
    left = x
    uiSetTranslation(sg, left, top)
  }

  def getY(): Double = top
  def setY(y: Double): Unit = {
    top = y
    uiSetTranslation(sg, left, top)
  }

  /** Radians, clockwise, about the node's own centre — matching youi's
    * `ImageView.rotation`, which is in TURNS (0..1); the example converts. */
  def getRotation(): Double = uiGetRotation(sg)
  def setRotation(radians: Double): Unit = uiSetRotation(sg, radians)

  /** Drawn larger or smaller about its own centre. */
  def setScale(factor: Double): Unit = uiSetScale(sg, factor)

  def setFontSize(size: Double): Unit = uiSetFontSize(sg, size)

  /** `"#rrggbb"`. */
  def setColor(hex: String): Unit = uiSetColor(sg, hex)

  /** A face (`assets/fonts/`, and an app's registered beside them, in the app bundle) by family and CSS weight, size
    * in points: the file Faces chooses for them (Open Sans for a family it has none of), as the other platforms take
    * it, or the system's face at that weight where the bundle has no such file. */
  def setFont(family: String, weight: Int, size: Double): Unit = {
    fontFamily = family
    fontWeight = weight
    fontPoints = size
    face()
    if (family.nonEmpty) {
      val face = Faces(family, weight)
      fontUri = "fonts/" + face.file
      fontSize = size
      lineHeight = face.lineHeight(size)
    }
  }

  // the label's face as set: the family's italic file where one is registered and the words are italic, else its
  // upright one (slanted by UIKit where italic)
  private def face(): Unit = {
    val slanted = if (italic && fontFamily.nonEmpty) Faces.italic(fontFamily, fontWeight) else None
    val file = slanted.map(_.file).getOrElse(Faces(fontFamily, fontWeight).file)
    uiSetFont(sg, file, fontWeight, fontPoints)
    if (italic && slanted.isEmpty) uiSetItalic(sg)
    // runs with a weight, a slant or a size of their own take the rest of their face from the paragraph's
    if (styled.exists(RenderNode.faced)) uiSetRuns(sg, styled.flatMap(fields))
  }

  /** The laid-out size in points. Text is as wide as its face makes it at exactly its size (the advance width,
    * as every backend measures it) and one shared line (everyui.font.Face) tall; anything else is what was set. */
  /** Always: a node here is measured where it is, in the page or not (only the web's are measured in batches). */
  def onPage: Boolean = true

  /** A label is as wide as the app made it; else as its words, whole, or as the width they wrap at where they pass it
    * (`setTextLimit`). */
  def getWidth(): Double =
    if (field) { if (explicitWidth >= 0.0) explicitWidth else uiGetWidth(sg) }
    else if (!text) wholeWidth()
    else if (explicitWidth >= 0.0) explicitWidth
    else {
      val whole = wholeWidth()
      if (wrapping && wrapLimit > 0.0 && whole > wrapLimit) wrapLimit else whole
    }
  private def wholeWidth(): Double = if (fontSize > 0.0) uiTextWidth(sg, fontUri, fontSize) else uiGetWidth(sg)
  /** How wide the words are whole, on their lines, whatever width the view is given: as they are measured. */
  def textWidth(): Double = wholeWidth()
  /** Its width and height, read together (the web reads a node out of the page once for both). */
  def getSize(): (Double, Double) = (getWidth(), getHeight())
  /** A label is as tall as the app made it; wrapping at a width (its own, or the limit it is held to), as tall as UIKit
    * lays its lines out there; else one shared line (everyui.font.Face) for each line its words were written with. */
  def getHeight(): Double =
    if (field) { if (explicitHeight >= 0.0) explicitHeight else if (lineHeight > 0.0) lineHeight else uiGetHeight(sg) }
    else if (text && explicitHeight >= 0.0) explicitHeight
    else if (text && wrapping && (explicitWidth > 0.0 || wrapLimit > 0.0))
      uiTextHeight(sg, if (explicitWidth > 0.0) explicitWidth else wrapLimit)
    else if (lineHeight > 0.0) lineHeight * (if (text) RenderNode.lineCount(words) else 1).toDouble
    else uiGetHeight(sg)

  def append(child: RenderNode): Unit = uiAppend(sg, child.sg)
  /** `child` at `index` among this node's children, drawn over those before it and under those after; one already among
    * them is moved there, and a field so moved keeps the keyboard. */
  def insert(child: RenderNode, index: Int): Unit = uiInsert(sg, child.sg, index)

  /** Detach from the parent, if attached. */
  def remove(): Unit = uiRemove(sg)

  /** Done with for good (`Component.dispose`): nothing to let go here, a node no longer held being the runtime's. */
  def dispose(): Unit = ()

  // ---- media: VLCKit's player behind the view (uiMedia, swift/runtime/MediaRuntime.swift), and AVPlayer for what
  // VLC cannot do (PlayRuntime.swift), where the app is built
  // with it; a node that is no player, or an app built without VLCKit, plays nothing and says nothing ----
  /** The headers it is opened with: VLC sends a User-Agent, a Referer and a Cookie, and says once of any other that
    * it cannot. A source on an origin held to a key has them all, from the relay it is read through. */
  def setMediaHeaders(headers: Map[String, String]): Unit = {
    uiMediaHeaders(sg, headers.toList.map(h => h._1 + ": " + h._2).mkString("\n"))
    uiMediaCarried(sg, headers.toList.flatMap(h => List(h._1, h._2)))
  }
  /** Of a path it cannot judge, the answer is no. Nothing is told of its exception, whose words may hold the path. */
  def setMediaReaches(reaches: Option[String => Boolean]): Unit = reaches match {
    case Some(judge) => uiMediaReaches(sg, true, (path: String) => try judge(path) catch { case _: Throwable => false })
    case None => uiMediaReaches(sg, false, (_: String) => false)
  }
  /** Heeded of a source on an origin held to a key alone: VLC asks again as it does of any other. */
  def setMediaRetries(on: Boolean): Unit = uiMediaRetries(sg, on)
  def setMediaSource(url: String): Unit = uiMediaSource(sg, url)
  def setMediaStart(seconds: Double): Unit = uiMediaStart(sg, seconds)
  /** Offered beside the file's own tracks, as VLC's subtitle slaves, with the label and language each was given. */
  def setMediaSidecars(sidecars: List[everyui.component.MediaSidecar]): Unit =
    uiMediaSidecars(sg, sidecars.map(_.url).mkString("\n"), sidecars.map(_.label).mkString("\n"),
      sidecars.map(_.language).mkString("\n"))
  def setMediaPlaying(playing: Boolean): Unit = uiMediaPlaying(sg, playing)
  def setMediaLoop(loop: Boolean): Unit = uiMediaLoop(sg, loop)
  def setMediaMuted(muted: Boolean): Unit = uiMediaMuted(sg, muted)
  /** 0 to 1, and past it VLC's software mixer made louder, up to 4 (unlimited: it can clip). */
  def setMediaVolume(volume: Double): Unit = uiMediaVolume(sg, volume)
  def setMediaRate(rate: Double): Unit = uiMediaRate(sg, rate)
  def mediaRates(): Boolean = uiMediaPlays()
  /** Whether the media has enough in hand to play to its end without stopping (`Backdrop`): AVPlayer says so of
    * a silent video going round; VLC fetches as it plays. */
  def mediaPlaysThrough(): Boolean = uiMediaPlaysThrough(sg)
  // VLC folds surround to stereo itself, with no level for the centre: nothing here reaches it
  def setMediaCenterMix(db: Double): Unit = ()
  def mediaCenterMixes(): Boolean = false
  def mediaCenterMixing(): Boolean = false
  /** Clearer voices on VLC's equaliser, heard at once; night mode on its compressor, which is in the chain from the
    * opening, so a change of it opens the source again where it had reached. */
  def setMediaAids(clarity: Double, night: Double): Unit = uiMediaAids(sg, clarity, night)
  def mediaAidsSupported(): Boolean = uiMediaAidsReach(sg)
  def mediaAidsHeard(): Boolean = uiMediaAidsHeard(sg)
  /** What VLC holds from the network before it plays. */
  def setMediaBuffering(named: String): Unit = uiMediaCaching(sg, named)
  /** A clip kept in the app's caches once it has played, within a bound, and played from there after (ClipStore in
    * swift/runtime/PlayRuntime.swift): a file on no pinned origin, never a stream. */
  def setMediaCached(cached: Boolean): Unit = uiMediaCached(sg, cached)
  /** Waiting for something to play: opening, or buffering with the playhead standing still. */
  def mediaBuffering(): Boolean = uiMediaWaiting(sg)
  /** What VLC's input has been reading, in bits a second. */
  def mediaBandwidth(): Long = uiMediaBandwidth(sg)
  def mediaSize(): (Double, Double) = (uiMediaSize(sg, false), uiMediaSize(sg, true))
  /** The words on screen where AVPlayer plays it (`setMediaSpectrum`), which hands them over for the app to draw; "" of
    * all else, where VLC draws its own subtitles (SRT and SubStation, styled, through libass). */
  def mediaCues(): String = uiMediaCues(sg)
  def mediaCueList(): List[everyui.component.MediaCue] = AppleCues.read(uiMediaCueList(sg))
  /** Whether it plays on in a corner of the screen, whatever the app shows meanwhile (`Platform.toCorner`). */
  def mediaInCorner(): Boolean = uiMediaCornered(sg)
  // VLC retries on its own and says nothing until it gives up
  def mediaRetry(): Option[everyui.component.MediaRetry] = None
  /** The system's now-playing (MPNowPlayingInfoCenter: the Apple TV's, Control Center, a phone's lock screen), its
    * transport heard as the keys of the same names (MediaPlay, MediaPause, MediaTrackNext...), and the sound taken over
    * from other apps while it plays. */
  def setNowPlaying(about: everyui.component.NowPlaying): Unit =
    uiMediaNowPlaying(sg, about.title, about.artist, about.album, about.art, about.seconds)
  /** The sound listened to from the next source on: a file's, which AVPlayer then plays instead of VLC, and which has no
    * listening aids. VLCKit lends no tap on its sound and AVPlayer none on a stream's (HLS), nor is a pinned origin's
    * ever AVPlayer's: those play on VLC with no bands. */
  def setMediaSpectrum(on: Boolean): Unit = uiMediaSpectrum(sg, on)
  def mediaBands(): List[Double] = uiMediaBands(sg)

  // ---- a page of the web: a WKWebView on iOS (uiWeb), which keeps its state; nothing on tvOS (no WebKit) ----
  /** Show this address: a path the bundle holds is that file, a site-absolute one it does not the app's server's. */
  def setWebSource(url: String): Unit = uiWebLoad(sg, url, Platform.origin())
  /** Who the page is told is asking, for the loads after this one; empty is the engine's own. */
  def setWebAgent(agent: String): Unit = uiWebAgent(sg, agent)
  /** The page sandboxed with `flags` allowed, as near as WebKit comes to it after the view is made. */
  def setWebSandbox(flags: Option[Set[String]]): Unit =
    uiWebSandbox(sg, flags.nonEmpty, flags.map(f => f.mkString(",")).getOrElse(""))
  /** The view drawn clear rather than black, so a transparent page shows what is behind it. */
  def setWebClear(clear: Boolean): Unit = uiWebClear(sg, clear)
  /** What the view is drawn on where it is not clear (WebView's: the theme's until its page has loaded, then black). */
  def setWebGround(ground: everyui.Color): Unit = uiWebGround(sg, ground.toHex)
  // what the page shows, told as it comes (WebView.painted, loaded): its first words or pictures as WebKit's own paint
  // timing says them (a sandboxed page: as it has loaded, its document being in a frame the top one says nothing of), and
  // its load; on an Apple TV there is no page, nothing is told, and the view takes both as true at once
  def webReportsLoads(): Boolean = uiWebViews()
  def onWebPainted(f: () => Unit): Unit = uiWebOnPainted(sg, f)
  def onWebLoaded(f: () => Unit): Unit = uiWebOnLoaded(sg, f)
  /** Told the page's address as each navigation commits (WebView.address). */
  def onWebAddress(f: String => Unit): Unit = uiWebOnAddress(sg, f)
  /** Told as its page may have taken the keyboard or lost it, and whether it has it (WebView.focusedPage): WebKit's view
    * in it is the one UIKit gives the keys to, the app at the front. */
  def onWebFocus(f: () => Unit): Unit = uiWebOnKeys(sg, f)
  def webHasFocus(): Boolean = uiWebHasKeys(sg)
  /** Whether its page can be given a keyboard's keys (WebView.focusPage), and them given or taken back. */
  def webTakesFocus(): Boolean = uiWebViews()
  def focusWeb(on: Boolean): Unit = uiWebFocus(sg, on)
  /** Asked of each address the page is about to go to: true, and it does not (WebView.stopAt). */
  def setWebStopAt(f: Option[String => Boolean]): Unit = uiWebStopAt(sg, f.nonEmpty, f.getOrElse((_: String) => false))
  /** The page in a data store of its own, never written to the disk (WebView.fresh); WebKit always has one to give. */
  def setWebFresh(on: Boolean, refused: String => Unit): Unit = uiWebFresh(sg, on)
  /** Say something to the page, in its own language: nothing where it is sandboxed. */
  def runWebScript(script: String): Unit = uiWebRun(sg, script)
  /** Hear what the page says back through its bridge. */
  def onWebMessage(f: String => Unit): Unit = uiWebOnMessage(sg, f)
  /** A sandboxed page heard too (`on`): lent the bridge, which is all it is lent, the page loaded again with it. */
  def setWebHearSandboxed(on: Boolean): Unit = uiWebHearSandboxed(sg, on)
  /** `request` posted to the page as `{everyui: "ask", session, id, request}`; false where it cannot be asked. */
  def askWeb(id: Int, request: String): Boolean = uiWebAsk(sg, id, request)
  def onWebReply(f: (Int, String) => Unit): Unit = uiWebOnReply(sg, f)
  /** What the frames inside the page post to its window, with each one's origin as WebKit gives it, heard by a script of
    * EveryUI's that the page cannot reach. */
  def onWebFrameMessage(f: Option[(String, String) => Unit]): Unit =
    uiWebOnFrames(sg, f.nonEmpty, f.getOrElse((_: String, _: String) => ()))
  /** A download from the page (WebView.onDownload), fetched into the app's temporary directory as it comes: saved, it is
    * handed to the system's sheet once it is all in. */
  def onWebDownload(f: everyui.component.WebDownload => Unit): Unit =
    uiWebOnDownload(sg, (id: Int, url: String, disposition: String, mime: String, named: String, size: Double) => {
      val kind = if (mime.isEmpty) "application/octet-stream" else mime
      val name = everyui.component.WebDownload.name(url, disposition, kind, named)
      f(new everyui.component.WebDownload(url, name, kind, if (size < 0.0) None else Some(size.toLong),
        () => uiWebSaveDownload(id, name)))
    })
  // ---- a rich document's editing surface (Nodes.richEditor): an AppleRichEditor on an iPhone or an iPad; none on an
  // Apple TV (Platform.richEditing) ----
  private[render] var rich: AppleRichEditor = null
  def setRichDoc(doc: everyui.rich.RichDoc, selection: everyui.rich.RichRange): Unit =
    if (rich != null) rich.draw(doc, selection)
  def setRichLook(look: everyui.rich.RichLook, placeholder: String, readOnly: Boolean): Unit =
    if (rich != null) rich.look(look, placeholder, readOnly)
  def setRichGhost(at: everyui.rich.RichPos, lines: List[String]): Unit = if (rich != null) rich.ghost(at, lines)
  def onRichInput(f: everyui.rich.RichInput => Unit): Unit = if (rich != null) rich.hear(f)
  def onRichKeys(f: everyui.event.KeyEvent => Boolean): Unit = if (rich != null) rich.keyed(f)
  def onRichHeight(f: Double => Unit): Unit = if (rich != null) rich.heights(f)
  def focusRich(selection: everyui.rich.RichRange): Unit = if (rich != null) rich.focus(selection)
  def richSelection(): Option[everyui.rich.RichRange] = if (rich == null) None else Some(rich.selection())
  /** Its surface worked as a keyboard works it, for a check (`AppleRichEditor.attempt`). */
  def attemptRich(what: String, words: String): String = if (rich == null) "" else rich.attempt(what, words)
  /** Heard no more, its page stopped, left on about:blank and taken off the screen: the app is done with it. */
  def releaseWeb(): Unit = uiWebRelease(sg)

  // ---- an embed (everyui.component.Embed): a guest in a WebKit view of its own on an iPhone or an iPad (Nodes.embed);
  // an Apple TV lends no web engine, so its fallback shows ----
  def embedId(): String = uiGuestId(sg)
  /** Each embed is a copy of the guest of its own. */
  def embedRuntime(): String = uiGuestId(sg)
  def embedSend(message: String): Unit = uiGuestSend(sg, message)
  def onEmbedMessage(f: String => Unit): Unit = uiGuestHear(sg, f)
  def focusEmbed(on: Boolean): Unit = uiGuestFocus(sg, on)
  def onEmbedFocus(f: Boolean => Unit): Unit = uiGuestOnFocus(sg, f)
  def releaseEmbed(): Unit = uiGuestRelease(sg)

  /** What to hear and read this in: the sound's language said with each opening, and the text chosen from its tracks
    * once it is playing, where it has one in that language. */
  def setMediaLanguages(audio: String, text: String): Unit = {
    uiMediaHear(sg, audio)
    wantText = text.trim
  }
  private var wantText = ""

  def mediaTracks(): List[everyui.component.MediaTrack] = List.tabulate(uiMediaTrackCount(sg)) { i =>
    everyui.component.MediaTrack(uiMediaTrack(sg, i, 0), uiMediaTrack(sg, i, 1), uiMediaTrack(sg, i, 2),
      uiMediaTrack(sg, i, 3), uiMediaTrack(sg, i, 4))
  }
  // the text language asked for, from the tracks it turned out to have; without one found there, the captions as the
  // app chose them, else as the device has them
  private def chooseText(): Unit = {
    val tracks = mediaTracks()
    val tag = everyui.component.MediaTrack.languageTag(wantText)
    val asked =
      if (wantText.isEmpty || textChosen) None
      else tracks.find(t => t.kind == "text" && everyui.component.MediaTrack.languageTag(t.language) == tag)
    asked match {
      case Some(t) => uiMediaSelect(sg, "text", t.id)
      case None => showCaptions(tracks)
    }
  }
  /** Captions by the rule of `everyui.text.Captions`: the text track the app chose, or none; until it chooses, the
    * device's (Settings, Accessibility, Subtitles and Captioning) with its captions on, the track in its caption
    * language, else the first. A change of the setting by the viewer is theirs: the app's choice goes, and the
    * device's is followed. */
  private def showCaptions(tracks: List[everyui.component.MediaTrack]): Unit = {
    if (captionWatch.isEmpty) captionWatch = Some(everyui.text.Captions.listen(_ => {
      textChosen = false
      textChoice = ""
      showCaptions(mediaTracks())
    }))
    val choice =
      if (textChosen) everyui.component.TextChoice.fromTrack(Some(textChoice))
      else everyui.component.TextChoice.TextFromDevice
    uiMediaSelect(sg, "text", everyui.text.Captions.choose(choice, CaptionAccess.device(), tracks).getOrElse(""))
  }
  private var textChosen = false
  private var textChoice = ""
  private var captionWatch: Option[() => Unit] = None
  /** What VLC decoded: the sound's and the picture's formats, the sound tracks, and the last error, with why where an
    * origin held to a key refused it. */
  def mediaDiagnostics(): everyui.component.MediaDiagnostics = everyui.component.MediaDiagnostics(
    uiMediaDiagnostics(sg, "audio"), uiMediaDiagnostics(sg, "video"), uiMediaDiagnostics(sg, "audioTracks"),
    uiMediaDiagnostics(sg, "failure"), everyui.network.OriginPins.told(uiMediaDiagnostics(sg, "refusal")),
    everyui.network.OriginPins.told(uiMediaDiagnostics(sg, "captionRefusal")))
  /** A track to hear or read, by its id ("" reads none). The text track chosen is the app's choice from then on, put
    * to each source as it opens (showCaptions). */
  def selectMediaTrack(kind: String, id: String): Unit =
    if (kind == "text") {
      textChosen = true
      textChoice = id
      showCaptions(mediaTracks())
    }
    else if (id.nonEmpty) uiMediaSelect(sg, kind, id)
  def setMediaText(choice: everyui.component.TextChoice): Unit = choice match {
    case everyui.component.TextChoice.TextFromDevice =>
      textChosen = false
      textChoice = ""
      showCaptions(mediaTracks())
    case other => selectMediaTrack("text", everyui.component.TextChoice.asTrack(other).getOrElse(""))
  }
  def setMediaCover(cover: Boolean): Unit = uiMediaCover(sg, cover)
  // VLC draws in the app's own layers, the one way it has
  def setMediaDirect(direct: Boolean): Unit = ()
  // an effect (AudioPlayer.effect) is a player of its own, which VLC mixes with every other
  def setMediaEffect(effect: Boolean): Unit = ()
  def getMediaPosition(): Double = uiMediaPosition(sg)
  def getMediaDuration(): Double = uiMediaDuration(sg)
  def seekMedia(seconds: Double): Unit = uiMediaSeek(sg, seconds)
  def onMediaEvent(f: String => Unit): Unit = uiMediaOnEvent(sg, e => {
    if (e == "ready") chooseText()
    f(e)
  })
  def releaseMedia(): Unit = {
    uiMediaRelease(sg)
    captionWatch.foreach(stop => stop())
    captionWatch = None
  }

  def setWidth(width: Double): Unit = {
    explicitWidth = width
    uiSetWidth(sg, width)
  }
  def setHeight(height: Double): Unit = {
    explicitHeight = height
    uiSetHeight(sg, height)
  }

  /** `"#rrggbb"`, or `""` for transparent. */
  def setBackgroundColor(hex: String): Unit = uiSetBackgroundColor(sg, hex)
  /** Rounded corners: the ground's, the edge's and the shadow's, and a picture cut to them; what a container holds only
    * where it cuts that to its box (`setClip`, `setBoxClip`), as on the web. */
  def setRadius(radius: Double): Unit = uiSetRadius(sg, radius)

  /** Every view is placed by its own position, so there is no position type to set. */
  /** Whether the pointer is over it as what is under a still one moves: told on an iPad as something scrolls under its
    * trackpad's or its mouse's. */
  def onOver(told: Boolean => Unit): Unit = if (!Platform.tv()) uiOnOver(sg, told)
  /** The hold it hears is only watched (a tip shown for one): a touch on it is left to what it is in that takes presses, as
    * on Android (PointerHandlers.owns in swift/runtime/UniversalRuntime.swift). */
  def watchesOnly(kind: everyui.event.PointerKind, only: Boolean): Unit =
    if (kind == everyui.event.PointerKind.Menu) uiWatchesHold(sg, only)
  /** A pointer event of `kind` ("down", "up", "move", "enter", "leave", "click"). */
  def onPointer(kind: PointerKind, f: (Double, Double) => Unit): Unit =
    if (kind == PointerKind.Menu) uiOnPointer(sg, kind.toString, (x: Double, y: Double) => {
      f(x, y)
      // whether it put one up, for a hold that came from something in it (pointerHolder)
      uiMenuAnswered(everyui.event.Pointer.menuAnswered)
    })
    // a wheel's turn: whose it is, and what of it is left for the scroll this is in (`Pointer.leaveWheel`)
    else if (kind == PointerKind.Wheel) uiOnPointer(sg, kind.toString, (x: Double, y: Double) => {
      everyui.event.Pointer.wheelTold()
      everyui.event.Pointer.wheelFine = uiWheelFine()
      f(x, y)
      uiWheelLeft(everyui.event.Pointer.wheelLeft)
    })
    else uiOnPointer(sg, kind.toString, f)

  /** The shared ScrollContainer shifts the content; the node only clips, and takes a finger's drag along it from what
    * the finger went down on (uiTouch), as Android's does. */
  def setScrollable(vertical: Boolean, horizontal: Boolean): Unit = uiSetScrollable(sg, vertical, horizontal)
  def setScrollLeft(x: Double): Unit = ()
  /** The shared ScrollContainer moves the content itself, so the node never scrolls on its own. */
  def onScrolled(f: () => Unit): Unit = ()
  /** A scroll that runs from its left in every language: the shared ScrollContainer counts it so here. */
  def setLeftToRight(): Unit = ()
  /** The thin mark of where a scroll is, which an iPhone and an iPad show as it scrolls (`setScrolled`), in a colour the
    * app gave it; the theme's edge, which every scroll starts with, leaves it the system's, dark over light and light over
    * dark, as that is to be seen over whatever scrolls. None on an Apple TV. */
  def setScrollbarColor(hex: String): Unit = if (!Platform.tv()) {
    val edge = reactify.Val.untracked(everyui.theme.Theme.palette().border)
    uiSetScrollMarkColor(sg, if (hex == everyui.component.Component.css(edge)) "" else hex)
  }
  def setScrollbarShown(shown: Boolean): Unit = if (!Platform.tv()) uiSetScrollMark(sg, shown)
  /** The shared ScrollContainer turns a wheel turned down over a rail along it (`wheelAlong`): nothing for the node. */
  def setWheelAlong(on: Boolean): Unit = ()
  /** Hidden from the page by the scroll it is in, out of its view, and found again by the page's find (the web's): here
    * a scroll hides what is out of its view by `setVisible` (`Component.scrollOut`), and nothing is done. */
  def setCulled(culled: Boolean, found: () => Unit): Unit = ()
  /** Its ends faded to clear over `start` and `end` (its left and right, or its top and bottom), showing what is behind:
    * a mask on the view, which stays as what it holds moves under it. Where it has a mask of its own too, the fade is
    * what is drawn, as the later of the two is on the web. */
  def setEdgeFade(horizontal: Boolean, start: Double, end: Double): Unit = uiSetEdgeFade(sg, horizontal, start, end)
  def setScrollTop(y: Double): Unit = ()
  /** How far the node has scrolled its own overflow: a box of lines' words, scrolled in its UITextView on an iPhone or
    * an iPad; never anything else, here, where the ScrollContainer shifts the content. */
  def scrolled(horizontal: Boolean): Double = if (field) uiFieldScrolled(sg, horizontal) else 0.0
  def scrollSmoothly(to: Double, horizontal: Boolean): Unit = ()
  /** Whether the platform draws this: what a scroll has out of sight is not drawn at all. */
  def setVisible(visible: Boolean): Unit = uiSetVisible(sg, visible)
  /** Laid out while hidden: a hidden label measures here as a shown one does. */
  def setLaidOutHidden(on: Boolean): Unit = ()
  def setOpacity(opacity: Double): Unit = uiSetOpacity(sg, opacity)
  def setClip(width: Double, height: Double): Unit = {
    ownClip = true
    uiSetClip(sg, width, height)
  }
  // cut to its box by its container (`Container.clipsToBox`), never undoing a clip of its own (`setClip`)
  private var ownClip = false
  def setBoxClip(on: Boolean, width: Double, height: Double): Unit = if (!ownClip) {
    if (on) uiSetClip(sg, width, height) else uiClearClip(sg)
  }
  /** The words shown by an iPad's pointer once it has rested on it (iPadOS draws no tip of its own; an iPad app on a Mac
    * has the Mac's). No finger and no remote shows them. */
  def setTooltip(text: String): Unit = if (!Platform.tv()) uiSetTooltip(sg, text)
  /** No guess at the words' width here: they are measured. */
  def textWidthGuess(): Double = -1.0
  /** What VoiceOver hears of it after its name and value: its view's hint. */
  def setDescription(text: String): Unit = {
    reading().description = text
    sayToReader()
  }
  /** Wrong: VoiceOver hears so in its value ("invalid entry"); why is in its description. */
  def setInvalid(on: Boolean): Unit = {
    reading().invalid = on
    sayToReader()
  }
  def setUpdating(on: Boolean): Unit = ()

  def setPositionType(name: String): Unit = ()

  /** `"normal"`, `"pre-wrap"` and `"pre-line"` wrap a label at its width (its own, or the limit it is held to);
    * anything else keeps the lines its words were written with. */
  def setWhiteSpace(value: String): Unit = if (text) {
    wrapping = value == "normal" || value == "pre-wrap" || value == "pre-line"
    uiSetWraps(sg, wrapping)
    if (!wrapping && wrapLimit > 0.0) {
      wrapLimit = 0.0
      if (explicitWidth < 0.0) uiSetWidth(sg, 0.0)
    }
  }
  /** How many columns of its face apart a tab's stops are in a label's words, or a field's. */
  def setTabSize(columns: Int): Unit = if (text || field) uiSetTabSize(sg, columns)

  /** The picture the view draws, or none: the last one asked for, never one that came after another was, decoded at the
    * size it is drawn at (swift/runtime/UniversalRuntime.swift's Pictures). */
  def setImageSource(uri: String): Unit = {
    if (uri.nonEmpty) ApplePictures.lend()
    uiSetImageSource(sg, Platform.address(uri))
  }
  /** `f` told whether the picture asked for last is drawn (`setImageSource`), as it comes or fails: (true, false), or
    * (false, false), as the one before it goes as another is asked for here. `unhearImage` tells nobody any more. */
  def hearImage(f: (Boolean, Boolean) => Unit): Unit = uiHearImage(sg, f)
  def unhearImage(): Unit = uiUnhearImage(sg)
  /** Whether the picture asked for last is still on its way: not said here, only that it came or failed. */
  def imageComing(): Boolean = false
  /** Whether its picture moves, where it has more than one frame (a GIF, an animated PNG or WebP): stopped, it stays at
    * the frame it has come to, and goes on from there. Nothing moves until told to. */
  def setImagePlaying(on: Boolean): Unit = uiSetImagePlaying(sg, on)
  /** Whether its picture is smoothed as it is drawn larger than it is, or each of its pixels a square. */
  def setImageSmooth(on: Boolean): Unit = uiSetImageSmooth(sg, on)
  /** `f` told as the picture given is known to move, and false as another takes its place; told at once what is known. */
  def hearImageMoves(f: Boolean => Unit): Unit = uiHearImageMoves(sg, f)
  /** The picture in one colour (`"#rrggbb"`), its transparency kept, or as it is for `""`. */
  def setTint(hex: String): Unit = uiSetTint(sg, hex)

  /** What drags itself under a finger keeps the drag from a scroll it is in (uiTouch). */
  def setTouchDrags(on: Boolean): Unit = uiSetTouchDrags(sg, on)
  /** A finger dragged up or down on it is its own (a list that scrolls its rows itself), taken from what in it the finger
    * went down on as a scroll's is (`setScrollable`): a row's button held every touch that began on it. */
  def setTouchScrolls(on: Boolean): Unit = uiSetScrollable(sg, on, false)
  /** Drawn past the screen the app is laid out in, to the window's edge (`ScreenManager.backdrop`), or kept to it: on an
    * iPhone or an iPad under the root rather than in it, the app's ground with it (uiSetPastScreen). */
  def setPastScreen(on: Boolean): Unit = uiSetPastScreen(sg, on)
  /** How far a scroll that moves its content itself (a list, a ScrollContainer) has scrolled from its top or its left,
    * past an end where it gives there, and how far it can: on an iPhone or an iPad its thin mark shows as that moves
    * (UIKit's, drawn by the runtime), and a drag it cannot take is left to the scroll it is in. An Apple TV shows none. */
  def setScrolled(at: Double, furthest: Double): Unit = if (!Platform.tv()) uiSetScrolled(sg, at, furthest)
  /** Its words, and those under it, selected by a finger held on one or tapping it twice, and by a trackpad's drag, on
    * an iPhone or an iPad (`TextSelection`); what answers a click in it keeps its own. Nothing on an Apple TV. */
  def setSelectable(on: Boolean): Unit = if (!Platform.tv()) {
    if (on) TextSelection.hear()
    uiSetSelectable(sg, on)
  }
  /** Every word in it selected, and the system's edit menu put up for them where a finger asked. */
  def selectText(): Unit = if (!Platform.tv()) {
    TextSelection.hear()
    uiSelectWords(sg)
  }
  /** Whether words are selected and the selection reaches into it. */
  def holdsSelection(): Boolean = uiHoldsWords(sg)
  /** What it is when selected words are copied (`Component.copyAs`), which the selection's outline reads. */
  def setCopyAs(tag: String): Unit = if (!Platform.tv()) uiSetCopyAs(sg, tag)
  /** An iPad's pointer's shape over it, by its CSS name: a beam over text, arrows over an edge to drag, a cross, none
    * ("none"); iPadOS's own round one for the rest ("pointer" among them). */
  def setCursor(name: String): Unit = if (!Platform.tv()) uiSetCursor(sg, name)
  /** A drawing's figures (everyui.draw.Drawing): a shape layer each, kept and changed as they are. */
  def setFigures(figures: List[everyui.draw.Figure]): Unit = {
    var i = 0
    figures.foreach { f =>
      uiFigure(sg, i, f.path.ops.map(_.kind).mkString, f.path.ops.toList.flatMap(_.values),
        f.fill.map(_.toHexAlpha).getOrElse(""), f.stroke.map(_.toHexAlpha).getOrElse(""), f.width, f.evenOdd)
      i += 1
    }
    uiFigures(sg, i)
  }
  /** An edge `width` wide, inside the box: over its ground, round its corners and under what it holds (a layer of the
    * view's own, swift/runtime/LooksRuntime.swift), changing no size. */
  def setBorder(width: Double, hex: String): Unit = uiSetBorder(sg, width, hex)
  /** A radial gradient, its centre `x`, `y` and its radius in the app's units, its stops from the centre out. */
  def setRadialGradient(x: Double, y: Double, radius: Double, width: Double, height: Double, stops: String): Unit =
    uiSetGradient(sg, 0.0, x, y, math.max(0.0, radius), stops)
  /** How much of it shows, what it holds with it, by a gradient's alpha: linear at `angle` where `radius` is negative,
    * else radial about `x`, `y`; whole for `""`. */
  def setMask(angle: Double, x: Double, y: Double, radius: Double, stops: String): Unit =
    uiSetMask(sg, angle, x, y, radius, stops)
  /** Every shadow layer, each with its spread (`Shadow.encode`), in place of the one `setShadow` drew. */
  def setShadowLayers(layers: String): Unit = uiSetShadows(sg, layers)
  /** What shows through it blurred, its own content sharp; 0 for none: UIKit's own blur of what is under a view, as
    * strong as asked up to a deviation of 30 points. None where the view, or one it is in, is see-through as a whole or
    * masked, which UIKit does not blur behind. */
  def setBackdropBlur(radius: Double): Unit = uiSetBackdropBlur(sg, radius)

  /** A linear gradient over the box (`everyui.Gradient`'s encoding), on its ground, or none for `""`: every stop where
    * it lies, at CSS's angle. */
  def setGradient(angle: Double, stops: String): Unit = uiSetGradient(sg, angle, 0.0, 0.0, -1.0, stops)
  /** The letters painted with a gradient over the label's box, or in their own colour for `""`. */
  def setTextGradient(angle: Double, stops: String): Unit = uiSetTextGradient(sg, angle, stops)
  /** Core Animation keeps what each view drew: nothing to ask for. */
  def setCached(cached: Boolean): Unit = ()
  /** What the motion is for, told when it is set (a Roku logs it for everyui_debug_motion); nothing here. */
  def setMotionOwner(owner: () => String): Unit = ()
  /** Each track run by Core Animation, off the app's thread, again and again until others take its place or none: a
    * position and a turn added to the node's own, a size its own times the key's, an opacity in its place. */
  def setMotion(tracks: List[everyui.motion.Track]): Unit = {
    uiMotionStop(sg)
    var i = 0
    tracks.foreach { t =>
      uiMotion(sg, i, t.property, t.seconds, t.delay, t.keys.map(_.at), t.keys.map(_.a), t.keys.map(_.b))
      i += 1
    }
  }
  /** A soft shadow under the box, outside it alone, or none for `""`: drawn whole where the box cuts what it holds. */
  def setShadow(x: Double, y: Double, blur: Double, hex: String): Unit = uiSetShadows(sg,
    if (hex.isEmpty) "" else x.toString + " " + y.toString + " " + blur.toString + " 0.0 " + hex)
  /** Drawn `share` darker (0 as it is): the stand-in for a blur not drawn (`everyui.perf.Quality`), on a picture and on
    * a box with a solid ground. */
  def setDarken(share: Double): Unit = uiSetDarken(sg, share)
  /** A gaussian blur of deviation `radius` (the web's `filter: blur()`): an image node's picture blurred on the device
    * (Core Image); a container by UIKit's blur laid over it, kept to its box and with what shows through the box blurred
    * too; a label's letters by Core Image, past its box as the web's are, its own ground left sharp. */
  def setBlur(radius: Double): Unit = uiSetBlur(sg, radius)
  /** Each line of wrapped text `px` below the last: the gap the face leaves, opened or closed to that. */
  def setLineHeight(px: Double): Unit = uiSetLineHeight(sg, px)
  /** A variable face's optical sizing ("auto", "none", or "" for neither said) and axes (CSS's
    * `font-variation-settings`, "" for none), on a label or a field whose face has them; a run's own face is drawn as it
    * is. */
  def setFontAxes(opticalSizing: String, variations: String): Unit = if (text || field) {
    uiSetFontAxes(sg, opticalSizing, variations)
    // (the face afresh, without what the axes were before)
    if (fontFamily.nonEmpty) face()
  }
  /** Extra space after each letter, in points: UIKit's kern, which the measured width takes. */
  def setLetterSpacing(px: Double): Unit = uiSetLetterSpacing(sg, px)
  /** Slanted: the family's italic face where one is registered (Faces.italic, as Android draws it), else UIKit's italic
    * of the face where it has one, else its upright letters slanted; the measured width is the slanted words'. Upright
    * again is the face set afresh. */
  def setItalic(on: Boolean): Unit = if (on != italic) {
    italic = on
    face()
  }
  private var italic: Boolean = false
  private var fontFamily: String = ""
  private var fontWeight: Int = 400
  private var fontPoints: Double = 0.0
  /** A link is followed by its select; there is no address to show. */
  def setHref(href: String, newTab: Boolean): Unit = ()
  /** A drop-down draws itself here (`everyui.component.Select`): the node is its words. */
  def setOptions(labels: List[String]): Unit = ()
  /** A drop-down's look, its open list in the theme's colours: a browser's only, a drop-down drawing itself here. */
  def setDropDown(background: String, text: String, highlight: String, chosen: String, edge: String,
                  inset: Double): Unit = ()
  /** Styled runs in one label: each run's face, size, colour, ground, strike, underline, letter spacing and picture. On
    * an iPhone or an iPad a tap on a link follows it, a hold on it has its menu (`TextLinks`), and VoiceOver reaches each;
    * an Apple TV's are followed by the keys, as the component round them has it. */
  def setRuns(runs: List[everyui.text.TextRun], follow: String => Unit): Unit = {
    if (!text || runs.forall(RenderNode.plain)) setText(runs.map(r => r.text).mkString)
    else {
      words = runs.map(r => r.text).mkString
      styled = runs
      if (runs.exists(_.image.nonEmpty)) ApplePictures.lend()
      uiSetRuns(sg, runs.flatMap(fields))
      if (runs.exists(_.href.nonEmpty) && !Platform.tv()) {
        TextLinks.hear()
        uiFollowRuns(sg, follow)
      }
    }
    handed = runs
  }
  /** Whether the pictures among its runs' words that have more than one frame (a custom emoji, a GIF) move: off until
    * told. Each is a view of its own over its place, so the words are not drawn again for a frame */
  def setRunsPlaying(on: Boolean): Unit = uiSetRunsPlaying(sg, on)
  // the runs it was handed last, plain ones too: what a letter under a point is of (`runAt`)
  private var handed: List[everyui.text.TextRun] = Nil
  // the runs its words are drawn in, where they are
  private var styled: List[everyui.text.TextRun] = Nil
  // a run as the runtime reads one (`uiSetRuns`): its words, whether it has a face of its own, that face's file, weight
  // and size and whether its letters are to be slanted, its colour, its ground and the line under it, whether it is
  // struck and underlined, its letter spacing and its picture, where it goes and what that says, what it is when copied
  // (bold, slanted, struck, code, as the web's `data-run`), and whether its ground is a code word's
  private def fields(r: everyui.text.TextRun): List[String] = {
    val own = RenderNode.faced(r)
    val family = if (r.family.nonEmpty) r.family else fontFamily
    val weight = if (r.weight > 0) r.weight else fontWeight
    val sloped = r.italic || italic
    val slanted = if (own && sloped && family.nonEmpty) Faces.italic(family, weight) else None
    def said(on: Boolean): String = if (on) "1" else ""
    List(r.text, said(own), if (own) slanted.map(_.file).getOrElse(Faces(family, weight).file) else "", weight.toString,
      r.size.toString, said(own && sloped && slanted.isEmpty), r.color, if (r.mark.nonEmpty) r.mark else r.background,
      if (r.mark.nonEmpty) r.markLine else "", said(r.strike), said(r.underline),
      r.letterSpacing.map(_.toString).getOrElse(""), if (r.image.isEmpty) "" else Platform.address(r.image),
      r.href, r.title, (if (r.weight >= 600) "b" else "") + (if (r.italic) "i" else "") + (if (r.strike) "s" else "") +
        (if (r.family.toLowerCase.contains("mono")) "c" else ""), said(r.mark.isEmpty && r.background.nonEmpty))
  }
  /** The run drawn under `x`, `y` in its own box, where there is one: on a line's letters only, so a link wrapped over
    * two lines is found on either, and nothing between lines or beside them. */
  def runAt(x: Double, y: Double): Option[everyui.text.TextRun] = {
    val at = if (handed.isEmpty) -1 else uiLetterAt(sg, x, y)
    if (at < 0) None
    else {
      var rest = handed
      var past = 0
      while (rest.nonEmpty && at >= past + rest.head.text.length) {
        past += rest.head.text.length
        rest = rest.tail
      }
      rest.headOption
    }
  }
  /** Where the words from character `from` up to `to` of its runs' words are drawn, in its own box: a rectangle for each
    * stretch of a line, a picture reached whole. */
  def wordBoxes(from: Int, to: Int): Vector[everyui.spatial.Rect] =
    if (!text || to <= from) Vector.empty
    else {
      val sides = uiWordBoxes(sg, from, to).toVector
      Vector.tabulate(sides.size / 4)(i =>
        everyui.spatial.Rect(sides(i * 4), sides(i * 4 + 1), sides(i * 4 + 2), sides(i * 4 + 3)))
    }
  /** Labels sit where they are placed. */
  /** A shadow behind the letters, `blur` its spread, or none for `""`: the label's layer's, which follows its
    * glyphs. */
  def setTextShadow(x: Double, y: Double, blur: Double, hex: String): Unit = uiSetTextShadow(sg, x, y, blur, hex)
  /** An edge round the letters, `width` each side, or none for "" (the runtime's OutlinedLabel). */
  def setTextOutline(width: Double, hex: String): Unit = uiSetTextOutline(sg, width, hex)
  // what VoiceOver reads of it (`ReaderState`), made once something of it is said
  private var reader: ReaderState = null
  private def reading(): ReaderState = {
    if (reader == null) reader = new ReaderState()
    reader
  }
  // its view told what VoiceOver reads of it: a text's words are its own label's, read as they are
  private def sayToReader(): Unit = {
    val r = reader
    uiAccess(sg, text || r.element(), r.group(), r.named(), r.traits(), r.value(), r.description)
  }
  /** What it is to VoiceOver: its role as UIKit's traits (a button, a link, a header, a picture, a slider), its name as
    * its view's label, a heading's level in its value (UIKit has no level of its own). */
  def setSemantics(role: String, level: Int, label: String): Unit = {
    val r = reading()
    r.role = role
    r.level = level
    r.label = label
    sayToReader()
  }
  /** How it stands, as VoiceOver reads it: checked or not, expanded or not, and its number in its value; chosen as
    * UIKit's selected. Its description is its hint, as `setDescription` gives it. */
  def setSemanticState(range: Option[everyui.component.types.SemanticRange], checked: Option[Boolean],
                       expanded: Option[Boolean], selected: Option[Boolean], sort: String,
                       current: Boolean, description: String): Unit = {
    val r = reading()
    r.range = range
    r.checked = checked
    r.expanded = expanded
    r.selected = if (current) Some(true) else selected
    if (description.nonEmpty) r.description = description
    sayToReader()
  }
  /** The focus landed here: with VoiceOver on, its name where it was given none (`Access.nameOf`), which
    * `readerFocus` gives its view as VoiceOver's focus moves there. Pressing is the app's own select. */
  def accessibleFocus(click: () => Unit, name: () => String): Unit = if (uiVoiceOverOn()) reading().name = name()
  /** VoiceOver's focus moved to its view as the app's lands here (VoiceOver follows UIKit's focus, not the app's):
    * labelled by its name, else its own words, else the words of what labels it on the screen (`setLabelledBy`), and
    * hinted by its description and the words of what describes it on the screen (`describer`). */
  def readerFocus(describer: () => String, spoken: () => String): Unit = if (uiVoiceOverOn()) {
    val r = reading()
    val label = if (r.named().nonEmpty) r.named() else if (r.name.nonEmpty) r.name
      else r.labeller.map(l => l.getText()).getOrElse("")
    val shown = describer()
    val hint = if (shown.isEmpty || shown == r.description) r.description
      else if (r.description.isEmpty) shown else r.description + ". " + shown
    uiReaderFocus(sg, label, hint)
  }
  /** The row under a list's cursor (`VirtualList`): VoiceOver's focus moved to it, as the app's focus stays on the
    * list, named as a reader is told it. */
  def setActiveRow(row: RenderNode, name: () => String): Unit = if (uiVoiceOverOn()) uiReaderFocus(row.sg, name(), "")
  /** A field's list of completions: UIKit has no active row for a field, so where VoiceOver is on the lit row is read out
    * as it is lit, once, as Android has it. An Apple TV's fields have no typing to complete. */
  def setCompletionList(on: Boolean, list: Option[RenderNode], active: Option[RenderNode],
                        name: () => String): Unit = if (!Platform.tv() && uiVoiceOverOn()) {
    val said = if (active.isEmpty) "" else name()
    val r = reading()
    if (said != r.completion) {
      r.completion = said
      if (said.nonEmpty) uiAnnounce(said)
    }
  }
  /** A press keeps a field's focus: nothing here takes it. */
  def holdFocusOnPress(): Unit = ()
  /** A ring in `hex` round the view, outside its box, where the focus layer draws one for it (`Focus.ring`: an iPad's
    * or an iPhone's keyboard; on an Apple TV the app draws its focus), `width` wide and `offset` outside it (2.5 and 2
    * where negative), its corners the box's; "" takes it away. */
  def setFocusRing(hex: String, radius: Double, width: Double, offset: Double): Unit =
    uiSetFocusRing(sg, hex, width, offset)
  /** What a picture shows, in words: its name to VoiceOver, which reads it as a picture, and part of the name of what
    * holds it. Empty, it is decoration, and passed over. */
  def setAlt(text: String): Unit = if (text.nonEmpty || reader != null) {
    reading().alt = text
    sayToReader()
  }

  /** "start", "center" or "end", by the reading direction: the app's (`Platform.setDirection`), or the words' own. */
  def setTextAlign(align: String): Unit = if (align != textAlign) {
    textAlign = align
    uiSetTextAlign(sg, textAlign, textDirection)
  }
  /** Which way the words run: "" the app's, "auto" their own (the first letter with a direction, falling back to the
    * app's), "ltr" or "rtl". The side their lines start from follows. */
  def setTextDirection(value: String): Unit = if (value != textDirection) {
    textDirection = value
    uiSetTextAlign(sg, textAlign, textDirection)
  }
  /** A label breaks a word too long for its line where it must already. */
  def setWrapAnywhere(on: Boolean): Unit = ()
  /** Words that wrap are measured whole on one line here already, and wrap only at a width or a limit. */
  def setTextWhole(on: Boolean): Unit = ()
  /** Words cut short to fit (`TextView.maxWidth`, `maxLines`) are cut by measuring alone; words that wrap and are
    * given no width of their own wrap at `width` where they would run past it (kept to their box), the label as
    * wide. */
  def setTextLimit(width: Double, lines: Int): Unit = if (text && wrapping && explicitWidth < 0.0) {
    // (let go of the limit before first: a label in a face not named is measured by its view, which then still gave the
    // width it was held to, and held to the same width again it was taken to fit, and ran past it on one line)
    if (wrapLimit > 0.0) {
      wrapLimit = 0.0
      uiSetWidth(sg, 0.0)
    }
    if (width > 0.0 && wholeWidth() > width) {
      wrapLimit = width
      uiSetWidth(sg, width)
    }
  }
  /** Words cut by the platform itself as it draws them (Qt's layer): none here, where `TextView` measures and cuts
    * them, so it takes no cut (false). */
  def setTextCut(width: Double, lines: Int, side: String): Boolean = false
  /** Whether the platform's own cut (`setTextCut`) cut the words short: never here. */
  def textElided(): Boolean = false
  /** Whether words held to a limit (`setTextLimit`) wrap at it here: they do. */
  def wrapsToLimit(): Boolean = true
  /** Words measure as they will be drawn from the moment they are set. */
  def textMeasurable(ready: () => Unit): Boolean = true

  // ---- a field: on an iPhone or an iPad the platform's own (`field`: a UITextField, a UITextView for a box of lines,
  // FieldBox in swift/runtime/UniversalRuntime.swift), typed in where it is, as Android's EditText is; on an Apple TV a
  // line of text whose words the platform's keyboard asks for whole (TextInput, `Platform.editField`) ----
  /** What the field holds (on an Apple TV, the words it shows). */
  def getValue(): String = uiGetText(sg)
  /** Its words set, the caret after them; not while an input method is composing words the same as these (marked
    * text), which setting them again would end. */
  def setValue(value: String): Unit = setText(value)
  def setPlaceholder(text: String): Unit = if (field) uiFieldPlaceholder(sg, text)
  /** What the keyboard's return key says it does ("done", "search", "next", "go", "send"): its `returnKeyType`. */
  def setInputAction(action: String): Unit = if (field) uiFieldAction(sg, action)
  /** What the field asks for, by its `autocomplete` token (`Autofill.token`): its `textContentType` (so a sign-in
    * offers AutoFill and the Keychain's passwords, a code from Messages), the keyboard for it (an email address's, a
    * web address's, a phone number's, a number pad for digits, `numeric` whatever the token), a password's hidden
    * words, and capitals to start sentences and corrections offered (Android's `prose`) except where it holds a
    * sign-in, an address, a code or text meant as it is typed (`literal`), which neither. `section` and
    * `name` are the web's: UIKit has nothing for them. A field that offers `passkey`s is a username's, also where it
    * asks for an email address or nothing: iOS offers them over the keyboard of no other (`Passkeys.autofill`). On an Apple TV nothing fills a field
    * here. */
  def setAutofill(token: String, section: String, name: String, passkey: Boolean, literal: Boolean,
    numeric: Boolean): Unit =
    if (field) uiFieldHint(sg, if (passkey && (token.isEmpty || token == "email")) "username" else token, literal, numeric)
  // a form (`everyui.form.Form`) is a container here: nothing sends it but the app, and nothing offers to save it
  def onSubmit(f: () => Unit): Unit = ()
  def formDone(saved: Boolean): Unit = ()
  def setHiddenUsername(username: String): Unit = ()
  /** Every edit the person makes (typing, a paste, an input method's marked text, a dictation), with the field's
    * words; never the app's own `setValue`. */
  def onValue(f: String => Unit): Unit = if (field) uiFieldOnValue(sg, f)
  /** A paste (the edit menu's Paste, a keyboard's Cmd+V), put to `f` with its words before they land. On an Apple TV
    * there is no pasting: a field is written on the platform's keyboard. */
  def onPaste(f: String => everyui.component.types.PasteAction): Unit = if (field) uiFieldOnPaste(sg, (words: String) =>
    f(words) match {
      case everyui.component.types.PasteAction.Insert => "I"
      case everyui.component.types.PasteAction.Ignore => "N"
      case everyui.component.types.PasteAction.InsertText(other) => "T" + other
    })
  /** A paste's pictures (a screenshot, a photo copied), each handed over as a PNG with no name of its own, where
    * `wanted` says the field takes them now; the pasteboard's words beside them still paste as words. */
  def onPasteFiles(wanted: () => Boolean, f: List[everyui.file.PickedFile] => Unit): Unit =
    if (field) uiFieldOnPasteFiles(sg, wanted, (mime: String, bytes: Array[Byte]) =>
      f(List(everyui.file.PickedFile("", bytes.length.toLong, mime, everyui.async.Task.pure(bytes)))))
  /** The field taking the keyboard: a tap on it while it is edited, or the app's `focusInput`. */
  def onInputFocus(f: () => Unit): Unit =
    if (field) uiFieldOnFocus(sg, f) else if (rich != null) rich.focusHeard(f)
  /** The keyboard gone from the field: put away, another field taking it, `focusInput(false)`, or its return key where
    * the app hears that (`onInputAction`), as the web's blur and Android's Done. */
  def onInputDone(f: () => Unit): Unit = if (field) uiFieldOnDone(sg, f)
  /** The keyboard's return key in a field of one line, after `onInputDone`, as Android's action key is heard. A field
    * whose app does not hear it hears Enter instead, pressed and let go as a keyboard's is (a TextInput's submit). */
  def onInputAction(f: () => Unit): Unit = if (field) uiFieldOnAction(sg, f)
  def selectAllInput(): Unit = if (field) uiFieldSelect(sg, 0, getValue().length)
  /** All of its words chosen as it takes the keyboard, so what is typed next replaces them; not on an Apple TV, whose
    * fields are only their words, edited in the platform's keyboard. */
  def setSelectOnFocus(on: Boolean): Unit = if (field) uiFieldSelectOnFocus(sg, on)
  /** Whether an input method is composing words in the field (its marked text: a Japanese or Chinese keyboard's before
    * they are chosen), not yet the field's own. An Apple TV's keyboard composes its own before it hands them over. */
  def inputComposing(): Boolean = field && uiFieldComposing(sg)
  /** Where the caret is, in characters from the start: the start of what is chosen. On an Apple TV, which has no caret,
    * 0. */
  def getCaret(): Int = if (field) uiFieldSelection(sg, false) else 0
  def setCaret(at: Int): Unit = if (field) uiFieldSelect(sg, at, at)
  /** Where what is chosen starts and ends, in characters: the caret, both, where nothing is. On an Apple TV nothing is
    * chosen: a field's words are asked for whole (`Platform.editField`), the caret after them. */
  def getSelectionStart(): Int = getCaret()
  def getSelectionEnd(): Int = if (field) uiFieldSelection(sg, true) else 0
  def setSelection(start: Int, end: Int): Unit = if (field) uiFieldSelect(sg, start, end)
  /** `start` to `end` replaced by `words` as the keyboard types (UIKit's undo takes it back), the caret after them, and
    * told as an edit is. */
  def replaceInput(start: Int, end: Int, words: String): Unit = if (field) uiFieldReplace(sg, start, end, words)
  /** What is chosen, told as it changes: the caret moved, words chosen, typing. */
  def onSelection(f: (Int, Int) => Unit): Unit = if (field) uiFieldOnSelection(sg, f)
  /** Out of use: VoiceOver hears it as not enabled (UIKit's trait), and a field takes no typing; on an Apple TV a field
    * is only its words, and the app dims it. */
  def setDisabled(disabled: Boolean): Unit = {
    reading().disabled = disabled
    sayToReader()
    if (field) uiFieldEnabled(sg, !disabled)
  }
  /** Put up over everything as a dialog (`Modal`): VoiceOver stays in it (its view's accessibilityViewIsModal), and what
    * is under it is passed over (`setReaderHidden`). */
  def setModal(on: Boolean): Unit = uiSetModal(sg, on)
  /** Passed over by VoiceOver, with all it holds (its view's accessibilityElementsHidden): what a dialog covers. */
  def setReaderHidden(hidden: Boolean): Unit = uiReaderHidden(sg, hidden)
  /** An embed whose guest paints its ground itself (`Embed.groundByGuest`): nothing to change, its page's clear parts
    * showing what is behind. */
  def setGroundByGuest(on: Boolean): Unit = ()
  /** What shows its name on the screen: UIKit has no relation for it, so its words name this one's view where it has no
    * name of its own, read as VoiceOver comes to it, by the app's focus (`readerFocus`) or by a finger. */
  def setLabelledBy(label: Option[RenderNode]): Unit = {
    reading().labeller = label
    label match {
      case Some(l) => uiSetLabelledBy(sg, l.sg)
      case None => uiSetLabelledBy(sg, null)
    }
  }
  /** What shows its description on the screen: UIKit has no relation for it; its words, as they are when VoiceOver comes to
    * it, are said in the hint, after this one's own description. */
  def setDescribedBy(by: Option[RenderNode]): Unit = by match {
    case Some(d) => uiSetDescribedBy(sg, d.sg)
    case None => uiSetDescribedBy(sg, null)
  }
  /** Read-only: its words can be chosen and copied, but it takes no typing or paste and brings up no keyboard. On an
    * Apple TV a field is only its words, and new ones are asked for by the app (`Platform.editField`), which a
    * read-only field does not do: there is nothing to stop. */
  def setReadOnly(on: Boolean): Unit = if (field) uiFieldReadOnly(sg, on)
  /** A box of lines' words' height as its UITextView lays them out (with no inset, as a TextView's words are), told as
    * its words, its width or its face change, so a growing TextArea is as tall as the field draws its lines; never on
    * an Apple TV, where a TextView measures them. */
  def onWordsHeight(f: Double => Unit): Unit = if (field) uiFieldOnHeight(sg, f)
  /** Where a box of lines' caret is in its box, the top and the height of its line (its words' scroll taken), its words
    * brought to it first where `show` (`scrollRangeToVisible`); (0, 0) for a field of one line, and on an Apple TV,
    * whose fields have no caret. */
  def caretLine(show: Boolean): (Double, Double) =
    if (!field) (0.0, 0.0)
    else {
      val top = uiFieldCaretTop(sg, show)
      (top, uiFieldCaretHeight(sg))
    }

  def setScrollContained(on: Boolean): Unit = ()
  /** The keyboard given to the field (on an iPhone, the one on the screen comes up) or taken away from it: its touches
    * are its own only while it has it, so until then a tap or a drag on it is the app's (the component it is in starts
    * editing it; a scroll it is in takes the drag), as Android's FieldView is. A rich editor's is taken away by this, and
    * given by `focusRich`. On an Apple TV, nothing. */
  def focusInput(on: Boolean): Unit =
    if (field) uiFieldFocus(sg, on) else if (rich != null && !on) rich.blur()
}

object RenderNode {
  /** Whether a run is drawn in a face of its own, and whether it is drawn as the paragraph in every way. */
  private[render] def faced(r: everyui.text.TextRun): Boolean =
    r.family.nonEmpty || r.weight > 0 || r.italic || r.size > 0.0
  private[render] def plain(r: everyui.text.TextRun): Boolean = !faced(r) && r.color.isEmpty && r.background.isEmpty &&
    r.mark.isEmpty && !r.strike && !r.underline && r.letterSpacing.isEmpty && r.image.isEmpty && r.href.isEmpty

  /** How many lines `text` was written with: one, and one more for each line break. */
  def lineCount(text: String): Int = {
    var lines = 1
    var i = 0
    while (i < text.length) {
      if (text.charAt(i) == '\n') lines += 1
      i += 1
    }
    lines
  }
}

/** Backend node factories. */
object Nodes {
  /** A rich document's editing surface (everyui.rich.RichTextEditor): a UITextView on an iPhone or an iPad
    * (AppleRichEditor); none on an Apple TV (`Platform.richEditing`). */
  def richEditor(): RenderNode = if (Platform.tv()) container() else {
    val node = new RenderNode(uiRich())
    node.rich = new AppleRichEditor(node.sg)
    node
  }

  /** A form (`everyui.form.Form`): a container here. */
  def form(kind: String): RenderNode = container()

  /** A page of the web: a WKWebView on iOS, its page lent `<bridge>.postMessage("...")`; an empty view on tvOS,
    * which has no WebKit. */
  def web(bridge: String): RenderNode = {
    followScheme()
    new RenderNode(uiWeb(bridge))
  }

  // the theme's colour scheme (Theme.colorScheme) given to sandboxed pages' framing documents (uiWebScheme), from the
  // first page on and as it changes, as the web's app document declares it: a page of the same scheme is drawn clear
  // over its frame rather than on an opaque canvas of its own
  private var followingScheme = false
  private def followScheme(): Unit = if (!followingScheme) {
    followingScheme = true
    uiWebScheme(reactify.Val.untracked(everyui.theme.Theme.colorScheme()))
    everyui.theme.Theme.colorScheme.attach(scheme => uiWebScheme(scheme))
  }

  /** An embed's box (everyui.component.Embed): for a `site`, where guests run (`Platform.embeds`), a WebKit view showing it
    * from the app's bundle; otherwise a plain view, which holds its fallback. */
  def embed(name: String, site: everyui.component.EmbedSite): RenderNode =
    if (site == null || !Platform.embeds()) container()
    else new RenderNode(uiGuest(name, site.root, site.page, everyui.component.EmbedGuest.script))

  /** The root view controller's render root; and the drive's answers (everyui.drive.Drive) lent the runtime, where the
    * build takes a test's input (tools/apple-drive.sh). */
  def root(): RenderNode = {
    AppleWindow.start()
    if (uiDriveOn()) uiOnDrive((line: String) => everyui.drive.Drive.answer(line))
    // which scrolls a flick still carries on, for the finger put down on one (HandsRuntime.swift's glidingScroll)
    everyui.event.Gliding.told = (node: RenderNode, on: Boolean) => uiSetGliding(node.sg, on)
    new RenderNode(uiRoot())
  }
  /** A paragraph of styled runs (`everyui.component.RichText`): a text node here, which draws them. */
  def richText(): RenderNode = text()

  /** A text node — a `UILabel`. */
  def text(): RenderNode = label(uiText())
  /** A container — a `UIView` other nodes are appended to. */
  def container(): RenderNode = new RenderNode(uiContainer())
  /** A drawing (everyui.draw.Drawing): a container, whose view draws its figures (`setFigures`). */
  def drawing(): RenderNode = container()
  /** A text field: on an iPhone or an iPad a UITextField (`Platform.nativeInput`), hiding what is typed for a secret,
    * with no box or padding of its own; on an Apple TV a line of text, which TextInput fills from the platform's
    * keyboard. */
  def input(secure: Boolean): RenderNode = if (Platform.tv()) label(uiText()) else field(uiField(secure, false))
  /** A box of lines to type in: on an iPhone or an iPad a UITextView, with no box or inset of its own; on an Apple TV a
    * line of text, as a field is. */
  def textArea(): RenderNode = if (Platform.tv()) label(uiText()) else field(uiField(false, true))

  // a field's node, which knows it is one
  private def field(sg: SGNode): RenderNode = {
    val node = new RenderNode(sg)
    node.field = true
    node
  }
  /** A link: a container; its select follows it. */
  def link(): RenderNode = container()
  /** A drop-down draws itself here: its node is a line of text. */
  def select(): RenderNode = text()

  /** A Material Icons glyph, by codepoint, `size` pixels. */
  def icon(glyph: String, size: Double): RenderNode = {
    val node = label(uiText())
    node.setFont("Material Icons", 400, size)
    node.setText(glyph)
    node
  }
  /** A video: VLCKit's player drawing into the view (swift/runtime/MediaRuntime.swift); an empty view in an app built
    * without VLCKit. */
  def video(): RenderNode = new RenderNode(uiMedia(true))
  /** Sound: VLCKit's player with nothing to draw, a view taking no room. */
  def audio(): RenderNode = new RenderNode(uiMedia(false))

  /** An image node: a `UIImageView` whose picture comes from the app bundle, a file, a `data:` address or the network
    * (swift/runtime/UniversalRuntime.swift's Pictures). */
  def image(uri: String, width: Double, height: Double): RenderNode = {
    val node = new RenderNode(uiImage("", width, height))
    node.setImageSource(uri)
    node
  }

  // a label's node, which knows it is one
  private def label(sg: SGNode): RenderNode = {
    val node = new RenderNode(sg)
    node.text = true
    node
  }
}

/** The handful of non-render platform services the slice needs. */
object Platform {
  // the app's windows followed before anything of its is made, where it may have several (an iPad's)
  private val windowed: Boolean = AppleWindow.start()
  // the window acting's own: its path, its values, and who hears it
  private def facts: AppleWindow = AppleWindow.current

  /** The sizes of `nodes` (`MeasuredFeature`'s batch), each read in turn. */
  def sizesOf(nodes: List[RenderNode]): List[(Double, Double)] = nodes.map(_.getSize())

  /** Whether this platform has a browser engine to lend a page (Nodes.web): WebKit on iOS, none on tvOS. */
  def webViews(): Boolean = uiWebViews()
  /** One web view made ready, its page process started, for the next page to take (WebView.prewarm): on iOS. */
  def prewarmWeb(): Unit = uiWebPrewarm()
  /** Whether a sound or a video of `contentType` plays `in` a WebView's page or a player: a page's in WebKit on iOS
    * (MP4, MOV, HLS, MP3, AAC, M4A, WAV, FLAC; not WebM or Ogg), none on tvOS, where no page shows; a player's in VLCKit,
    * which plays every one of them, WebM, Ogg and MKV too. */
  def canPlay(contentType: String, in: everyui.media.PlayIn): Boolean = everyui.media.MediaTypes.isMedia(contentType) &&
    (in == everyui.media.PlayIn.VideoView || (webViews() && everyui.media.MediaTypes.listed(contentType, List("video/mp4",
      "video/x-m4v", "video/quicktime", "application/vnd.apple.mpegurl", "application/x-mpegurl", "audio/mpeg",
      "audio/mp3", "audio/mp4", "audio/x-m4a", "audio/aac", "audio/wav", "audio/x-wav", "audio/wave", "audio/flac",
      "audio/x-flac"))))
  /** Whether a web guest runs in an embed here: on an iPhone or an iPad, in an app whose bundle carries a guest's files
    * (AppleApp.embeds); an Apple TV has no engine to run one. */
  def embeds(): Boolean = uiEmbedsHere()
  /** Why what is behind a WebView does not show through it where its page is clear (`WebView.seenThrough`): None on
    * iOS, whose WebKit view is drawn clear in place; tvOS has no web engine. */
  def webNotSeenThrough(): Option[String] = if (webViews()) None else Some("tvOS has no web engine")
  /** Whether a WebView says where its page has gone and asks of where it goes (`WebView.followsAddress`,
    * `stopsNavigations`), and why it has no profile of its own (`whyNotFresh`): all of it on iOS, none on tvOS. */
  def webFollowsAddress(): Boolean = webViews()
  def webStopsNavigations(): Boolean = webViews()
  def webNotFresh(): Option[String] = if (webViews()) None else Some("tvOS has no web engine")
  /** The same of an embed's guest (`Embed.seenThrough`): None where guests run, in views drawn clear in place. */
  def embedNotSeenThrough(): Option[String] =
    if (embeds()) None
    else if (webViews()) Some("the app's bundle has no guest's files (AppleApp.embeds)")
    else Some("tvOS has no web engine")

  /** Whether what plays can go on in a corner of whatever the viewer does next (AVPictureInPictureController): not where
    * the device has none, where the app's Info.plist has no `audio` among its UIBackgroundModes, nor of what only VLC
    * plays (MKV, a pinned origin's, one with a Cookie or a Referer). With nothing playing, whether it can at all. */
  def corners(): Boolean = uiCorners()

  /** The video on the screen sent there, which takes a moment: it hears `corner` once it is there, `cornerback` and
    * `cornerclosed` after, or `cornererror`. Only while the app is in front. */
  def toCorner(): Boolean = uiToCorner()

  /** What to do when the app is at the front again after being away: active again after it resigned (another app
    * opened over it, the TV's own home screen or app switcher, the device asleep), told once and never at launch. On an
    * iPad with several windows each is away and back by itself (its scene's). */
  def onResume(f: () => Unit): () => Unit = facts.onResume(f)

  /** Said by the platform when it happens: a frame first, so what moved on while the app was away is drawn. */
  def resumed(): Unit = facts.resumed()

  /** What to do when the app goes away from the front: another app has the screen, or the device is going to sleep.
    * A player wants to know, because nobody is watching it now. Returns what stops it being told. */
  def onAway(f: () => Unit): () => Unit = facts.onAway(f)

  /** Said by the platform when it happens. */
  def away(): Unit = facts.away()

  /** `f` told as the platform says memory is short, on the main queue, after EveryUI's own caches are let go
    * (`everyui.perf.MemoryPressures`): here the system's memory warning (uiOnMemoryWarning), a critical pressure, the
    * app being next to be ended for it. The runtime's decoded pictures are an NSCache, which lets them go of itself.
    * Returns what stops it being told. */
  def onMemoryPressure(f: everyui.MemoryPressure => Unit): () => Unit = {
    if (!memoryWatched) {
      memoryWatched = true
      uiOnMemoryWarning(() => everyui.perf.MemoryPressures.press(everyui.MemoryPressure.Critical))
    }
    everyui.perf.MemoryPressures.listen(f)
  }
  private var memoryWatched = false

  /** The app asks before it is left while a guard answers true elsewhere; a TV's Back or Home from the first screen
    * leaves without asking, so nothing is held here. What removes it. */
  def leaveGuard(guard: () => Boolean): () => Unit = () => ()
  def leaveGuardWhile(flag: reactify.Val[Boolean]): () => Unit = () => ()
  /** Leave the app as Back from its first screen does: nothing, and false. The system leaves the app on the Menu press it
    * does not take, and gives an app no way to go to the background by itself. (0.1.119) */
  def leaveApp(): Boolean = false

  def log(message: String): Unit = uiLog(message)
  def logError(message: String, t: Throwable): Unit = uiLog("ERROR " + message + ": " + t.getMessage)
  def ticks(): Double = uiTicks()
  /** Each frame the app runs, `f(ms, buildMs)`, on the main thread: from when the display asked for it until UIKit and
    * Core Animation had laid it out, drawn it and handed it on to be shown, and how much of that had passed once the app
    * was done with it. What the system's render server does after is in neither: nothing tells an app that. */
  def frameTimings(f: (Double, Double) => Unit): Boolean = {
    uiFrameTimes(f)
    true
  }
  /** Frames on demand (`everyui.task.Frames`): the app asks for each frame it needs, and the display link is stopped
    * while nothing moves or changes. */
  def framesOnDemand(): Boolean = true
  /** `f` once, on the display's next frame (a CADisplayLink's), before it is drawn. None comes while the app is in the
    * background: it is run as the app is back. */
  def nextFrame(f: () => Unit): Unit = uiNextFrame(f)
  def animate(tick: () => Unit): Unit = uiAnimate(tick)

  /** Assets live in the app bundle; the runtime resolves a site-absolute path against it. */
  def resolvePath(path: String): String = path

  /** Decode `uri` and report its natural size (an SVG's own), 0 x 0 where it cannot be had or decoded, which is logged
    * once for the address (ApplePictures): an Avatar keeps its initial. Only its header is read for it. */
  def loadImage(uri: String, loaded: (Double, Double) => Unit): Unit = {
    ApplePictures.lend()
    val at = address(uri)
    val in = everyui.Window.asked
    ApplePictures.asking(at)
    uiLoadImage(at, (w: Double, h: Double) => {
      // the status it was refused with, where the server said one
      if (w <= 0.0 || h <= 0.0) ApplePictures.refusal(at).foreach(s => everyui.image.PictureLoad.refused(uri, s))
      // and why, on an origin held to a key
      if (w <= 0.0 || h <= 0.0) ApplePictures.reason(at).foreach(r => everyui.image.PictureLoad.refusedAs(uri, r))
      // one the server says is not there (404, 410) is asked again only a few times (`everyui.image.PictureLoad`)
      if ((w <= 0.0 || h <= 0.0) && ApplePictures.notThere(at)) everyui.image.PictureLoad.missing(uri)
      if (windowed && in != null && in.isOpen) in.within(loaded(w, h)) else loaded(w, h)
    })
  }

  /** Where `uri` is read from: a site-absolute path (`/api/portrait/3`) from the app's server (`origin`) where the
    * bundle holds no file there and there is a server to ask, as Android has it; anything else as it is. */
  def address(uri: String): String =
    if (!uri.startsWith("/") || uri.startsWith("//")) uri
    else {
      val server = origin()
      if (server.isEmpty || uiBundled(uri)) uri else server.stripSuffix("/") + uri
    }
  /** The picture at `uri` as `across` by `down` cells, each its average colour (0xRRGGBB, row by row): what words over
    * it are judged against (`everyui.access.Access`). Drawn eight times as fine and each cell's pixels averaged, off the
    * main thread. Nothing where it cannot be had. */
  def pictureCells(uri: String, across: Int, down: Int, read: List[Int] => Unit): Unit = {
    ApplePictures.lend()
    uiPictureCells(address(uri), across, down, read)
  }

  /** Bundled faces are registered at launch. */
  def loadFont(family: String, weight: Int, loaded: () => Unit): Unit = loaded()

  /** Fonts are registered at launch, so this runs `f` now. */
  def whenFontsReady(f: () => Unit): Unit = f()

  /** A bundle-relative image path. */
  def imagePath(name: String): String = "/images/" + name

  /** What the app runs on, by UIKit's idiom ("tv", "phone", "pad", "mac"): one emitted app serves an Apple TV, an
    * iPhone and an iPad, so it is asked as the app runs, once. */
  def idiom(): String = {
    if (idiomRead.isEmpty) idiomRead = uiIdiom()
    idiomRead
  }
  private var idiomRead: String = ""
  /** Whether this is an Apple TV, driven by its remote. */
  def tv(): Boolean = idiom() == "tv"

  /** An Apple TV is TvOS; an iPhone, an iPad (and an iPad app on a Mac) are IOS. */
  def kind: PlatformKind = if (tv()) PlatformKind.TvOS else PlatformKind.IOS
  /** An Apple TV has a remote and nothing else. An iPhone or an iPad is touched, and focuses as Android's phones and
    * tablets do (the pointer-focus ruling: nothing shown focused until keys move the focus); an iPad with a trackpad or
    * a mouse has a pointer too, and one with a keyboard keys. */
  def pointerSupport(): Boolean = !tv() && uiHasPointer()
  def touchSupport(): Boolean = !tv()
  def remoteNavigation(): Boolean = tv()
  def keyboardSupport(): Boolean = !tv() && uiHasKeyboard()

  /** The shared ScrollContainer scrolls. */
  def nativeScroll(): Boolean = false
  /** The browser (or the app that owns the address) at `url`, by the system (UIApplication.open). An Apple TV has no
    * browser, so a web address opens nothing there, and an app's own scheme only where that app is installed: what
    * nothing opens is logged and nothing happens, as a link that cannot open does nothing elsewhere. `done` is told the
    * system's answer. */
  def openUrl(url: String, done: Boolean => Unit = _ => ()): Unit = {
    val in = everyui.Window.asked
    uiOpenUrl(url, (opened: Boolean) => if (windowed && in != null && in.isOpen) in.within(done(opened)) else done(opened))
  }
  /** An app has no page to leave: the system opens `url`. */
  def navigate(url: String): Unit = openUrl(url)
  /** An Apple TV app has no title bar. */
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

  /** Whether a `Backdrop` plays a video behind a screen (`videoSource`): where the app is built with what
    * plays it. It has no sound, and touches neither the audio session nor what the system says is playing. */
  def backdropVideo(): Boolean = uiMediaPlays()

  /** A light tick under the finger (`everyui.event.Haptics`): an iPhone's selection, which it gives as System Haptics
    * is set; none on an Apple TV. */
  def hapticTick(): Unit = uiHapticTick()

  /** Whether people ask for less motion (`everyui.motion.ReduceMotion`): Reduce Motion in Accessibility. */
  def reduceMotion(): Boolean = uiReduceMotion()
  /** The setting as it changes, read again as the app comes back to the front. */
  def watchReduceMotion(f: Boolean => Unit): Unit = everyui.app.AppFront.onResume(() => f(reduceMotion()))
  /** The text size the person chose on an iPhone or an iPad (Larger Text, Dynamic Type), as a scale of the default:
    * body text's size at their size over its size at Large, as Android's font scale. 1 on an Apple TV. */
  def systemTextScale(): Double = if (tv()) 1.0 else uiTextScale()
  /** The text size as the person changes it, told at once (the system says so as it changes). */
  def watchTextScale(f: Double => Unit): Unit = if (!tv()) uiOnTextScale(f)
  /** No setting for more time to read or act is read here: 1. */
  def timeScale(): Double = 1.0
  /** The system's light or dark on an iPhone or an iPad, as it changes; a television's apps are dark, and the Apple
    * TV's appearance is not read. */
  def systemColorScheme(): String = if (tv()) "dark" else uiColorScheme()
  def watchColorScheme(f: String => Unit): Unit = if (!tv()) uiOnColorScheme(f)
  /** `words` read out by VoiceOver when it next can, where it is on (a new message in a chat). */
  def announce(words: String): Unit = uiAnnounce(words)
  /** At once: VoiceOver has no other way to say it than `announce`. */
  def alert(words: String): Unit = announce(words)
  /** An Apple TV and an iPhone show none; an iPad with several windows lists them by it. */
  def setTitle(title: String): Unit = if (windowed) uiWindowTitle(title)
  /** A count of what is new on the app's icon on an iPhone or an iPad, once the person allows notifications (iOS shows
    * it by the same leave), and none at 0; never where the app's Info.plist says EveryUINoIconBadge. Nothing on an Apple
    * TV. */
  def setBadge(count: Int): Unit = if (!tv()) uiNoticeBadge(count)
  /** Whether the person lets the app show notifications (`showNotice`), read as it is first asked and whenever the app
    * comes back to the front: `Refused` until iOS has answered the first time, and always on an Apple TV. */
  def notificationPermission: reactify.Val[everyui.Permission] = AppleNotices.permission
  /** The system's prompt on an iPhone or an iPad, which iOS shows once. */
  def askNotificationPermission(): Unit = AppleNotices.ask(_ => ())
  /** A notification of the app's own on an iPhone or an iPad (`AppleNotices`); none on an Apple TV. */
  def showNotice(notice: everyui.push.Notice, onClick: () => Unit): Unit = AppleNotices.show(notice, onClick)
  /** Whether copyText reaches a clipboard: the pasteboard on an iPhone or an iPad; an Apple TV has none to paste from,
    * so a caller offers something else there. */
  def clipboard(): Boolean = !tv()
  /** Whether people select text (`Component.selectable`): with a finger on an iPhone or an iPad; nobody does on an Apple
    * TV. */
  def selectsText(): Boolean = !tv()
  def selectedText(): String = if (tv()) "" else TextSelection.text()
  /** The words selected, as HTML and as text (`Clipboard.selection`), where they lie in views that say how they copy. */
  def selectedRich(): Option[(String, String)] = if (tv()) None else TextSelection.selection()
  /** `text` on the pasteboard, in place of what was there: nothing on an Apple TV. */
  def copyText(text: String): Unit = if (!tv()) uiClipboardSet(text, "")
  /** `text` on the pasteboard, then `done` told whether it was put there: false on an Apple TV, which has none. */
  def copyThen(text: String, done: Boolean => Unit): Unit = if (tv()) done(false) else {
    uiClipboardSet(text, "")
    done(true)
  }
  /** `html` and `text` on the pasteboard together: an app that takes styled words pastes the HTML, any other the
    * text. */
  def copyRich(html: String, text: String): Unit = if (!tv()) uiClipboardSet(text, html)
  /** The screen kept on (while something is shown that is meant to be watched without a touch), or let dim, lock or
    * go to the screen saver again: the system's idle timer off, or on. */
  def keepAwake(on: Boolean): Unit = uiKeepAwake(on)
  /** The app named (`My App (com.example.app)`) to the servers its pictures come from, as their User-Agent. */
  def identify(app: String): Unit = uiPictureAgent(app)
  /** Nothing here can scale the screen's colours: an app that wants it dimmed does it itself. */
  def tint(red: Double, green: Double, blue: Double): Boolean = false

  /** No address bar, but a path all the same, as Android has one: the one a notification opened the app at (`openAt`), and
    * whatever the app pushes after, which a screen with parameters reads them from (`PathActivation`). */
  def path(): String = {
    val here = facts
    if (!pathAsked) {
      pathAsked = true
      val opened = uiOnOpenPath(p => openAt(p))
      // (the first window's, which the system opened)
      if (opened.nonEmpty && here.id == 1 && here.path.isEmpty) here.goTo(opened)
    }
    here.path
  }
  def pushPath(path: String): Unit = facts.goTo(path)
  private var pathAsked: Boolean = false
  /** The app opened at `path` by the system: where its screens start, or, once they run, where they go, in the window
    * acting. With every window closed, the one that comes next starts there. */
  private[render] def openAt(path: String): Unit =
    if (path.nonEmpty) {
      if (windowed && !everyui.Window.current.isOpen) uiWindowStart(path)
      else everyui.app.screen.ScreenManager.running match {
        case Some(m) => m.go(path)
        case None => facts.goTo(path)
      }
    }
  def onPath(f: String => Unit): Unit = ()

  /** One thread: `f` runs now. */
  /** No browser history here: the screen manager keeps its own. */
  def historyBack(): Boolean = false

  /** No address bar: the path is the app's alone, set in place of the one it had. */
  def replacePath(path: String): Unit = facts.goTo(path)

  /** No path history here, so nothing to start afresh (`ScreenManager.clearHistory` forgets the screens). (0.1.119) */
  def clearPaths(): Unit = ()

  /** No browser history here: the screen manager keeps its own. */
  def historyForward(): Boolean = false

  /** No path history here: nothing to go back or forward to, and no step. */
  def canGoBack: reactify.Val[Boolean] = noSteps
  def canGoForward: reactify.Val[Boolean] = noSteps
  private val noSteps = reactify.Var[Boolean](false)
  def back(): Boolean = false
  def forward(): Boolean = false

  /** A value kept for this window alone, as long as it is open: where the app has one, for this run of it. "" when there is
    * none. */
  def windowSetting(name: String): String = facts.settings.getOrElse(name, "")

  /** Keep `value` under `name` for this run; "" forgets it. */
  def saveWindowSetting(name: String, value: String): Unit = {
    val f = facts
    f.settings = if (value.isEmpty) f.settings - name else f.settings + (name -> value)
  }

  /** The time zone the device is set to, by its name for it. */
  def timeZone(): String = uiTimeZone()

  /** `f` told as the time zone changes (everyui.date.TimeZones). What stops it being told. */
  def onTimeZone(f: () => Unit): () => Unit = everyui.date.TimeZones.onChange(f)

  /** Nothing is opened outside the app here. */
  def openUrlLater(waiting: String = ""): everyui.app.UrlTarget =
    new everyui.app.UrlTarget(url => openUrl(url), () => ())

  /** A moment marked (everyui.perf.Marks), logged where the app was launched with `marks=1`, for a check to read. */
  def marked(name: String, at: Double): Unit = if (launchArg("marks") == "1") log("[mark] " + name + " " + at.toString)
  /** A check a harness reads (`everyui.access.Access.expose`): a web page's alone, so nothing here. */
  def expose(name: String, f: () => String, json: Boolean): Unit = ()

  /** The app has the screen, or it does not: its focus is coming back to the front (`onResume`). Of an iPad's several
    * windows, the one last used has it, while it is in front. */
  def onFocus(f: () => Unit): () => Unit = facts.onFocus(f)

  /** Its focus lost is its going away (`onAway`); of several windows, another being used is too. */
  def onBlur(f: () => Unit): () => Unit = facts.onBlur(f)

  /** Whether the app has the screen now: active, and not resigned or in the background since (`onResume`, `onAway`). Of
    * several windows, whether this is the one last used. */
  def windowFocused(): Boolean = facts.focused()

  /** What to do as the window is closed for good, of an iPad's several, or as the system ends the app while it runs
    * (UIKit's willTerminate: swiped away while it is in front, or working in the background). Only what can be done at once, then and there. An app away for long is asleep, and is
    * ended with no word: what must be kept is kept as it goes away (`onAway`). What stops it being told. */
  def onClose(f: () => Unit): () => Unit = {
    if (!endHeard) {
      endHeard = true
      uiOnClosing(() => everyui.Window.all.foreach(w => w.within(AppleWindow.of(w).closing())))
    }
    facts.onClose(f)
  }
  private var endHeard = false

  /** Another window of this app at `path` (in the app: `/w/3`, never another site), in this process, on an iPad whose app's
    * build asks for several (`AppleApp.windows`): a scene of its own, its content made by what the app gave `Window.each`
    * with it acting. True where iPadOS was asked for it, which brings it a moment after, beside this one or over it as the
    * person has their windows; where it is and how large is theirs and iPadOS's to say, so `geometry` is not used. Under a
    * `name`, the window of that name put away or left by an earlier run is brought back in its place. False on an iPhone
    * and an Apple TV, and in an app that did not ask: they have one window. */
  def openWindow(path: String, geometry: Option[everyui.WindowGeometry] = None, name: String = ""): Boolean =
    windowed && path.startsWith("/") && !path.startsWith("//") && uiWindowOpen(path, name)

  /** Whether a rich document is edited in place here (everyui.rich.RichTextEditor): on an iPhone and an iPad; on an Apple
    * TV, which has no typing in place, its Markdown instead. */
  def richEditing(): Boolean = !tv()

  /** The screen's safe area, in the app's units: on an iPhone or an iPad what the status bar, the Dynamic Island or the
    * camera's cutout, the home indicator and the rounded corners take from each edge, which the app is already laid out
    * inside (the root is placed there, as Android's is), following a rotation and an iPad's split view. None on an Apple
    * TV, whose whole screen is the app's as a Roku's is: an app keeps its own margins from a television's edges. */
  def safeArea(): everyui.layout.Insets = {
    val scale = everyui.theme.UiScale()
    everyui.layout.Insets(uiSafeInset(0) / scale, uiSafeInset(1) / scale, uiSafeInset(2) / scale, uiSafeInset(3) / scale)
  }

  /** The whole window in the app's units, from the root's top left, where it reaches past the safe area the app is laid
    * out in: an iPhone's or an iPad's, the same while a keyboard is up. None on an Apple TV. */
  def windowBox(): Option[everyui.spatial.Rect] = if (tv()) None else {
    val safe = safeArea()
    val scale = everyui.theme.UiScale()
    Some(everyui.spatial.Rect(0.0 - safe.left, 0.0 - safe.top, uiScreenWidth() / scale + safe.left + safe.right,
      uiScreenHeight() / scale + safe.top + safe.bottom))
  }

  /** What the window shows outside the screen the app is laid out in (a phone's bars, round a cutout), as a dialog's
    * sheet covers the screen: `hex`, or the theme's background for "". Followed on an iPhone or an iPad while a picture
    * is drawn there (`RenderNode.setPastScreen`); otherwise its bars keep the root's own colour. An Apple TV has nothing
    * outside it. */
  def setEdges(hex: String): Unit = uiSetEdges(hex)
  /** Whether a page declares the theme's colour scheme: there is no page here, so nothing is declared. */
  def declareColorScheme(on: Boolean): Unit = ()

  /** The app cannot start itself again into a new build here. */
  def reload(): Boolean = false

  /** Which build is running: the version its bundle says, where it says one. */
  def buildId(): String = appVersionName()

  private val onlineNow = reactify.Var[Boolean](true)

  private var followingNetwork = false

  /** Whether the device has a network, as the system says (NWPathMonitor), followed from the first that asks: false is
    * sure, true only that there is one, not that the server answers. Told on the main thread. True until the system has
    * said, a moment after. */
  def online: reactify.Val[Boolean] = {
    if (!followingNetwork) {
      followingNetwork = true
      onlineNow @= uiOnline(on => onlineNow @= on)
    }
    onlineNow
  }

  /** `f` on a thread of its own, once the frame that shows what was changed with it has been handed on to be drawn, and
    * after what was put off before it, one at a time. It runs while the main thread has nothing to do and stops where it
    * is, within a moment, whenever that wakes for a touch, a frame, a timer or an answer: the two never run the app's code
    * at once (swift/runtime/WorkRuntime.swift says why), so it is no quicker for the device's other processors, and holds
    * no frame up. A throw out of it is caught and told (`Errors.onCallbackThrow`, as "Platform.offThread"), as on the
    * other platforms. Of several windows (an iPad's) the one it was asked in is its `Window.current`, on its thread alone:
    * the main thread's goes on by what happens there. */
  def offThread(f: () => Unit): Unit = {
    val asked = if (AppleWindow.several) everyui.Window.asked else null
    val run: () => Unit = if (asked == null) f else () => {
      val was = everyui.Window.entered(asked)
      try f()
      finally everyui.Window.left(was)
    }
    uiOffThread(() => everyui.error.Errors.callback("Platform.offThread", run))
  }
  /** Whether this is the thread that draws: false in what was put off (`offThread`). */
  def onDrawingThread(): Boolean = uiOnMain()
  /** Whether `node` is read on the thread that draws rather than here: never, as it is asked there for what was put off,
    * which waits for the answer. */
  def readsLater(node: RenderNode): Boolean = false

  /** `f` on the main queue's next turn, once what runs now is done and after what was asked for before it, as
    * every other backend has it (uiLater); it ran at once here, so a step waiting for its component to be put on the
    * screen ran before it was. */
  def later(f: () => Unit): Unit = {
    if (everyui.debug.Debug.events) everyui.debug.DebugEvents.later()
    // (told in the window it was asked in, where there may be several)
    val told = AppleWindow.here(f)
    uiLater(() => everyui.error.Errors.callback("Platform.later", told))
  }
  /** `f` once what is running now is done: `later` here. */
  def afterTurn(f: () => Unit): Unit = later(f)
  /** `f` once `seconds` have passed, on the main queue (uiAfter). */
  def after(seconds: Double, f: () => Unit): Unit = {
    if (everyui.debug.Debug.events) everyui.debug.DebugEvents.after(seconds)
    val told = AppleWindow.here(f)
    uiAfter(seconds, () => everyui.error.Errors.callback("Platform.after", told))
  }

  /** An ARB file's messages, parsed by JSONSerialization (uiArbMessages): the Scala parser (everyui.i18n.Arb) took an
    * app's thousands of words minutes here, as it did a Roku most of a minute. */
  def parseMessages(arb: String): Map[String, String] = uiArbMessages(arb)

  /** A text file in the app's bundle (a translation, `/l10n/app_en.arb`: a leading `/` is the bundle's root, as an
    * Android app's assets and a Roku's `pkg:/` are), a `file:` URL, or one at an http(s) URL (an SVG icon), read off
    * the main thread and answered on it; "" if it is not there, which the console says. */
  def readText(path: String, done: String => Unit): Unit = {
    val in = everyui.Window.asked
    uiReadTextThen(path, (text: String) => if (windowed && in != null && in.isOpen) in.within(done(text)) else done(text))
  }
  /** The first language the person prefers, as a BCP 47 tag ("en-US"). */
  def language(): String = uiLanguage()
  def fromCodePoint(codePoint: Int): String = uiChr(codePoint)
  /** The app's language: the platform chooses its own faces for the script, so there is nothing to do. */
  def setLanguage(code: String): Unit = ()

  /** Every label's start on the side the app reads from (uiSetDirection). */
  def setDirection(rtl: Boolean): Unit = uiSetDirection(rtl)

  /** A value kept across launches (the app's UserDefaults), or "" when there is none. */
  def setting(name: String): String = uiSettingGet(name)
  /** Keep `value` under `name`; "" forgets it. */
  def saveSetting(name: String, value: String): Unit = uiSettingPut(name, value)
  /** Keep `value` under `name` in the app's UserDefaults and on disk before this returns ("" forgets it), where
    * `saveSetting` leaves the writing to UserDefaults' own time (uiSettingPutNow: `synchronize`). Whether it was written. */
  def saveSettingNow(name: String, value: String): Boolean = uiSettingPutNow(name, value)

  /** A value that must not be readable off the device (a session's token), kept across launches in the Keychain,
    * never moved to another device, or "" when there is none; in the settings where the Keychain refuses the app (one
    * signed with no entitlements), which is said once in the log. */
  def secret(name: String): String = uiSecretGet(name)
  /** Keep `value` under `name` in the Keychain; "" forgets it. */
  def saveSecret(name: String, value: String): Unit = uiSecretPut(name, value)
  /** The secret kept under `name`, told to `got` at once: the Keychain is asked once a run, on the main queue. */
  def secretThen(name: String, got: String => Unit): Unit = got(secret(name))

  /** The device's own store of documents (see [[everyui.store.Store]]). Files under the app's Caches directory: a
    * television app has no other place of its own to keep them, and the system may empty it whenever it wants the
    * room, so a read can always come back empty. A document is written off the main thread, in the order asked for, and
    * what is asked of the store after waits for it; a read is done before the callback, on the thread that draws. */
  def storeGet(space: String, key: String, got: Option[String] => Unit): Unit = {
    val text = uiStoreGet(space, key)
    got(if (text.isEmpty) None else Some(text))
  }
  def storePut(space: String, key: String, value: String, done: () => Unit): Unit =
    uiStoreKeep(space, key, value, AppleWindow.here(done))
  def storeDelete(space: String, key: String, done: () => Unit): Unit = {
    uiStoreDelete(space, key)
    done()
  }
  def storeKeys(space: String, got: List[String] => Unit): Unit = got(uiStoreKeys(space))
  def storeClear(space: String, done: () => Unit): Unit = {
    uiStoreClear(space)
    done()
  }

  /** What it is, as its maker names it: the hardware's own name ("iPhone18,1", "AppleTV14,1"), on the simulator the
    * device it stands for. */
  def deviceModel(): String = uiDeviceModel()

  def launchesApps(): Boolean = true
  // nothing here says which codecs it has, so none is ruled out: a wrong no costs a transcode nobody needed
  /** The facts a performance report is read with, each as a name and a value, named as Android's are where it has them:
    * the processor, the system's release, the device's memory, what the app may still have and may have in all (not on a
    * simulator, which does not say), whether that is short, its cores, the display's fastest refresh, and whether it is in
    * Low Power Mode and how hot it is ("nominal", "fair", "serious", "critical"), either of which slows it. */
  def deviceProfile(): List[(String, String)] = uiDeviceProfile()

  /** What the device says of itself at launch (`everyui.perf.Perf.device`): its model, its memory and how much of it the
    * app may use (not said on a simulator), and its cores. */
  def deviceHint(): everyui.perf.DeviceHint = {
    val model = deviceModel()
    val left = uiDeviceNumber(1)
    everyui.perf.DeviceHint(
      model = if (model.isEmpty) None else Some(model),
      ramMb = Some((uiDeviceNumber(2) / 1048576.0).toInt),
      appMemoryMb = if (left > 0.0) Some(((uiDeviceNumber(0) + left) / 1048576.0).toInt) else None,
      cores = Some(uiDeviceNumber(3).toInt))
  }
  /** "critical" for a minute after the system warned that memory is short, and where a twentieth or less is left of what
    * the app may use; "low" under a seventh; else "normal". */
  def memoryLevel(): String = uiMemoryLevel()
  /** The share in use of the memory the app may have, past which the system ends it; -1 on a simulator, which does not
    * say. */
  def memoryUsedPct(): Int = {
    val left = uiDeviceNumber(1)
    val used = uiDeviceNumber(0)
    if (left <= 0.0) -1 else (used * 100.0 / (used + left)).toInt
  }
  /** Its memory in words, for `everyui.perf.FrameLog`: what the app uses, of what it may, and the program's objects. */
  def memoryNote(): String = {
    val left = uiDeviceNumber(1)
    val used = uiDeviceNumber(0)
    "footprint " + everyui.perf.FrameLog.megabytes(used) +
      (if (left > 0.0) " of " + math.round((used + left) / 1048576.0).toString + " MB (" + memoryUsedPct().toString + "%)"
        else " MB") + ", " + uiDeviceNumber(4).toLong.toString + " objects"
  }

  /** How often the display is drawn, in Hz, for where a frame counts as dropped (`everyui.perf.QualityPolicy`): as it last
    * gave the app its frames, which is less than it can do in Low Power Mode, on a device grown hot, and on a ProMotion
    * iPhone whose app's Info.plist has no CADisableMinimumFrameDurationOnPhone (60 then). */
  def refreshRate(): Double = uiRefreshRate()
  /** How many errors nothing caught this run has seen: a handler the platform called (a key, a touch, a frame, a timer,
    * a request), a started task's failure, an Objective-C exception. */
  def errorsSeen(): Int = uiErrorsSeen()
  /** Every error the app throws from a handler the platform calls and nothing caught, as a Roku's `onError` hears it:
    * the message ("RuntimeException: what went wrong") and where it was thrown out of, the app going on. An
    * Objective-C exception is told with its stack, and the crash the last run ended on (a signal: a Swift trap, a bad
    * access) is told once at the first call, as "the app ended on signal N". */
  def onError(f: (String, String) => Unit): Unit = {
    errorHooks = errorHooks :+ f
    if (!hearing) {
      hearing = true
      uiOnError((message: String, stack: String) => errorHooks.foreach(h => h(message, stack)))
    }
  }
  /** What nothing caught, as `onError` hears it. */
  def onUncaught(f: (String, String) => Unit): Unit = onError(f)
  private var errorHooks: List[(String, String) => Unit] = Nil
  private var hearing: Boolean = false
  /** The launch beacon and the other certification beacons a Roku channel sends (`beacon`): none here. */
  def launchComplete(): Unit = ()
  def beacon(name: String): Unit = ()
  /** Whether the viewer is signed in: told to a Roku (its Roku Event Dispatcher, certification's 4.3); nothing here. */
  def signedIn(on: Boolean): Unit = ()
  /** Where `t` was thrown: the app's own functions it was thrown under, the nearest first, by the names the build's symbols
    * give them, each with how far into the app it was; that alone in a build that was stripped, for `atos` and the build's
    * dSYM to read. "" for one never thrown, or since which a score of others were. */
  def stackOf(t: Throwable): String = {
    val from = uiStackOf(t)
    if (from.isEmpty) "" else t.toString + "\n" + from
  }
  /** Turns cut off by the platform (a Roku's): none here. */
  def turnsCutOff(): Int = 0

  /** Whether this platform can take a picture of the app's own window (`everyui.capture.Snapshot`): UIKit draws it, with
    * no leave to ask. */
  def screenshots: Boolean = SnapshotAccess.supported()

  /** What the app is showing, as a PNG in base64, no more than 1920 across; "" where it cannot be had (the app in the
    * background). Its own window, never the screen, the keyboard or another app. Taken and written at once, so a frame
    * waits for it: `Snapshot.window()` writes it off the thread that draws. */
  def screenshot(): String = uiScreenshot()

  // VLCKit plays every codec, in software where the device has no decoder for it, in every container it opens
  def decodes(codec: String): Boolean = true
  def decodes(codec: String, container: String, profile: String = "", level: String = "", bitDepth: Int = 0): Boolean =
    true
  // an app here is updated by whatever put it here, never by itself
  def canInstallApps(): Boolean = false
  def openInstallSettings(): Unit = ()
  def installApp(url: String, progress: Double => Unit, done: Option[String] => Unit): Unit =
    done(Some("Updates install only on Android"))
  // only a browser says which of a site's own apps are installed
  def relatedApps(): everyui.async.Task[Option[List[everyui.RelatedApp]]] = everyui.async.Task.pure(None)
  /** Something large was let go: what of it refers to itself in a ring, which counting its references never frees, is
    * collected once no frame is waited for. */
  def collect(): Unit = uiCollect()
  /** Whether `blur` is drawn: at Full quality, as on the other platforms (`everyui.perf.Quality`). */
  def blurs(): Boolean = everyui.perf.Quality.effects
  /** Whether text can hold emoji: the system draws them. */
  def emoji(): Boolean = true
  /** Whether it can listen: an iPhone's and an iPad's speech recognizer (SFSpeechRecognizer), in the app's language or
    * the device's, where the app's Info.plist says why it asks (NSSpeechRecognitionUsageDescription and
    * NSMicrophoneUsageDescription: iOS ends an app that asks without). An Apple TV lends an app no microphone. */
  def dictation(): Boolean = !tv() && uiDictation(spoken())
  private def spoken(): String = everyui.i18n.Strings.language().code.replace("_", "-")

  /** One utterance, as words: `heard` hears the whole of what is heard so far each time and whether it is settled,
    * `ended` that it is over (said, stopped, gone wrong, or the person said no, asked by iOS the first time). On the
    * device where it has the language there, else by Apple's servers. What comes back stops it, what was heard
    * settling. */
  def dictate(heard: (String, Boolean) => Unit, ended: () => Unit): () => Unit =
    if (tv()) {
      ended()
      () => ()
    }
    else {
      val id = uiDictate(spoken(), heard, ended)
      () => uiDictateStop(id)
    }
  def localAddress(): String = ""
  def deviceSerial(): String = ""

  /** Whether this is a build made to be tried, not one people are given (CONSUMING, "A build made to be tried"): one
    * whose Swift was compiled with `-D EVERYUI_DRIVE` or `-D DEBUG`. */
  def debugBuild: Boolean = uiDebugBuild()

  /** Where the app came from: "com.apple.AppStore", "com.apple.TestFlight", or "" for a build its maker put there (a
    * development or ad hoc one, a simulator's). Which build it is: the Info.plist's, as AppleApp.version
    * wrote it from the app's release, CFBundleVersion as the build's number (Android's versionCode) and
    * CFBundleShortVersionString as the release (its versionName, "2.0.0"). */
  def installStore(): String = uiInstallStore()
  def appVersion(): Int = uiAppVersion()
  def appVersionName(): String = uiAppVersionName()

  /** How the viewer has subtitles look (Settings, Accessibility, Subtitles and Captioning, Style), as MediaAccessibility
    * says it: the colours with how solid each is, the edge and the size. The system has no colour for the edge: black. Each
    * call reads it again; a change is heard by `Captions.listen`. */
  def captionStyle(): Option[everyui.text.CaptionStyle] = uiCaptionStyle() match {
    case List(text, background, window, edge, scale) =>
      Some(everyui.text.CaptionStyle(everyui.Color.fromHex(text), everyui.Color.fromHex(background),
        everyui.Color.fromHex(window), edge, everyui.Color.fromHex("#000000"), scale.toDouble))
    case _ => None
  }

  /** The system's version, as UIDevice has it ("26.0"). */
  def osVersion(): String = uiOsVersion()

  /** What the device calls itself, as UIDevice names it: "Apple TV", "iPhone", "iPad". */
  def deviceName(): String = uiDeviceName()

  /** Whether it has text fields of its own, typed in where they are: an iPhone's and an iPad's (a UITextField, a
    * UITextView: `Nodes.input`), with the keyboard on the screen or a hardware one. An Apple TV has none: a field
    * there asks the platform's keyboard for its words (`editField`), which its remote and a nearby iPhone type on. */
  def nativeInput(): Boolean = !tv()
  /** New words from the platform's keyboard: a text field in a dialog over the app, headed `title`, holding `value`,
    * hiding what is typed when `secure`; its Done hands the words to `done`, and Cancel hands nothing. */
  def editText(title: String, value: String, secure: Boolean, done: String => Unit): Unit =
    editField(title, value, secure, "", false, done)
  /** `editText` for a field asking for `autofill` (`Autofill.token`): the dialog's field says so (its
    * `textContentType`), so a sign-in offers AutoFill from the Keychain and an iPhone nearby can fill it (the
    * Continuity keyboard). `numeric` (a PIN, a code) says nothing more here yet: the dialog shows its whole
    * keyboard. */
  def editField(title: String, value: String, secure: Boolean, autofill: String, numeric: Boolean,
                done: String => Unit): Unit = uiEditText(title, value, secure, autofill, done)

  /** Faces are files the runtime opens by name. */
  def registerFont(face: Face): Unit = ()
  /** A colour emoji face for where the system has none (`Faces.colorEmoji`): the system draws its own here, so none
    * is taken. */
  def registerColorEmoji(face: Face): Boolean = false

  /** The screen in the app's units, over the size the app is drawn at (everyui.theme.UiScale): on an iPhone or an iPad
    * the part inside the safe area, which the root is placed in. */
  def screenWidth(): Double = uiScreenWidth() / everyui.theme.UiScale()
  /** Less what the keyboard on the screen covers while it is up (`uiKeyboardHeight`), so the app is laid out above it
    * and a field typed in at the bottom (a composer, the last of a form) is in sight, as Android's is; told as it comes
    * and goes (`onResize`), and a scroll then brings the field being typed in back into view (ScrollContainer). */
  def screenHeight(): Double = math.max(0.0, uiScreenHeight() - uiKeyboardHeight()) / everyui.theme.UiScale()
  /** The screen across before the size the app is drawn at, which the device's text size is held to. */
  def screenRoom(): Double = uiScreenWidth()
  /** Screen pixels to a layout unit: on an iPhone or an iPad the screen's scale (2 or 3 pixels a point) times the size
    * the app is drawn at; on an Apple TV a point is taken as a pixel, and a unit is a point or, laid out 540 tall as the
    * other TVs are, two. */
  def pixelRatio(): Double = if (tv()) uiUnitPoints() * everyui.theme.UiScale() else uiScreenScale() * everyui.theme.UiScale()
  /** The app drawn `factor` times its size (everyui.theme.UiScale): the root view's layers scaled from its top left. */
  def setUiScale(factor: Double): Unit = uiSetRootScale(factor)

  /** `--freeze=<seconds>` on the launch (tools/tvos-run.sh --freeze): step the animation that far on a virtual
    * clock and stop. Negative when absent. */
  def freezeSeconds(): Double = uiFreezeSeconds()

  /** The frozen frame is complete. (tools/tvos-run.sh reads it off the app's console.) */
  def frozen(): Unit = ()

  /** No other apps to know of here. */
  def installedApps(ids: List[String]): List[String] = Nil

  /** Each address of the local network asked by itself (ServerSearch in swift/runtime/PlayRuntime.swift), which takes no
    * entitlement, as a broadcast would (com.apple.developer.networking.multicast, Apple's to grant). It takes an
    * NSLocalNetworkUsageDescription in the app's Info.plist, without which nothing is looked for, and the system asks
    * the viewer for the local network the first time. */
  def findMediaServers(seconds: Double, found: List[everyui.MediaServer] => Unit): Unit =
    uiFindMediaServers(seconds, said => found(List.tabulate(said.size / 4)(i =>
      everyui.MediaServer(said(i * 4), said(i * 4 + 1), said(i * 4 + 2), said(i * 4 + 3)))))

  /** `--name=value` on the launch, or "". */
  def launchArg(name: String): String = if (launchWords(name)) uiLaunchArg(name) else ""

  /** Which of the words a launch says count, by name (`path`, `debug`, the app's own), for `launchArg`, `onLaunch` and what
    * EveryUI itself reads (`freeze`, `debug` and the rest): every one until the app says otherwise, once, as the first
    * thing it does. Its own options are not among them: they are read as it starts. (0.1.126)
    *
    * {{{ Platform.launchWords = name => name == "path" || name == "data" }}} */
  var launchWords: String => Boolean = _ => true

  /** Each launch that reaches the app once it is running, with what it was launched with (a Roku's resume or deep
    * link, an Android intent). Nothing launches a running app again here, so it is never called. */
  def onLaunch(f: Map[String, String] => Unit): () => Unit = {
    launchers = launchers :+ f
    () => launchers = launchers.filterNot(_ eq f)
  }

  /** The launch told, with those of its parameters that count (`launchWords`); not one that says nothing else. */
  def launched(params: Map[String, String]): Unit = {
    val counted = params.filter(p => launchWords(p._1))
    if (counted.nonEmpty || params.isEmpty) launchers.foreach(f => f(counted))
  }

  private var launchers: List[Map[String, String] => Unit] = Nil

  /** `millis` since the epoch as local `yyyy-MM-dd HH:mm:ss`. */
  def localDateTime(millis: Long): String = uiLocalDateTime(millis.toDouble)

  /** How far the device's clock is ahead of UTC at `millis`, in milliseconds (everyui.date.LocalClock keeps it). */
  def zoneOffset(millis: Long): Long = uiZoneOffset(millis.toDouble).toLong

  /** `millis`: LocalClock checks a span at its ends here. */
  def zoneChangeAfter(millis: Long): Long = millis

  /** No page to be served from: an app names its server. */
  def webSocketOrigin(): String = ""
  /** Where this app's server is, to resolve its relative URLs against: nothing here comes from a server, so what the app
    * set as the setting "everyui.origin" ("https://example.com"), else "". */
  def origin(): String = setting("everyui.origin")

  /** Exit the process (a demo that is done). */
  def quit(): Unit = uiQuit()

  /** Every key of the remote, by the web's name (OK is "Enter"), pressed or released; on an iPhone or an iPad a
    * keyboard's, where one is attached. */
  def onKey(f: (String, Boolean) => Boolean): Unit = {
    uiOnKey((name: String, pressed: Boolean) => {
      // a press timed to the frame that answers it, where it is measured
      if (pressed && everyui.perf.Perf.on) everyui.perf.Perf.keyed()
      f(name, pressed)
    })
    if (!tv()) uiOnShortcuts(() => shortcuts())
  }
  // the commands of the keymaps in force made with Command, for iPadOS to list while it is held: each by the first such
  // chord it has, a keymap's own hiding one of the same id after it
  private def shortcuts(): List[String] = {
    var seen = Map.empty[String, Boolean]
    everyui.keymap.Keymap.active.flatMap(_.commands()).flatMap { c =>
      if (seen.contains(c.id)) Nil
      else {
        seen = seen + (c.id -> true)
        val chord = if (c.enabled()) c.chords().find(h => !h.doubleTap && (h.primary || h.meta)) else None
        chord.map(h => List(c.label, everyui.keymap.Chord.along(h.key),
          "m" + (if (h.ctrl) "c" else "") + (if (h.alt) "a" else "") + (if (h.shift) "s" else ""))).getOrElse(Nil)
      }
    }
  }
  /** The modifiers held for the key or the pointer event being reported: a remote holds none, a keyboard says its own. */
  def modifiers(): everyui.event.Modifiers =
    everyui.event.Modifiers(uiModifier(0), uiModifier(1), uiModifier(2), uiModifier(3))
  /** What Option makes of the key being reported, on a keyboard's letter or digit; a remote has none. */
  def optionKey(): everyui.event.OptionKey = {
    val said = uiOptionKey()
    val at = said.indexOf("\n")
    if (at < 0) everyui.event.OptionKey.none else everyui.event.OptionKey(said.substring(0, at), said.substring(at + 1))
  }
  /** Whether the key being reported is one held down repeating, an iPad's or an iPhone's keyboard's (the runtime's
    * KeyHold: iOS tells a press once); a remote never says so. */
  def keyRepeat(): Boolean = uiKeyRepeat()
  /** Whether the key being reported belongs to an input method composing words in the field typed in: a keyboard's Return
    * then finishes them, and sends nothing. A remote composes none. */
  def keyComposing(): Boolean = !tv() && uiKeyComposing()
  /** Which of the platform's pointer events is being reported, the same for each component one climbs through: not
    * told here (-1), so a moment's time stands for it (`Pointer.blocks`). */
  def pointerEvent(): Long = -1L
  /** The button of the pointer event being reported: a finger's is the primary (0), a trackpad's secondary click 2. */
  def pointerButton(): Int = uiPointerButton()
  /** Whether a finger made the pointer event being reported, and not an iPad's trackpad or mouse. No finger touches a
    * television, whose remote's touch surface moves the focus. */
  def pointerFinger(): Boolean = !tv() && uiPointerFinger()
  /** What the key being reported is meant for, "" for the app's focus layer: a rich editor while it has the keyboard
    * ("rich", as on the web, the app's shortcuts alone taken from it), or the embed whose guest UIKit gives the keys to. */
  def keyEmbed(): String = if (!tv() && uiRichTyping()) "rich" else uiKeysGuest()
  /** Whether shortcuts are made with Command rather than Ctrl: on an iPad's or an iPhone's keyboard, as the web has it
    * there. None are made on a remote. */
  def commandKey(): Boolean = !tv()

  /** `f` as the root changes size: an iPhone or an iPad turned, an iPad's split view or Slide Over, and the keyboard on
    * the screen coming, going or changing height (`screenHeight`). An Apple TV's screen never changes size. */
  def onResize(f: () => Unit): Unit = uiOnResize(f)

  // Through the runtime, as the Roku backend has them.
  /** A number from 0 up to 1, at random. */
  def random(): Double = uiRandom()
  def sqrt(x: Double): Double = uiSqrt(x)
  def pow(x: Double, y: Double): Double = uiPow(x, y)
  def sin(x: Double): Double = uiSin(x)
  def cos(x: Double): Double = uiCos(x)
}

package everyui.render

import everyui.text.CaptionPreference
import org.scalajs.dom

import scala.scalajs.js

/** A Vizio TV's web runtime: an app is a page on its own server, which the TV opens by its address; nothing is installed.
  * Known by the address's word or the user agent's (`VizioFacts.detect`), so nothing waits for Vizio's library, which the
  * TV serves and this loads once its events are listened for. The library is optional: without it the app runs all the
  * same, and leaves by `window.close()`. What is read of it is handed to `VizioFacts`. */
object VizioTv extends AppHost {
  private def window: js.Dynamic = dom.window.asInstanceOf[js.Dynamic]
  private def agent: String = dom.window.navigator.userAgent
  private def defined(v: js.Dynamic): Option[js.Dynamic] = if (js.isUndefined(v) || v == null) None else Some(v)
  private def vizio: Option[js.Dynamic] = defined(window.VIZIO)

  /** Whether the page is on one. The address's word is kept for the session, for the page opened again without it. */
  lazy val present: Boolean = {
    val asked = WebFeatures.query(VizioFacts.Word)
    val allowed = Option(dom.document.querySelector("meta[name=everyui-hosts]")).map(_.getAttribute("content"))
      .filter(_ != null).getOrElse("")
    val found = VizioFacts.detect(asked, stored, allowed, agent)
    if (found && asked.exists(_.trim.toLowerCase == VizioFacts.Host)) keep()
    found
  }
  // (storage refused, as in a private window, throws)
  private def stored: Option[String] =
    try Option(dom.window.sessionStorage.getItem("everyui.host")) catch { case _: Throwable => None }
  private def keep(): Unit =
    try dom.window.sessionStorage.setItem("everyui.host", VizioFacts.Host) catch { case _: Throwable => () }

  def kind: everyui.PlatformKind = everyui.PlatformKind.Vizio

  // what the library said of the device, as JSON, "" until it has
  private var info = ""
  def osVersion: String = VizioFacts.version(info)
  def deviceName: String = VizioFacts.deviceName(info)

  def keyName(keyCode: Int): Option[String] = VizioFacts.keys.get(keyCode)
  override def keyName(keyCode: Int, named: String): Option[String] = {
    if (VizioFacts.unknown(keyCode, named) && !wondered(keyCode)) {
      wondered += keyCode
      Platform.log("Vizio: a key with no name, code " + keyCode + " (VizioFacts.keys names it)")
    }
    VizioFacts.keyName(keyCode, named, RenderNode.editable(dom.document.activeElement))
  }
  private var wondered: Set[Int] = Set.empty

  def pointerKey(keyCode: Int): Option[Boolean] = None

  def exit(): Unit = Platform.log("Vizio: leaving by " +
    VizioFacts.exit(vizio.flatMap(v => method(v, "exitApplication")), () => dom.window.close()))
  def quit(): Unit = exit()

  /** A page on a server: it starts where its address says. */
  override def startPath: String = VizioFacts.path(dom.window.location.pathname, dom.window.location.search)

  /** The address's own words, as the TV opens a title by the app's address. */
  def launchParams(): Map[String, String] = WebFeatures.queries

  /** Nothing says an app is opened again while it runs: the TV opens its address afresh, as far as is known. */
  def listen(relaunched: Map[String, String] => Unit, pointer: Boolean => Unit): Unit = {
    // heard before the library is asked for, which says so once it is in
    dom.document.addEventListener("VIZIO_LIBRARY_DID_LOAD", (_: dom.Event) => ready())
    dom.document.addEventListener("VIZIO_TTS_ENABLED", (_: dom.Event) => speaking(true))
    dom.document.addEventListener("VIZIO_TTS_DISABLED", (_: dom.Event) => speaking(false))
    if (vizio.nonEmpty) ready()
    else if (VizioFacts.asksLibrary(agent)) {
      val script = dom.document.createElement("script").asInstanceOf[dom.html.Script]
      script.src = VizioFacts.library
      script.async = true
      script.addEventListener("error", (_: dom.Event) => Platform.log("Vizio: no library here, and none needed"))
      dom.document.head.appendChild(script)
    }
  }

  // the library is in: what it says of the device read, its caption switch followed
  private var begun = false
  private def ready(): Unit = if (!begun && vizio.nonEmpty) {
    begun = true
    val v = vizio.get
    val told: js.Function1[js.Any, Unit] = i => device(i)
    method(v, "getDeviceInformation").foreach(_ => guarded("getDeviceInformation")(device(v.getDeviceInformation(told))))
    val switched: js.Function1[js.Any, Unit] = c => captioned(c)
    method(v, "setClosedCaptionHandler").foreach(_ => guarded("setClosedCaptionHandler")(v.setClosedCaptionHandler(switched)))
    // (how the viewer wants them to look: in a form no public document gives, so told and not yet read)
    val styled: js.Function1[js.Any, Unit] = s => Platform.log("Vizio: caption styles " + json(s))
    method(v, "getClosedCaptionStyles").foreach(_ => guarded("getClosedCaptionStyles")(v.getClosedCaptionStyles(styled)))
  }
  private def device(said: js.Any): Unit = {
    val text = json(said)
    if (text.startsWith("{") && text != info) {
      info = text
      Platform.log("Vizio: " + deviceName + ", version " + (if (osVersion.isEmpty) "unknown" else osVersion))
    }
  }

  // ---- the TV's caption switch ----
  private var captionsNow: Option[CaptionPreference] = None
  private var captionWatchers: List[() => Unit] = Nil
  private var puzzled = false
  private def captioned(said: js.Any): Unit = VizioFacts.captionsOn(json(said)) match {
    case Some(on) =>
      val now = Some(VizioFacts.captions(on))
      if (now != captionsNow) {
        captionsNow = now
        captionWatchers.foreach(f => f())
      }
    case None => if (!puzzled) {
      puzzled = true
      Platform.log("Vizio: captions said as " + json(said) + ", not understood (VizioFacts.captionsOn)")
    }
  }
  override def followsCaptions: Boolean = true
  override def captions: Option[CaptionPreference] = captionsNow
  override def hearCaptions(changed: () => Unit): () => Unit = {
    captionWatchers = captionWatchers :+ changed
    () => captionWatchers = captionWatchers.filterNot(_ eq changed)
  }

  // ---- its text to speech ----
  private var speaksNow = false
  override def speaks: Boolean = speaksNow
  private def speaking(on: Boolean): Unit = {
    speaksNow = on
    // what has the focus said at once, so turning it on is heard
    if (on) everyui.focus.Focus.focused().foreach(c => speak(everyui.access.Spoken.focus(c), cut = true))
  }
  override def speak(words: String, cut: Boolean): Unit = if (speaksNow && words.nonEmpty)
    vizio.flatMap(v => defined(v.Chromevox)).foreach { voice => guarded("Chromevox") {
      // (not said to be there: what is being said is cut short where it can be)
      if (cut) method(voice, "cancel").foreach(f => f())
      if (method(voice, "play").nonEmpty) voice.play(words)
    } }

  /** No public account of how it plays HLS itself: through hls.js, as a browser of its age does. */
  def nativeHls: Boolean = false

  private def json(v: js.Any): String =
    if (js.isUndefined(v) || v == null) "" else if (js.typeOf(v) == "string") v.asInstanceOf[String]
    else try js.JSON.stringify(v) catch { case _: Throwable => "" }
  // a library that throws is no reason for the app to stop
  private def guarded(what: String)(f: => Any): Unit =
    try { f; () } catch { case t: Throwable => Platform.log("Vizio: " + what + " failed: " + t.getMessage) }
  private def method(owner: js.Dynamic, name: String): Option[() => Unit] = defined(owner)
    .filter(o => js.typeOf(o.selectDynamic(name)) == "function")
    .map(o => () => { o.applyDynamic(name)(); () })
}

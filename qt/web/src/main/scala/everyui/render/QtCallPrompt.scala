package everyui.render

import everyui.call.*
import everyui.component.{Button, Dialog}

/** What EveryUI asks the person for a call on Qt, where no browser asks (`CallPrompts`): the microphone and the camera
  * as the call's page first wants them, and which screen or window to share. The app's own answer where it set one,
  * else a dialog of EveryUI's. A microphone or a camera let is kept on the device (`kept`) and not asked again; one
  * refused is refused until the app runs again. */
object QtCallPrompt {
  private var refused = Set.empty[DeviceKind]

  /** Whether `kind` was let before, on this device. */
  def kept(kind: DeviceKind): Boolean = Platform.setting(key(kind)) == "1"

  /** Whether the person refused `kind` at the ask this run. */
  def refusedNow(kind: DeviceKind): Boolean = refused.contains(kind)

  /** The microphone, the camera or both asked for: `answer` told whether they may be used. */
  def permit(microphone: Boolean, camera: Boolean)(answer: Boolean => Unit): Unit = {
    val kinds = (if (microphone) List[DeviceKind](DeviceKind.Microphone) else Nil) ++
      (if (camera) List[DeviceKind](DeviceKind.Camera) else Nil)
    if (kinds.isEmpty) answer(false)
    else if (kinds.forall(kept)) answer(true)
    else if (kinds.exists(refused.contains)) answer(false)
    else {
      val ask = new MediaAsk(microphone, camera, ok => {
        if (ok) kinds.foreach(k => Platform.saveSetting(key(k), "1"))
        else refused ++= kinds
        answer(ok)
      })
      CallPrompts.permission() match {
        case Some(f) => f(ask)
        case None => dialog(ask)
      }
    }
  }

  /** A screen or a window to share, of `sources`: `answer` told the one chosen, or None. */
  def share(sources: Vector[ScreenSource])(answer: Option[ScreenSource] => Unit): Unit = {
    val ask = new ScreenAsk(sources, answer)
    CallPrompts.screen() match {
      case Some(f) => f(ask)
      case None => picker(ask)
    }
  }

  /** What a source is called: its name, or "Screen 2" for a screen the system gave none. */
  def named(source: ScreenSource): String =
    if (source.name.trim.nonEmpty) source.name.trim else CallWords.screen(source.index + 1)

  private def key(kind: DeviceKind): String = "everyui.call.allowed." + QtCallPreview.name(kind)

  // EveryUI's own ask: the kinds named, "Don't allow" its cancel (Escape, Back, a click outside it), "Allow" its
  // default, drawn as the primary, with the focus, and pressed by Return
  private def dialog(ask: MediaAsk): Unit = {
    Platform.log("[call] asking for " + (if (ask.microphone && ask.camera) "the microphone and the camera"
      else if (ask.camera) "the camera" else "the microphone"))
    val title = if (ask.microphone && ask.camera) CallWords.askBoth
      else if (ask.camera) CallWords.askCamera else CallWords.askMicrophone
    val d = new Dialog(title, 360.0)
    d.button(CallWords.refuse, () => ask.refuse(), cancel = true)
    d.button(CallWords.allow, () => ask.allow(), default = true)
    d.open()
  }

  // EveryUI's own picker: a button for each screen and window, and Cancel with the focus, its cancel (Escape, Back, a
  // click outside it); no default, so Return presses what has the focus
  private def picker(ask: ScreenAsk): Unit = if (ask.sources.isEmpty) ask.cancel() else {
    Platform.log("[call] asking which screen to share, of " + ask.sources.size.toString)
    val d = new Dialog(CallWords.shareChoice, 400.0)
    ask.sources.foreach { s =>
      val b = new Button(named(s), () => {
        d.close()
        ask.choose(s)
      })
      d.body.children += b
    }
    d.button(everyui.i18n.Words("cancel"), () => ask.cancel(), cancel = true)
    d.open()
  }
}

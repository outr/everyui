package everyui.render

import everyui.Permission
import everyui.call.*
import everyui.qt.{Host, Ids}
import fabric.{Json, Null, Str, arr, bool, num, obj, str}
import fabric.io.{JsonFormatter, JsonParser}

/** Calls on Qt (DESIGN.md: "Calls on Qt"): LiveKit's browser client, the web's own engine, in a page of Qt WebEngine's
  * that is never shown (everyui_qt_web.cpp's `eui_web_call`, its script everyui-qt-web/call/call.js), started the
  * first time anything of a call is asked for. The program's asks go to it as JSON (`everyuiCall.go`), and what comes of
  * them comes back the same way, each to what asked by its id (`listen`). It keeps the web's contract
  * (`CallAccess`, `CallEngine`): the engine is `QtCallEngine`, its rooms `QtCallRoom`, its previews `QtCallPreview`.
  *
  * What a browser would ask the person, EveryUI asks (`CallPrompts`, `QtCallPrompt`): the microphone and the camera
  * as the page first wants them (a let kept on the device, a refusal for the run), and which screen or window to share.
  * Pictures are drawn in the app's boxes by pages the call's page opens (`tile`), each a web view in its box's node, as
  * an embed's guest is: under what EveryUI draws over it. */
object QtCalls extends CallHost {
  private var started = false
  private var failed = false
  private var serial = 0
  private var listeners = Map.empty[String, Json => Unit]
  private var changed: List[() => Unit] = Nil
  private var permissions: List[(DeviceKind, Permission) => Unit] = Nil
  private var tiled = Set.empty[Long]
  // whether the person cancelled the last screen picker (`QtCallPrompt.share`): what the engine then says of it (an
  // abort, a refusal, by version) is their refusal
  private[render] var shareCancelled = false
  // whether the page can encrypt a call end to end (LiveKit's `isE2EESupported` there), once it has said
  private var e2ee: Option[Boolean] = None

  def engine: CallEngine = QtCallEngine

  def supported(): Boolean = !failed && WebAbi.available

  def speakersChosen(): Boolean = supported()

  /** Whether the call's page can encrypt a call end to end (LiveKit's `isE2EESupported` there: insertable streams or
    * `RTCRtpScriptTransform` in Qt WebEngine's Chromium), as it said once loaded; None before. (0.1.99) */
  def encryption: Option[Boolean] = e2ee

  /** A new id, for an ask or a thing of the page's (a room, a preview, a meter). */
  def next(): String = {
    serial += 1
    "c" + serial.toString
  }

  /** `op` asked of the page, with `fields`. */
  def go(op: String, fields: (String, Json)*): Unit = {
    start()
    val ask = obj((("op" -> str(op)) +: fields)*)
    WebAbi.eui_web_call_run("everyuiCall.go(" + JsonFormatter.Compact(ask) + ")")
  }

  /** `f` told what the page says to `id`, until `forget`. The page not loading tells it `{"unavailable": true}`. */
  def listen(id: String, f: Json => Unit): Unit = listeners += id -> f

  def forget(id: String): Unit = listeners -= id

  /** `op` asked with a new id as `id`, `f` told its one answer. */
  def request(op: String, fields: (String, Json)*)(f: Json => Unit): Unit = {
    val id = next()
    listen(id, answer => {
      forget(id)
      f(answer)
    })
    go(op, (("id" -> str(id)) +: fields)*)
  }

  /** `node` a box a call draws a picture in, by its id for the page: a web view made in it as the page opens one for
    * it, let go with the node. */
  def tile(node: RenderNode): String = {
    if (!tiled.contains(node.sg)) {
      tiled += node.sg
      WebAbi.eui_web_tile(node.sg)
      node.letGo = (() => {
        tiled -= node.sg
        go("untile", "tile" -> str(node.sg.toString))
        WebAbi.eui_web_release(node.sg)
      }) :: node.letGo
    }
    node.sg.toString
  }

  def devices(found: Vector[MediaDevice] => Unit): Unit =
    if (!supported()) found(Vector.empty)
    else request("devices") { answer =>
      val all = answer.get("devices").map(_.asVector).getOrElse(Vector.empty)
      val kinds = List("audioinput" -> DeviceKind.Microphone, "videoinput" -> DeviceKind.Camera,
        "audiooutput" -> DeviceKind.Speaker)
      found(kinds.flatMap { case (named, kind) =>
        all.filter(d => text(d, "kind") == named).map(d => (text(d, "id"), text(d, "label")))
          .filter { case (id, _) => id.nonEmpty && id != "default" && id != "communications" }
          .zipWithIndex.map { case ((id, label), i) => MediaDevice(id, label, kind, i) }
      }.toVector)
    }

  /** `changed` on a device plugged in or taken out, and `permission` as EveryUI's own ask is answered; a let kept from
    * before told at once. */
  def watch(changed: () => Unit, permission: (DeviceKind, Permission) => Unit): Unit = if (supported()) {
    this.changed = changed :: this.changed
    permissions = permission :: permissions
    List[DeviceKind](DeviceKind.Microphone, DeviceKind.Camera).filter(QtCallPrompt.kept).foreach(k =>
      permission(k, Permission.Granted))
  }

  def ask(microphone: Boolean, camera: Boolean, mic: Option[String], cam: Option[String],
          done: Option[MediaRefusal] => Unit): Unit =
    if (!supported()) done(Some(MediaRefusal.Unavailable))
    else if (!microphone && !camera) done(None)
    else request("ask", "audio" -> bool(microphone), "video" -> bool(camera), "mic" -> optional(mic),
      "cam" -> optional(cam))(answer => done(refusalFor(answer,
        (if (microphone) Set[DeviceKind](DeviceKind.Microphone) else Set.empty) ++
          (if (camera) Set[DeviceKind](DeviceKind.Camera) else Set.empty))))

  def meter(device: Option[String], opened: () => Unit, level: Double => Unit,
            refused: MediaRefusal => Unit): () => Unit =
    if (!supported()) {
      refused(MediaRefusal.Unavailable)
      () => ()
    }
    else {
      val id = next()
      listen(id, said => {
        if (said.get("opened").nonEmpty) opened()
        said.get("level").foreach(l => level(l.asDouble))
        refusalFor(said, Set(DeviceKind.Microphone)).foreach { why =>
          forget(id)
          refused(why)
        }
      })
      go("meter", "id" -> str(id), "device" -> optional(device))
      () => {
        forget(id)
        go("unmeter", "id" -> str(id))
      }
    }

  def testSound(speaker: Option[String]): () => Unit = if (!supported()) () => () else {
    val id = next()
    go("sound", "id" -> str(id), "speaker" -> optional(speaker))
    () => go("unsound", "id" -> str(id))
  }

  /** Why the page could not have a device (what getUserMedia, getDisplayMedia or LiveKit rejected with, as `error`),
    * or None where it said none. */
  def refusal(said: Json): Option[MediaRefusal] =
    if (said.get("unavailable").nonEmpty) Some(MediaRefusal.Unavailable)
    else said.get("error").filterNot(_.isNull).map { e =>
      val message = text(e, "message")
      val lower = message.toLowerCase
      text(e, "name") match {
        case "NotAllowedError" | "PermissionDeniedError" =>
          if (lower.contains("policy") || lower.contains("system")) MediaRefusal.ByPolicy else MediaRefusal.ByPerson
        case "SecurityError" | "DeviceUnsupportedError" => MediaRefusal.ByPolicy
        case "NotFoundError" | "DevicesNotFoundError" | "OverconstrainedError" => MediaRefusal.NoDevice
        case "NotReadableError" | "TrackStartError" | "AbortError" => MediaRefusal.InUse
        case "Unavailable" => MediaRefusal.Unavailable
        case _ => MediaRefusal.Failed(message)
      }
    }

  /** Why the page could not have `kinds`, as `refusal`, but the person's refusal where they refused one of them at
    * EveryUI's own ask this run (`QtCallPrompt`): the engine says it as an abort or as a device it could not read,
    * by its version, where a browser says it was not allowed. */
  def refusalFor(said: Json, kinds: Set[DeviceKind]): Option[MediaRefusal] =
    refusal(said).map(why => if (why != MediaRefusal.Unavailable && kinds.exists(QtCallPrompt.refusedNow)) MediaRefusal.ByPerson else why)

  /** A call's settings as the page takes them (its `video` LiveKit's capture size and layers). */
  def choices(c: CallChoices): Json = obj(
    "microphone" -> optional(c.microphone), "camera" -> optional(c.camera),
    "noiseSuppression" -> bool(c.noiseSuppression), "echoCancellation" -> bool(c.echoCancellation),
    "autoGain" -> bool(c.autoGain), "quality" -> str(c.quality.name),
    "video" -> c.video.fold[Json](Null)(v => obj(
      "width" -> num(v.top.width), "height" -> num(v.top.height), "frameRate" -> num(v.top.frameRate),
      "maxBitrate" -> num(v.top.maxBitrate), "keepResolution" -> bool(v.keepResolution),
      "layers" -> arr(v.layers.map(l => obj("width" -> num(l.width), "height" -> num(l.height),
        "maxBitrate" -> num(l.maxBitrate), "frameRate" -> num(l.frameRate)))*))))

  def optional(v: Option[String]): Json = v.fold[Json](Null)(s => str(s))

  /** `name` of `json` as words ("" where it is not there). */
  def text(json: Json, name: String): String = json.get(name).filterNot(_.isNull).map {
    case Str(s, _) => s
    case other => JsonFormatter.Compact(other)
  }.getOrElse("")

  // the page made (once), and what it says heard
  private def start(): Unit = if (!started) {
    started = true
    Host.onWindow(Ids.WebCall, (kind, b, said) => heard(kind.toInt, b, said))
    QtWebGuests.serveCalls()
    WebAbi.eui_web_call("everyui-embed://everyui-call/call.html")
  }

  private def heard(kind: Int, b: Double, said: String): Unit = kind match {
    case 0 =>
      val json = try JsonParser(said) catch {
        case _: Throwable => obj("log" -> str("unreadable: " + said))
      }
      json.get("to").map(_.asString) match {
        case Some(to) => listeners.get(to).foreach(f => f(json))
        case None =>
          json.get("log").foreach(l => Platform.log("[call] " + l.asString))
          json.get("visibility").foreach(v => Platform.log("[call] the call's page is " + v.asString))
          if (json.get("devicechange").nonEmpty) changed.foreach(f => f())
          json.get("ready").foreach(r => if (!r.asBoolean) Platform.log("ERROR [call] LiveKit's client is not in the page"))
          json.get("e2ee").foreach { e =>
            e2ee = Some(e.asBoolean)
            if (!e.asBoolean) Platform.log("[call] the call's page cannot encrypt a call end to end")
          }
      }
    case 1 => Platform.log("[call page] " + said)
    case 2 =>
      val ask = b.toInt
      val kinds = said.split(' ').toSet
      QtCallPrompt.permit(kinds.contains("microphone"), kinds.contains("camera")) { ok =>
        WebAbi.eui_web_call_answer(ask, if (ok) 1 else 0)
        val asked = List[DeviceKind](DeviceKind.Microphone, DeviceKind.Camera)
          .filter(k => kinds.contains(if (k == DeviceKind.Camera) "camera" else "microphone"))
        asked.foreach(k => permissions.foreach(f => f(k, if (ok) Permission.Granted else Permission.Refused)))
      }
    case 3 =>
      val ask = b.toInt
      val lines = said.split('\n').toVector.filter(_.length >= 2)
      var screens = 0
      var windows = 0
      val sources = lines.map { line =>
        val window = line.startsWith("w")
        val index = if (window) windows else screens
        if (window) windows += 1 else screens += 1
        ScreenSource(line.substring(2), window, index)
      }
      QtCallPrompt.share(sources) {
        case Some(s) => WebAbi.eui_web_call_screen(ask, if (s.window) 1 else 0, s.index)
        case None =>
          shareCancelled = true
          WebAbi.eui_web_call_screen(ask, -1, 0)
      }
    case 5 => go("tileShown", "tile" -> str(b.toLong.toString))
    case 4 => if (said != "1") {
      failed = true
      Platform.log("ERROR [call] the call's page did not load: calls are unavailable")
      val waiting = listeners.values.toList
      listeners = Map.empty
      waiting.foreach(f => f(obj("unavailable" -> bool(true))))
    }
    case _ => ()
  }
}

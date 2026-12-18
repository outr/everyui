package everyui.qt

import everyui.call.*
import everyui.render.Platform
import everyui.ui

/** `--demo=call` (the Qt example only): a call on Qt (everyui.render.QtCalls), for QtCallSpec. Ada previews her camera
  * and microphone (a `CameraPreview`, at the left) and joins the room at `--url` with `--token` from the preview (key
  * j), her own tile then at the left; with `--token2`, Ben joins the same room from the same app as it starts (a second
  * `Call`, his camera and microphone sent), his tile as Ada sees him at the right, and what Ada shares as Ben sees it
  * under them (a `ScreenShareView` of his call). Keys: m Ada's microphone on or off (n on twice at once, each answer
  * logged as `call twice <count> <refusal>`), c her camera, s her screen, l she leaves. `--refuse=1` answers EveryUI's
  * ask for the devices with no (`CallPrompts.permission`), `--allow=1` with yes, and `--share=1` chooses the first
  * screen offered (`CallPrompts.screen`); without them EveryUI's own dialogs ask.
  *
  * With `--key=<hex>` Ada's call is encrypted end to end (`CallKeys`, the key shared, at index 0), and with `--key2=<hex>`
  * Ben's (the same key, or another to see frames that will not open); each logs `call encrypted <on>` and `ben encrypted
  * <on>` as its sealing turns on, `call sealed <identity ...>` as the participants Ada sees sealed change, `call decrypt
  * <identity> <reason>` the first time Ada's frames from someone will not open, and `call encryption <supported> <why>` as
  * it starts (0.1.99).
  *
  * Logs what each call says as it changes: `call state <state>` and `ben state <state>`, `call people <identity:mic:cam:
  * screen ...>` (Ada's) and `ben people ...`, `call left <identity>` and `ben left <identity>` as someone goes from the
  * call, `call speaking <identity>` the first time Ada sees someone speak, `call send <source> <on> <refusal>`, `call
  * access <kind> <permission>`, `preview camera <state>`, `preview mic <state>`, `preview level heard` (`preview level
  * heard again` the first time after key h), `call devices <n>` as the devices are listed, and `call names
  * camera=<name> microphone=<name>` as a pre-join step would name them (the one chosen, else the first listed, else
  * `none`). */
object CallDemo {
  def run(): Unit = {
    ui.backgroundColor @= everyui.Color.fromHex("#202020")
    val url = Host.args.getOrElse("url", "")
    val token = Host.args.getOrElse("token", "")
    if (Host.args.contains("refuse")) CallPrompts.permission @= Some(_.refuse())
    if (Host.args.contains("allow")) CallPrompts.permission @= Some(_.allow())
    if (Host.args.contains("share")) CallPrompts.screen @= Some(ask => ask.sources.headOption.fold(ask.cancel())(ask.choose))
    Platform.log("call supported " + MediaDevices.supported)
    val keys = CallDemo.keys("key")
    val keys2 = CallDemo.keys("key2")

    MediaDevices.microphoneAccess.attach(a => Platform.log("call access microphone " + a))
    MediaDevices.cameraAccess.attach(a => Platform.log("call access camera " + a))
    MediaDevices.microphones.attach(_ => Platform.log("call devices " + (MediaDevices.microphones().size +
      MediaDevices.cameras().size + MediaDevices.speakers().size).toString))
    // the devices as a pre-join step names them: the one chosen, else the first listed, else none
    val names = reactify.Val("camera=" + CallDemo.named(MediaDevices.cameras(), MediaDevices.camera()) +
      " microphone=" + CallDemo.named(MediaDevices.microphones(), MediaDevices.microphone()))
    Platform.log("call names " + names())
    names.attach(n => Platform.log("call names " + n))

    val preview = new CallPreview
    preview.cameraState.attach(s => Platform.log("preview camera " + s))
    preview.micState.attach(s => Platform.log("preview mic " + s))
    var heard = false
    var again = false
    preview.level.attach(l => if (l > 0.0 && (!heard || again)) {
      Platform.log(if (heard) "preview level heard again" else "preview level heard")
      heard = true
      again = false
    })
    val own = new CameraPreview(preview)
    place(own, 20.0, 20.0)
    ui.children += own

    val call = new Call
    follow("call", call)
    Platform.log("call encryption " + call.encryptionSupported + " " + call.whyNotEncrypted.getOrElse("-"))
    val sealedNow = reactify.Val(call.everyone().filter(_.encrypted).map(_.identity).mkString(" "))
    sealedNow.attach(s => Platform.log("call sealed " + s))
    var undecrypted = Set.empty[String]
    call.decryptFailed.attach { f =>
      val who = f.participant.getOrElse("-")
      if (!undecrypted.contains(who)) {
        undecrypted += who
        Platform.log("call decrypt " + who + " " + f.reason)
      }
    }
    var spoke = Set.empty[String]
    call.everyone.attach(_.filter(_.speaking).map(_.identity).filterNot(spoke.contains).foreach { id =>
      spoke += id
      Platform.log("call speaking " + id)
    })
    val ben = new VideoTile(call, "ben")
    place(ben, 460.0, 20.0)
    ui.children += ben

    Host.args.get("token2").filter(_.nonEmpty).foreach { second =>
      val benCall = new Call
      follow("ben", benCall)
      benCall.connect(url, second, microphone = true, camera = true, encryption = keys2)
      val shared = new ScreenShareView(benCall, Some("ada"))
      place(shared, 20.0, 276.0)
      ui.children += shared
    }

    def send(source: TrackSource, on: Boolean): Option[MediaRefusal] => Unit =
      why => Platform.log("call send " + source + " " + on + " " + why)
    var joined = false
    everyui.focus.Focus.onKeyEvent(e => e.name match {
      case "h" =>
        again = true
        true
      case "j" if !joined =>
        joined = true
        call.join(url, token, preview, encryption = keys)
        own.dispose()
        val mine = new VideoTile(call, "ada")
        place(mine, 20.0, 20.0)
        ui.children += mine
        true
      case "m" =>
        call.setMicrophone(!call.microphone(), send(TrackSource.Microphone, !call.microphone()))
        true
      case "n" =>
        // (turned on twice at once, as a second press before the first is answered)
        var answered = 0
        val twice: Option[MediaRefusal] => Unit = why => {
          answered += 1
          Platform.log("call twice " + answered.toString + " " + why)
        }
        call.setMicrophone(true, twice)
        call.setMicrophone(true, twice)
        true
      case "c" =>
        call.setCamera(!call.camera(), send(TrackSource.Camera, !call.camera()))
        true
      case "s" =>
        call.setScreen(!call.screen(), send(TrackSource.Screen, !call.screen()))
        true
      case "l" =>
        call.leave()
        true
      case _ => false
    })
  }

  /** `--<name>=<hex>`'s key, as a call's shared key at index 0 (None without it). */
  def keys(name: String): Option[CallKeys] = Host.args.get(name).filter(_.nonEmpty).map { hex =>
    val bytes = hex.grouped(2).map(b => Integer.parseInt(b, 16).toByte).toArray
    val k = new CallKeys
    k.setKey(None, 0, bytes)
    k
  }

  /** The device of `listed` chosen (`id`), else the first, by the name it shows; "none" where none is listed. */
  def named(listed: Vector[MediaDevice], id: Option[String]): String =
    id.flatMap(i => listed.find(_.id == i)).orElse(listed.headOption).map(_.shown).getOrElse("none")

  private def place(c: everyui.component.Component, left: Double, top: Double): Unit = {
    c.position.left @= left
    c.position.top @= top
    c.size.width @= 420.0
    c.size.height @= 236.0
  }

  // what `call` says, logged as `name ...` as it changes
  private def follow(name: String, call: Call): Unit = {
    call.state.attach(s => Platform.log(name + " state " + s))
    call.encrypted.attach(on => Platform.log(name + " encrypted " + on))
    val people = reactify.Val(call.everyone().map(p => p.identity + ":" + (if (p.microphone) "mic" else "-") + ":" +
      (if (p.camera.nonEmpty) "cam" else "-") + ":" + (if (p.screen.nonEmpty) "screen" else "-")).mkString(" "))
    people.attach(p => Platform.log(name + " people " + p))
    var there = Set.empty[String]
    call.everyone.attach { now =>
      val ids = now.map(_.identity).toSet
      (there -- ids).foreach(id => Platform.log(name + " left " + id))
      there = ids
    }
  }
}

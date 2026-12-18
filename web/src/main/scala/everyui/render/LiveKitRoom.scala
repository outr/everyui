package everyui.render

import everyui.call.*
import org.scalajs.dom
import org.scalajs.dom.html

import scala.scalajs.js
import scala.scalajs.js.typedarray.Uint8Array

/** One call in LiveKit's client (LiveKitEngine): a `Room` of its, joined once its script is in the page. What the room
  * says (who is there, their tracks muted or not, who speaks, the connection) is read afresh into `CallParticipant`s
  * on each of its events. Each remote sound plays in a hidden `<audio>` element of its own in the page's body,
  * silenced while the call is not `audible`; each picture is a `<video>` drawn into its `CallVideo`'s box. The adaptive
  * stream is on, so a picture is sent only as large as its box draws it, and not at all while none does. It records
  * and sends as the call's settings say (LiveKitOptions: the microphone's processing, the camera's size and layers),
  * and changes what it sends as they change (`choose`). Encrypted end to end (`encrypt`, the call's `CallKeys`), it
  * is made with LiveKit's own encryption (`encryption`: a `BaseKeyProvider` with the keys' options and LiveKit's worker,
  * started by its address on the page's own origin, LiveKitScript.workerUrl), its sealing turned on before it connects
  * (`setE2EEEnabled`), and nothing another sends in the clear played or drawn. */
class LiveKitRoom(feed: CallFeed) extends CallRoom {
  private var room: js.Dynamic = null
  private var left = false
  // the room reached: until then its own end (a join failure, said of any) waits for why joining failed
  private var joined = false
  private var hearing = true
  // each remote sound's element, by its track's sid
  private var sounds: Map[String, html.Element] = Map.empty
  // each picture drawn, by its track's sid and the box it is drawn in
  private var pictures: Map[(String, CallVideo), html.Element] = Map.empty
  // a preview's devices taken over as the call was joined (Call.join), and the kinds of them sent once already
  private var taken: Option[LiveKitPreview] = None
  private var handed: Set[DeviceKind] = Set.empty
  // the sends of each source not yet answered, the first of them under way (`send`)
  private var queued: Map[TrackSource, Vector[(Boolean, Option[String], Option[MediaRefusal] => Unit)]] = Map.empty
  // what is recorded and sent with (CallChoices), the quality the camera was last published at, and whether it is
  // being published again at another
  private var chosen: CallChoices = CallChoices()
  private var sentQuality: VideoQuality = VideoQuality.Auto
  private var resending = false
  // end-to-end encryption (`encrypt`): the call's keys' options, LiveKit's key provider and worker once the client is
  // in, the keys set before then (copied, zeroed once imported), and the imports chained so they land in order
  private var sealing: Option[CallKeys] = None
  private var provider: js.Dynamic = null
  private var worker: js.Dynamic = null
  private var heldKeys: Vector[(Option[String], Int, Uint8Array)] = Vector.empty
  private var heldRatchets: Vector[(Option[String], Option[Int])] = Vector.empty
  private var imports: js.Dynamic = null

  def connect(url: String, token: String, devices: Map[DeviceKind, String]): Unit = LiveKitScript.load { ok =>
    if (!left) {
      if (ok) open(url, token, devices) else feed.state(CallState.Ended(CallEnd.Unavailable))
    }
  }

  private def open(url: String, token: String, devices: Map[DeviceKind, String]): Unit = {
    val client = LiveKitScript.client
    if (!js.isUndefined(client.setLogLevel)) client.setLogLevel("warn")
    val options = js.Dynamic.literal(adaptiveStream = true, dynacast = true,
      audioCaptureDefaults = LiveKitOptions.audio(chosen, devices.get(DeviceKind.Microphone)),
      videoCaptureDefaults = LiveKitOptions.video(chosen, devices.get(DeviceKind.Camera)),
      publishDefaults = LiveKitOptions.publish(chosen))
    devices.get(DeviceKind.Speaker).foreach(id => options.audioOutput = js.Dynamic.literal(deviceId = id))
    sealing match {
      case Some(keys) => encryptionFor(client, keys) match {
        case Left(why) =>
          release()
          feed.state(CallState.Ended(CallEnd.NotEncrypted(why)))
        case Right(encryption) =>
          options.encryption = encryption
          val r: Either[Throwable, js.Dynamic] = try Right(js.Dynamic.newInstance(client.Room)(options)) catch {
            // (LiveKit's own check, as the room is made: a browser that cannot reach the frames)
            case e: Throwable => Left(e)
          }
          r match {
            case Left(e) =>
              release()
              feed.state(CallState.Ended(CallEnd.NotEncrypted(LiveKitRoom.thrown(e))))
            case Right(made) =>
              room = made
              heard(made)
              keysIn()
              // sealing on before the room is joined, so nothing is ever sent in the clear
              LiveKitRoom.after(made.setE2EEEnabled(true))(_ => if (!left) join(made, url, token), e => if (!left) {
                release()
                feed.state(CallState.Ended(CallEnd.NotEncrypted(WebErrors.message(e))))
              })
          }
      }
      case None =>
        val r = js.Dynamic.newInstance(client.Room)(options)
        room = r
        heard(r)
        join(r, url, token)
    }
  }

  // LiveKit's encryption for the room's options (`encryption`): its key provider with the keys' options, and its worker
  // started by its address (a Trusted Type of the page's own origin where the page is strict); or why it cannot be
  private def encryptionFor(client: js.Dynamic, keys: CallKeys): Either[String, js.Dynamic] =
    if (js.typeOf(client.isE2EESupported) != "function" || !client.isE2EESupported().asInstanceOf[Boolean]) {
      Left("this browser cannot encrypt a call's media: it has neither RTCRtpScriptTransform nor insertable streams")
    }
    else if (js.isUndefined(client.BaseKeyProvider) || js.isUndefined(client.createKeyMaterialFromBuffer)) {
      Left("LiveKit's client here has no end-to-end encryption")
    }
    else try {
      val url = LiveKitScript.workerUrl
      val w = js.Dynamic.newInstance(js.Dynamic.global.Worker)(TrustedTypes.scriptUrl(url))
      worker = w
      provider = js.Dynamic.newInstance(client.BaseKeyProvider)(js.Dynamic.literal(
        sharedKey = !keys.perParticipant, ratchetWindowSize = keys.ratchetWindow,
        failureTolerance = keys.failureTolerance, keyringSize = keys.keyringSize))
      Right(js.Dynamic.literal(keyProvider = provider, worker = w))
    }
    catch {
      case e: Throwable => Left("LiveKit's encryption worker could not be started: " + LiveKitRoom.thrown(e))
    }

  private def join(r: js.Dynamic, url: String, token: String): Unit =
    LiveKitRoom.after(r.connect(url, token))(_ => if (left) r.disconnect() else {
      joined = true
      feed.state(CallState.Connected)
      blocked()
      refresh()
    }, e => if (!left) {
      release()
      feed.state(CallState.Ended(LiveKitRoom.failed(e)))
    })

  // what the room says, heard
  private def heard(r: js.Dynamic): Unit = {
    LiveKitRoom.refreshing.foreach(event => r.on(event, (() => refresh()): js.Function0[Unit]))
    r.on("trackSubscribed", ((track: js.Dynamic, publication: js.Dynamic) => {
      // (in a call encrypted end to end, nothing sent in the clear is played)
      if (String.valueOf(track.kind) == "audio" && clearAllowed(publication)) play(track)
      refresh()
    }): js.Function2[js.Dynamic, js.Dynamic, Unit])
    r.on("trackUnsubscribed", ((track: js.Dynamic) => {
      silence(String.valueOf(track.sid), track)
      refresh()
    }): js.Function1[js.Dynamic, Unit])
    r.on("reconnecting", (() => feed.state(CallState.Reconnecting)): js.Function0[Unit])
    r.on("signalReconnecting", (() => feed.state(CallState.Reconnecting)): js.Function0[Unit])
    r.on("reconnected", (() => {
      feed.state(CallState.Connected)
      refresh()
    }): js.Function0[Unit])
    r.on("disconnected", ((reason: js.Any) => if (joined) {
      release()
      feed.state(CallState.Ended(LiveKitRoom.ended(reason)))
    }): js.Function1[js.Any, Unit])
    r.on("audioPlaybackChanged", (() => blocked()): js.Function0[Unit])
    if (sealing.nonEmpty) {
      r.on("participantEncryptionStatusChanged", ((on: Boolean, p: js.Dynamic) => {
        if (LiveKitRoom.defined(p) && LiveKitRoom.defined(r.localParticipant) &&
          String.valueOf(p.identity) == String.valueOf(r.localParticipant.identity)) feed.encrypted(on)
        refresh()
      }): js.Function2[Boolean, js.Dynamic, Unit])
      // (its words never hold a key: the reason, the index, whose)
      r.on("encryptionError", ((e: js.Any, p: js.Dynamic) => {
        val d = e.asInstanceOf[js.Dynamic]
        // (its own words, "InvalidKey: ...", not WebErrors' "Error: ...")
        val message =
          if (LiveKitRoom.defined(e) && LiveKitRoom.defined(d.message)) String.valueOf(d.message) else String.valueOf(e)
        val who = if (LiveKitRoom.defined(p) && LiveKitRoom.defined(p.identity)) Some(String.valueOf(p.identity)) else None
        feed.decryptFailed(DecryptFailure(who, DecryptFailure.reasonOf(message), message))
      }): js.Function2[js.Any, js.Dynamic, Unit])
    }
  }

  /** Encrypt the call end to end with `keys`'s options: the room is made with LiveKit's encryption as it connects. */
  override def encrypt(keys: CallKeys): Unit = if (!left) sealing = Some(keys)

  /** `key` at `index`, for everyone or `participant`'s: copied (`key` is zeroed as this returns), and imported as
    * LiveKit's key material (HKDF, never readable again) once its provider is made, the copy then zeroed. */
  override def setKey(participant: Option[String], index: Int, key: Array[Byte]): Unit = if (!left) {
    val copy = new Uint8Array(key.length)
    var i = 0
    while (i < key.length) {
      copy(i) = (key(i) & 0xff).toShort
      i += 1
    }
    heldKeys :+= ((participant, index, copy))
    keysIn()
  }

  override def ratchet(participant: Option[String], index: Option[Int]): Unit = if (!left) {
    heldRatchets :+= ((participant, index))
    keysIn()
  }

  // the keys and ratchets held, handed to LiveKit's provider once it is made, in the order they were set: each key
  // imported after the one before it, so the last set is the one sealed with
  private def keysIn(): Unit = if (provider != null && !left) {
    val client = LiveKitScript.client
    val p = provider
    val keys = heldKeys
    heldKeys = Vector.empty
    keys.foreach { case (who, index, bytes) =>
      val importing: js.Function1[Any, js.Any] = _ => client.createKeyMaterialFromBuffer(bytes.buffer)
      val imported: js.Function1[js.Dynamic, Unit] = material => {
        LiveKitRoom.zero(bytes)
        if (!left && (p eq provider)) p.onSetEncryptionKey(material, LiveKitRoom.optional(who), index)
      }
      val refused: js.Function1[Any, Unit] = e => {
        LiveKitRoom.zero(bytes)
        Platform.log("[call] a call's key could not be imported: " + WebErrors.message(e))
      }
      imports = chained().`then`(importing).`then`(imported, refused)
    }
    val asked = heldRatchets
    heldRatchets = Vector.empty
    asked.foreach { case (who, index) =>
      val ratcheting: js.Function1[Any, Unit] = _ =>
        if (!left && (p eq provider)) p.ratchetKey(LiveKitRoom.optional(who), index.fold[js.Any](js.undefined)(i => i))
      imports = chained().`then`(ratcheting)
    }
  }

  // the last key's import, or a promise already resolved
  private def chained(): js.Dynamic = if (imports == null) js.Dynamic.global.Promise.resolve() else imports

  // whether a remote track of `publication` may be played or drawn: any in a call not encrypted end to end, and only
  // one LiveKit says is sealed in one that is (a server could otherwise slip a sender in the clear into the call)
  private def clearAllowed(publication: js.Dynamic): Boolean =
    sealing.isEmpty || (LiveKitRoom.defined(publication) && publication.isEncrypted.asInstanceOf[Boolean])

  override def take(media: PreviewMedia): Unit = media match {
    case mine: LiveKitPreview if !left =>
      mine.taken = true
      taken = Some(mine)
    case other => other.stop()
  }

  def leave(): Unit = if (!left) {
    left = true
    release()
    if (room != null) room.disconnect()
  }

  /** `source` sent or stopped once the last send of it is answered: LiveKit's second ask while the first still opens its
    * device waits up to ten seconds for that one's track and, where its device could not be had, resolves with nothing
    * sent, which was answered as sent (on Qt, a microphone refused at EveryUI's ask said as let, the person turning it on
    * as the call joined, on a loaded machine). */
  def send(source: TrackSource, on: Boolean, device: Option[String], done: Option[MediaRefusal] => Unit): Unit = {
    val waiting = queued.getOrElse(source, Vector.empty)
    queued += source -> (waiting :+ ((on, device, done)))
    if (waiting.isEmpty) sendNext(source)
  }

  // the first send of `source` waiting, made; once answered, the next made and this one's answer given
  private def sendNext(source: TrackSource): Unit =
    queued.get(source).flatMap(_.headOption).foreach { case (on, device, done) =>
      sendNow(source, on, device, why => {
        val rest = queued.getOrElse(source, Vector.empty).drop(1)
        if (rest.isEmpty) queued -= source else queued += source -> rest
        if (rest.nonEmpty) sendNext(source)
        done(why)
      })
    }

  private def sendNow(source: TrackSource, on: Boolean, device: Option[String],
                      done: Option[MediaRefusal] => Unit): Unit = {
    val kind = source match {
      case TrackSource.Microphone => Some(DeviceKind.Microphone)
      case TrackSource.Camera => Some(DeviceKind.Camera)
      case _ => None
    }
    (taken, kind) match {
      // the preview's own track, the first time its kind is sent: published as it is, its device not opened again
      // (from then on it is LiveKit's, muted and unmuted by `enable`)
      case (Some(preview), Some(k)) if on && room != null && !left && !handed.contains(k) =>
        handed += k
        preview.whenOpen(k) {
          case Some(t) if room != null && !left =>
            if (k == DeviceKind.Camera) sentQuality = chosen.quality
            val publishing = if (k == DeviceKind.Camera) LiveKitOptions.publish(chosen) else js.Dynamic.literal()
            LiveKitRoom.after(room.localParticipant.publishTrack(t, publishing))(_ => {
              refresh()
              done(None)
            }, e => {
              refresh()
              done(Some(CallAccess.refusal(e)))
            })
          case _ => enable(source, on, device, done)
        }
      case _ => enable(source, on, device, done)
    }
  }

  private def enable(source: TrackSource, on: Boolean, device: Option[String],
                     done: Option[MediaRefusal] => Unit): Unit =
    if (room == null || left) done(if (on) Some(MediaRefusal.Unavailable) else None)
    else {
      val local = room.localParticipant
      val asked: Option[js.Dynamic] = source match {
        case TrackSource.Microphone => Some(local.setMicrophoneEnabled(on, LiveKitOptions.audio(chosen, device)))
        case TrackSource.Camera =>
          if (on) sentQuality = chosen.quality
          Some(local.setCameraEnabled(on, LiveKitOptions.video(chosen, device), LiveKitOptions.publish(chosen)))
        // its sound too, where the browser offers it (a tab's)
        case TrackSource.Screen => Some(local.setScreenShareEnabled(on, js.Dynamic.literal(audio = true)))
        case TrackSource.ScreenAudio => None
      }
      asked match {
        case None => done(Some(MediaRefusal.Failed("a screen's sound is shared with the screen")))
        case Some(p) => LiveKitRoom.after(p)(sent => {
          refresh()
          // (turned on, LiveKit answers the publication; nothing where it sent nothing)
          done(if (on && !LiveKitRoom.defined(sent.asInstanceOf[js.Any])) Some(MediaRefusal.InUse) else None)
        }, e => {
          refresh()
          done(Some(CallAccess.refusal(e)))
        })
      }
    }

  def device(kind: DeviceKind, id: Option[String]): Unit = if (room != null && !left) {
    val named = kind match {
      case DeviceKind.Microphone => "audioinput"
      case DeviceKind.Camera => "videoinput"
      case DeviceKind.Speaker => "audiooutput"
    }
    // the system's own: the one Chrome lists as "default", asked for loosely, since Firefox lists none (a camera has
    // none anywhere, and stays as it is)
    if (id.nonEmpty || kind != DeviceKind.Camera) {
      LiveKitRoom.after(room.switchActiveDevice(named, id.getOrElse("default"), id.nonEmpty))(_ => (),
        e => Platform.log("[call] could not switch " + named + ": " + WebErrors.message(e)))
    }
  }

  /** The settings recorded and sent with: before the room is reached, those its tracks are made with; once in it, the
    * microphone's processing changed on the track sent (LiveKitOptions.process), and the camera sent again at another
    * quality (taken off, opened again at the new size and published with its layers: those watching see its face for
    * a moment), or, for Audio only or a camera turned off, taken off and stopped, published afresh as it is next
    * turned on. */
  override def choose(choices: CallChoices): Unit = {
    val was = chosen
    chosen = choices
    if (room != null && !left && joined) {
      if (!was.sameProcessing(choices)) own("microphone").foreach { t =>
        LiveKitOptions.process(t, choices, choices.microphone, _ => ())
      }
      if (was.quality != choices.quality) resend()
    }
  }

  // the camera published again at the quality chosen, one change at a time, the last one chosen winning
  private def resend(): Unit = if (!resending && room != null && !left) {
    val local = room.localParticipant
    val pub = local.getTrackPublication("camera")
    if (LiveKitRoom.defined(pub) && LiveKitRoom.defined(pub.track) && sentQuality != chosen.quality) {
      val t = pub.track
      val q = chosen
      sentQuality = q.quality
      resending = true
      val done: Any => Unit = _ => {
        resending = false
        refresh()
        resend()
      }
      if (q.video.isEmpty || pub.isMuted.asInstanceOf[Boolean]) {
        LiveKitRoom.after(local.unpublishTrack(t, true))(done, done)
      }
      else {
        val failed: Any => Unit = e => {
          Platform.log("[call] could not send the camera at " + q.quality.name + ": " + WebErrors.message(e))
          done(e)
        }
        LiveKitRoom.after(local.unpublishTrack(t, false))(_ =>
          LiveKitRoom.after(t.restartTrack(LiveKitOptions.video(q, q.camera.orElse(LiveKitOptions.device(t)))))(_ =>
            LiveKitRoom.after(local.publishTrack(t, LiveKitOptions.publish(q)))(done, failed), failed), failed)
      }
    }
  }

  /** The microphone sent, heard through an analyser (`CallAccess.analyse`) on its own track: looked for again every
    * half second, so a microphone published, taken off or opened again (another device, other processing) is
    * followed; silent while there is none, or while it is muted. */
  override def meter(level: Double => Unit): () => Unit = {
    var heard: Option[js.Dynamic] = None
    var hearing: () => Unit = () => ()
    val look = () => {
      val now = own("microphone").map(_.mediaStreamTrack)
      if (now.map(_.asInstanceOf[js.Any]) != heard.map(_.asInstanceOf[js.Any])) {
        hearing()
        heard = now
        level(0.0)
        hearing = now.map { m =>
          CallAccess.analyse(js.Dynamic.newInstance(dom.window.asInstanceOf[js.Dynamic].MediaStream)(js.Array(m)), level)
        }.getOrElse(() => ())
      }
    }
    look()
    val timer = dom.window.setInterval(() => look(), 500)
    () => {
      dom.window.clearInterval(timer)
      hearing()
      hearing = () => ()
    }
  }

  // this person's own track of `source` ("microphone", "camera"), where one is published
  private def own(source: String): Option[js.Dynamic] = if (room == null || left) None else {
    val pub = room.localParticipant.getTrackPublication(source)
    if (LiveKitRoom.defined(pub) && LiveKitRoom.defined(pub.track)) Some(pub.track.asInstanceOf[js.Dynamic]) else None
  }

  def audible(on: Boolean): Unit = {
    hearing = on
    sounds.values.foreach(el => el.asInstanceOf[js.Dynamic].muted = !on)
  }

  def startAudio(): Unit = if (room != null && !left) {
    LiveKitRoom.after(room.startAudio())(_ => blocked(), _ => blocked())
  }

  def show(track: CallTrack, into: CallVideo): Unit =
    if (room != null && !left && !pictures.contains((track.id, into))) find(track.id).foreach { t =>
      val el = t.attach().asInstanceOf[html.Element]
      el.setAttribute("playsinline", "")
      el.asInstanceOf[js.Dynamic].muted = true
      el.style.cssText = "position:absolute;left:0;top:0;width:100%;height:100%;display:block;" +
        "object-fit:" + (if (into.cover()) "cover" else "contain") +
        (if (into.mirror()) ";transform:scaleX(-1)" else "")
      into.node.el.appendChild(el)
      pictures += (track.id, into) -> el
    }

  def hide(track: CallTrack, into: CallVideo): Unit = pictures.get((track.id, into)).foreach { el =>
    find(track.id).foreach(t => t.detach(el))
    if (el.parentNode != null) el.parentNode.removeChild(el)
    pictures -= ((track.id, into))
  }

  // the room's track with `sid`: a remote one subscribed to (in a call encrypted end to end, only one sealed), or this
  // person's own
  private def find(sid: String): Option[js.Dynamic] = if (room == null) None else {
    var found: Option[js.Dynamic] = None
    val look = (p: js.Dynamic) => p.trackPublications.forEach(((pub: js.Dynamic) => {
      if (found.isEmpty && String.valueOf(pub.trackSid) == sid && LiveKitRoom.defined(pub.track) &&
        ((p eq room.localParticipant) || clearAllowed(pub))) {
        found = Some(pub.track)
      }
    }): js.Function1[js.Dynamic, Unit])
    look(room.localParticipant)
    room.remoteParticipants.forEach(((p: js.Dynamic) => look(p)): js.Function1[js.Dynamic, Unit])
    found
  }

  private def play(track: js.Dynamic): Unit = {
    val sid = String.valueOf(track.sid)
    if (!sounds.contains(sid)) {
      val el = track.attach().asInstanceOf[html.Element]
      el.style.display = "none"
      el.asInstanceOf[js.Dynamic].muted = !hearing
      dom.document.body.appendChild(el)
      sounds += sid -> el
    }
  }

  private def silence(sid: String, track: js.Dynamic): Unit = sounds.get(sid).foreach { el =>
    track.detach(el)
    if (el.parentNode != null) el.parentNode.removeChild(el)
    sounds -= sid
  }

  private def blocked(): Unit = if (room != null) feed.audioBlocked(!room.canPlaybackAudio.asInstanceOf[Boolean])

  // every element let go of: the sounds' taken out of the page, the pictures' out of their boxes
  private def release(): Unit = {
    // the preview's tracks: those sent LiveKit stops itself as the room is left, and any not sent are stopped here
    taken.foreach(_.stop())
    taken = None
    sounds.values.foreach(el => if (el.parentNode != null) el.parentNode.removeChild(el))
    sounds = Map.empty
    pictures.values.foreach(el => if (el.parentNode != null) el.parentNode.removeChild(el))
    pictures = Map.empty
    // the keys not yet imported zeroed, the provider let go (what it imported was never readable), the worker stopped
    heldKeys.foreach(k => LiveKitRoom.zero(k._3))
    heldKeys = Vector.empty
    heldRatchets = Vector.empty
    provider = null
    imports = null
    if (worker != null) worker.terminate()
    worker = null
  }

  private def refresh(): Unit = if (room != null && !left) {
    val local = room.localParticipant
    var remote = Vector.empty[CallParticipant]
    val encrypting = sealing.nonEmpty
    val add: js.Function1[js.Dynamic, Unit] = p => remote :+= LiveKitRoom.person(p, false, encrypting)
    room.remoteParticipants.forEach(add)
    feed.people(Some(LiveKitRoom.person(local, true, encrypting, room.isE2EEEnabled.asInstanceOf[Boolean])), remote)
    feed.sending(TrackSource.Microphone, local.isMicrophoneEnabled.asInstanceOf[Boolean])
    feed.sending(TrackSource.Camera, local.isCameraEnabled.asInstanceOf[Boolean])
    feed.sending(TrackSource.Screen, local.isScreenShareEnabled.asInstanceOf[Boolean])
  }
}

object LiveKitRoom {
  /** The room's events after which who is there, and what they send, is read again. */
  val refreshing: List[String] = List("connected", "participantConnected", "participantDisconnected", "trackPublished",
    "trackUnpublished", "trackMuted", "trackUnmuted", "localTrackPublished", "localTrackUnpublished",
    "activeSpeakersChanged", "participantNameChanged", "connectionQualityChanged", "trackSubscriptionFailed")

  /** `ok` once `promise` resolves, with what it resolves to, or `failed` with what it rejects with. */
  private[render] def after(promise: js.Dynamic)(ok: Any => Unit, failed: Any => Unit): Unit =
    promise.`then`(ok: js.Function1[Any, Unit], failed: js.Function1[Any, Unit])

  private[render] def defined(v: js.Any): Boolean = v != null && !js.isUndefined(v)

  private def text(v: js.Any): String = if (defined(v)) String.valueOf(v) else ""

  /** A LiveKit participant as the call shows them. In a call encrypted end to end (`encrypting`), another's track in
    * the clear is not shown, and they are `encrypted` once every track they send says it is sealed (LiveKit's
    * `isEncrypted`); this person is once their sealing is on (`sealing`, the room's `isE2EEEnabled`). */
  def person(p: js.Dynamic, local: Boolean, encrypting: Boolean = false, sealing: Boolean = false): CallParticipant = {
    val identity = text(p.identity)
    def track(source: String, as: TrackSource): Option[CallTrack] = {
      val pub = p.getTrackPublication(source)
      if (!defined(pub) || pub.isMuted.asInstanceOf[Boolean] || !defined(pub.track)) None
      else if (encrypting && !local && !pub.isEncrypted.asInstanceOf[Boolean]) None
      else Some(CallTrack(text(pub.trackSid), as, identity))
    }
    val level = p.audioLevel
    val encrypted = encrypting && (if (local) sealing else defined(p.isEncrypted) && p.isEncrypted.asInstanceOf[Boolean])
    CallParticipant(identity, text(p.name), local, p.isSpeaking.asInstanceOf[Boolean],
      if (defined(level)) level.asInstanceOf[Double] else 0.0, p.isMicrophoneEnabled.asInstanceOf[Boolean],
      track("camera", TrackSource.Camera), track("screen_share", TrackSource.Screen),
      quality(text(p.connectionQuality)), encrypted)
  }

  /** What was thrown, as words: a JavaScript error's as WebErrors says it. */
  private[render] def thrown(e: Throwable): String = e match {
    case js.JavaScriptException(x) => WebErrors.message(x)
    case other => String.valueOf(other.getMessage)
  }

  /** `who` as LiveKit takes an identity it may be given: undefined for none. */
  private[render] def optional(who: Option[String]): js.Any = who.fold[js.Any](js.undefined)(s => s)

  /** `bytes` set to 0. */
  private[render] def zero(bytes: Uint8Array): Unit = {
    var i = 0
    while (i < bytes.length) {
      bytes(i) = 0
      i += 1
    }
  }

  def quality(q: String): CallQuality = q match {
    case "excellent" => CallQuality.Excellent
    case "good" => CallQuality.Good
    case "poor" => CallQuality.Poor
    case "lost" => CallQuality.Lost
    case _ => CallQuality.Unknown
  }

  /** Why the room says it ended (its DisconnectReason, a number). */
  def ended(reason: js.Any): CallEnd =
    if (!defined(reason)) CallEnd.Lost
    else reason.asInstanceOf[Double].toInt match {
      case 1 => CallEnd.Left
      case 2 => CallEnd.Replaced
      case 4 => CallEnd.Removed
      case 5 | 10 => CallEnd.Closed
      case 7 => CallEnd.Refused("could not join the room")
      case 11 | 12 | 13 => CallEnd.Closed
      case 15 => CallEnd.Failed("media failure")
      case 16 => CallEnd.Failed("agent error")
      // SERVER_SHUTDOWN, STATE_MISMATCH, MIGRATION, SIGNAL_CLOSE, CONNECTION_TIMEOUT, and anything unknown
      case _ => CallEnd.Lost
    }

  /** Why joining failed (a ConnectionError's reason, or whatever else was thrown). Its `reason`, a number, and not
    * its `reasonName`: the client wraps a server's refusal (a 401 for a token it did not sign) in an error of its own,
    * "could not establish signal connection", taking on the refusal's reason but keeping its own name for it. */
  def failed(e: Any): CallEnd = {
    val d = e.asInstanceOf[js.Dynamic]
    val said =
      if (defined(d.asInstanceOf[js.Any]) && defined(d.message)) String.valueOf(d.message) else String.valueOf(e)
    val reason = if (defined(d.reason) && js.typeOf(d.reason) == "number") d.reason.asInstanceOf[Double].toInt else -1
    if (WebErrors.name(e) != "ConnectionError") CallEnd.Failed(WebErrors.message(e))
    else reason match {
      // ConnectionErrorReason: NotAllowed 0, Cancelled 3, LeaveRequest 4
      case 0 => CallEnd.Refused(said)
      case 3 | 4 => CallEnd.Left
      case _ => CallEnd.Failed(said)
    }
  }
}

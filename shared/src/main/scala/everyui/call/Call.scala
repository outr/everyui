package everyui.call

import reactify.*

/** A call: this person in a room of a media server with others, hearing and seeing them and sent their own
  * microphone, camera and screen as they choose. The app's server mints the token that lets them in (for LiveKit, a
  * JWT naming the room and the person) and keeps whatever it knows of the room; the call only joins it.
  *
  * Who is there is `participants` (everyone else) and `local` (this person, once in), each as the room last told of
  * them: whether they are speaking, their microphone, their camera's and screen's tracks for a [[VideoTile]] or a
  * [[ScreenShareView]] to draw, how well they are heard. The others' sound plays by itself while `audible`, through
  * the chosen speaker (`MediaDevices.speaker`); a browser may hold it back until the page is used (`audioBlocked`),
  * when a click on anything calls `startAudio`.
  *
  * Joined from a [[CallPreview]] (`join`, a meeting's "ready to join?" page), it sends the camera and the microphone
  * the preview opened, those very tracks, each on or off as it was there.
  *
  * It sends as `CallSettings` says (the microphone's processing, the camera's quality, or no camera at all), and
  * follows a change made during the call at once.
  *
  * The engine is the platform's (`CallEngine.default`: LiveKit's client in a browser, which is loaded the first time
  * a call connects, and the same client in a page of Qt WebEngine's on the Linux desktop with everyui-qt-web) or the
  * app's own. Where there is none (`supported` false: JavaFX's desktop, Android, a Roku, an Apple TV for now) a call
  * ends as it connects, with `CallEnd.Unavailable`.
  *
  * Given `CallKeys` (`encryption`), it is encrypted end to end: every frame sealed on the device that sends it with the
  * app's keys, which EveryUI carries to the engine and never derives, so the media server forwards what it cannot
  * read (`encrypted` says this person's sealing is on, each participant's `encrypted` theirs, `decryptFailed` tells of
  * frames that would not open). Where the engine cannot encrypt here (`whyNotEncrypted`) the call ends as it connects,
  * `CallEnd.NotEncrypted`, and is never joined in the clear instead (0.1.99).
  *
  * {{{
  *   val call = new Call
  *   call.state.attach {
  *     case CallState.Ended(why) => bar.visible @= false
  *     case _ =>
  *   }
  *   call.connect(server.liveKitUrl, token, microphone = true)
  *   muteButton.event.click.attach(_ => call.setMicrophone(!call.microphone()))
  *   grid.children.bindMaking(call.everyone().map(_.identity))(id => new VideoTile(call, id))
  *   ...
  *   call.leave()
  * }}} */
class Call(val engine: CallEngine = CallEngine.default) {
  private val stateNow: Var[CallState] = Var(CallState.Idle)
  private val remoteNow: Var[Vector[CallParticipant]] = Var(Vector.empty)
  private val localNow: Var[Option[CallParticipant]] = Var(None)
  private val sendingNow: Var[Set[TrackSource]] = Var(Set.empty)
  private val blockedNow: Var[Boolean] = Var(false)
  private val encryptedNow: Var[Boolean] = Var(false)

  /** Where it stands: idle, connecting, connected, reconnecting, or ended and why. */
  val state: Val[CallState] = stateNow
  /** Everyone else in the room, in the order the room gives them. */
  val participants: Val[Vector[CallParticipant]] = remoteNow
  /** This person, once in the room. */
  val local: Val[Option[CallParticipant]] = localNow
  /** This person, then everyone else: a grid's tiles. */
  val everyone: Val[Vector[CallParticipant]] = Val(localNow().toVector ++ remoteNow())
  /** Whether this person's microphone is sent. */
  val microphone: Val[Boolean] = Val(sendingNow().contains(TrackSource.Microphone))
  /** Whether this person's camera is sent. */
  val camera: Val[Boolean] = Val(sendingNow().contains(TrackSource.Camera))
  /** Whether this person shares a screen. */
  val screen: Val[Boolean] = Val(sendingNow().contains(TrackSource.Screen))
  /** Whether the others are heard; off keeps every one of them silent, still in the call. */
  val audible: Var[Boolean] = Var(true)
  /** Whether the browser holds the others' sound back until the page is used: `startAudio` from a click lets it. */
  val audioBlocked: Val[Boolean] = blockedNow
  /** Whether what this person sends is sealed end to end now: a call joined with `CallKeys`, once the engine says its
    * sealing is on. False in a call without them. (0.1.99) */
  val encrypted: Val[Boolean] = encryptedNow
  /** Frames of a call encrypted end to end that would not open (a sender's key not set here, or not theirs), or would
    * not seal: as the engine tells of them, a run at a time. (0.1.99) */
  val decryptFailed: Channel[DecryptFailure] = Channel[DecryptFailure]

  private val room: CallRoom = engine.room(new CallFeed(this))
  // what was asked to be sent before the room was reached, sent once it is
  private var wishes: List[(TrackSource, Boolean, Option[MediaRefusal] => Unit)] = Nil
  private var letGo: List[() => Unit] = Nil
  private var keys: Option[CallKeys] = None

  /** Whether its engine can run a call here. */
  def supported: Boolean = engine.supported

  /** Whether its engine can encrypt a call end to end here (`CallKeys`), so far as it can tell before the call.
    * (0.1.99) */
  def encryptionSupported: Boolean = whyNotEncrypted.isEmpty

  /** Why its engine cannot encrypt a call end to end here, or None where it can: no engine, or the engine's own
    * reason (one that does not encrypt; a browser with no way to reach the frames). (0.1.99) */
  def whyNotEncrypted: Option[String] = if (!engine.supported) Some("nothing runs calls here") else engine.whyNotEncrypted

  /** The keys it was joined with, where it is encrypted end to end. (0.1.99) */
  def encryption: Option[CallKeys] = keys

  /** Whether it has connected and not ended. */
  def live: Boolean = stateNow() == CallState.Connected || stateNow() == CallState.Reconnecting

  /** Join the room at `url` with `token`, sending the microphone and the camera as asked once in (the camera not while
    * `CallSettings.quality` is Audio only). Only once: a call that ended is not joined again.
    *
    * With `encryption`, it is encrypted end to end with those keys (`CallKeys`), or, where its engine cannot encrypt
    * here (`whyNotEncrypted`), ended at once with `CallEnd.NotEncrypted`: never joined in the clear. (0.1.99) */
  def connect(url: String, token: String, microphone: Boolean = true, camera: Boolean = false,
              encryption: Option[CallKeys] = None): Unit =
    if (stateNow() == CallState.Idle) refusedEncryption(encryption) match {
      case Some(why) => stateIs(CallState.Ended(CallEnd.NotEncrypted(why)))
      case None => open(url, token, microphone, camera, encryption)
    }

  // why a call with `encryption` cannot be had here (an engine that runs no calls ends it as unavailable, as before)
  private def refusedEncryption(encryption: Option[CallKeys]): Option[String] =
    if (encryption.isEmpty || !engine.supported) None else engine.whyNotEncrypted

  private def open(url: String, token: String, microphone: Boolean, camera: Boolean,
                   encryption: Option[CallKeys]): Unit = {
    if (microphone) wish(TrackSource.Microphone, true, _ => ())
    if (camera && CallSettings.quality() != VideoQuality.AudioOnly) wish(TrackSource.Camera, true, _ => ())
    stateNow @= CallState.Connecting
    // sent as the settings say, and as they change; Audio only turns the camera off
    room.choose(CallSettings.current())
    val choosing = CallSettings.current.attach(c => if (!stateNow().isInstanceOf[CallState.Ended]) room.choose(c))
    val audioOnly = CallSettings.quality.attach(q => if (q == VideoQuality.AudioOnly) setCamera(false))
    val unfollow: () => Unit = () => {
      CallSettings.current.reactions -= choosing
      CallSettings.quality.reactions -= audioOnly
    }
    letGo = unfollow :: letGo
    follow(MediaDevices.microphone, DeviceKind.Microphone)
    follow(MediaDevices.camera, DeviceKind.Camera)
    follow(MediaDevices.speaker, DeviceKind.Speaker)
    val hearing = audible.attach(on => room.audible(on))
    letGo = (() => audible.reactions -= hearing) :: letGo
    if (!audible()) room.audible(false)
    val devices = List[DeviceKind](DeviceKind.Microphone, DeviceKind.Camera, DeviceKind.Speaker)
      .flatMap(k => MediaDevices.chosen(k).map(k -> _)).toMap
    // sealed from the start: the room told before it connects, and the keys set so far handed to it
    encryption.foreach { k =>
      keys = Some(k)
      room.encrypt(k)
      if (!stateNow().isInstanceOf[CallState.Ended]) k.attach(room)
    }
    if (!stateNow().isInstanceOf[CallState.Ended]) room.connect(url, token, devices)
  }

  /** Join the room at `url` with `token` from a [[CallPreview]]: the camera and the microphone it has open are taken
    * over and sent once in, the very tracks (no second prompt, the device not opened again), and each starts on or
    * off as it is there (one refused, missing or failed starts off). The preview previews nothing more; its views
    * draw on until they are taken apart. Only once, as `connect`; with `encryption` as `connect` has it, and where the
    * call cannot be encrypted the preview is not taken over, and previews on. */
  def join(url: String, token: String, preview: CallPreview, encryption: Option[CallKeys] = None): Unit =
    if (stateNow() == CallState.Idle) refusedEncryption(encryption) match {
      case Some(why) => stateIs(CallState.Ended(CallEnd.NotEncrypted(why)))
      case None =>
        val microphone = preview.micOn() && !preview.micState().refused
        val camera = preview.cameraOn() && !preview.cameraState().refused
        room.take(preview.handOver())
        connect(url, token, microphone, camera, encryption)
    }

  /** Leave the room: everything it holds let go, and the call ended (`CallEnd.Left`). */
  def leave(): Unit = stateNow() match {
    case CallState.Ended(_) => ()
    case CallState.Idle => stateIs(CallState.Ended(CallEnd.Left))
    case _ =>
      room.leave()
      stateIs(CallState.Ended(CallEnd.Left))
  }

  /** Send the microphone, or stop: `done` hears why it could not be (None: done). Asked before the room is reached,
    * it is done once it is. A call that ended answers `MediaRefusal.Unavailable` to turning one on. */
  def setMicrophone(on: Boolean, done: Option[MediaRefusal] => Unit = _ => ()): Unit =
    set(TrackSource.Microphone, on, done)

  /** Send the camera, or stop, as `setMicrophone`. Turned on while `CallSettings.quality` is Audio only, it goes back
    * to Auto. */
  def setCamera(on: Boolean, done: Option[MediaRefusal] => Unit = _ => ()): Unit = {
    if (on && CallSettings.quality() == VideoQuality.AudioOnly) CallSettings.quality @= VideoQuality.Auto
    set(TrackSource.Camera, on, done)
  }

  /** Share a screen (a window, a tab: the browser asks which, and the person may cancel, `MediaRefusal.ByPerson`), or
    * stop, as `setMicrophone`. Its sound is shared too where the browser offers it. */
  def setScreen(on: Boolean, done: Option[MediaRefusal] => Unit = _ => ()): Unit = set(TrackSource.Screen, on, done)

  /** Let the sound the browser held back play (`audioBlocked`): from a click. */
  def startAudio(): Unit = if (live) room.startAudio()

  private def set(source: TrackSource, on: Boolean, done: Option[MediaRefusal] => Unit): Unit = stateNow() match {
    case CallState.Ended(_) => done(if (on) Some(MediaRefusal.Unavailable) else None)
    case CallState.Idle | CallState.Connecting => wish(source, on, done)
    case _ => send(source, on, done)
  }

  private def wish(source: TrackSource, on: Boolean, done: Option[MediaRefusal] => Unit): Unit =
    wishes = wishes.filterNot(_._1 == source) :+ ((source, on, done))

  private def send(source: TrackSource, on: Boolean, done: Option[MediaRefusal] => Unit): Unit = {
    val kind = source match {
      case TrackSource.Microphone => Some(DeviceKind.Microphone)
      case TrackSource.Camera => Some(DeviceKind.Camera)
      case _ => None
    }
    room.send(source, on, kind.flatMap(MediaDevices.chosen), why => {
      if (on) kind.foreach(k => why match {
        case None => MediaDevices.granted(k)
        case Some(r) => MediaDevices.refused(k, r)
      })
      done(why)
    })
  }

  private def follow(choice: Var[Option[String]], kind: DeviceKind): Unit = {
    val o = choice.attach(id => if (live) room.device(kind, id))
    letGo = (() => choice.reactions -= o) :: letGo
  }

  /** This person's own microphone as sent, its loudness told to `level` until the function answered is called. */
  private[call] def meter(level: Double => Unit): () => Unit = room.meter(level)

  private[call] def show(track: CallTrack, into: CallVideo): Unit = if (live) room.show(track, into)
  private[call] def hide(track: CallTrack, into: CallVideo): Unit = room.hide(track, into)

  private[call] def stateIs(next: CallState): Unit = stateNow() match {
    case CallState.Ended(_) => ()
    case _ =>
      next match {
        case CallState.Ended(_) =>
          letGo.foreach(f => f())
          letGo = Nil
          val left = wishes
          wishes = Nil
          left.foreach(w => w._3(if (w._2) Some(MediaRefusal.Unavailable) else None))
          remoteNow @= Vector.empty
          localNow @= None
          sendingNow @= Set.empty
          blockedNow @= false
          encryptedNow @= false
          keys.foreach(_.detach())
          stateNow @= next
        case CallState.Connected =>
          stateNow @= next
          val asked = wishes
          wishes = Nil
          asked.foreach(w => send(w._1, w._2, w._3))
        case _ => stateNow @= next
      }
  }

  private[call] def peopleAre(local: Option[CallParticipant], remote: Vector[CallParticipant]): Unit =
    if (!stateNow().isInstanceOf[CallState.Ended]) {
      if (local != localNow()) localNow @= local
      if (remote != remoteNow()) remoteNow @= remote
    }

  private[call] def sendingIs(source: TrackSource, on: Boolean): Unit =
    if (!stateNow().isInstanceOf[CallState.Ended]) {
      val next = if (on) sendingNow() + source else sendingNow() - source
      if (next != sendingNow()) sendingNow @= next
    }

  private[call] def blockedIs(blocked: Boolean): Unit = if (blocked != blockedNow()) blockedNow @= blocked

  private[call] def encryptedIs(on: Boolean): Unit =
    if (!stateNow().isInstanceOf[CallState.Ended] && keys.nonEmpty && on != encryptedNow()) encryptedNow @= on

  private[call] def decryptFailedIs(failure: DecryptFailure): Unit =
    if (!stateNow().isInstanceOf[CallState.Ended] && keys.nonEmpty) decryptFailed @= failure
}

package everyui.render

import everyui.call.*
import fabric.{Json, Null, bool, num, obj, str}

/** One call on Qt (QtCallEngine): a LiveKit `Room` in the call's page (call.js's `Room`, the web's LiveKitRoom
  * there), driven by id. What the page says of it (where it stands, who is there and what they send, the sound held
  * back) is told to the call's feed as it comes; each picture is drawn in its `CallVideo`'s box by a page of the
  * call's own there (`QtCalls.tile`). Remote sound plays in the call's page, through the speaker chosen. The adaptive
  * stream is the page's own: a remote picture is received only while a box draws it, at the size the largest draws it.
  * Encrypted end to end (`encrypt`), the page's room is made with LiveKit's own encryption as the web's is, its keys
  * handed to the page over the local bridge alone (`everyuiCall.go`, run in the page: never through a server, never
  * logged). */
class QtCallRoom(feed: CallFeed) extends CallRoom {
  /** Its id in the call's page. */
  val id: String = QtCalls.next()
  private var left = false
  private var meters = Set.empty[String]

  QtCalls.listen(id, said => if (!left) heard(said))

  def connect(url: String, token: String, devices: Map[DeviceKind, String]): Unit = if (!left) {
    if (!QtCalls.supported()) feed.state(CallState.Ended(CallEnd.Unavailable))
    else QtCalls.go("roomConnect", "id" -> str(id), "url" -> str(url), "token" -> str(token),
      "devices" -> obj(devices.toSeq.map { case (k, d) => QtCallPreview.name(k) -> (str(d): Json) }*))
  }

  override def take(media: PreviewMedia): Unit = media match {
    case mine: QtCallPreview if !left =>
      mine.handOver()
      QtCalls.go("roomTake", "id" -> str(id), "preview" -> str(mine.id))
    case other => other.stop()
  }

  /** Encrypt the call end to end, as `keys` says: told to the page before it connects. */
  override def encrypt(keys: CallKeys): Unit = if (!left) QtCalls.go("roomEncrypt", "id" -> str(id),
    "perParticipant" -> bool(keys.perParticipant), "ratchetWindow" -> num(keys.ratchetWindow),
    "failureTolerance" -> num(keys.failureTolerance), "keyringSize" -> num(keys.keyringSize))

  /** `key` at `index` handed to the page (in base64, in the script run there: the bridge is local), which imports it
    * as LiveKit's key material and zeroes its bytes. */
  override def setKey(participant: Option[String], index: Int, key: Array[Byte]): Unit = if (!left)
    QtCalls.go("roomKey", "id" -> str(id), "participant" -> QtCalls.optional(participant), "index" -> num(index),
      "key" -> str(java.util.Base64.getEncoder.encodeToString(key)))

  override def ratchet(participant: Option[String], index: Option[Int]): Unit = if (!left)
    QtCalls.go("roomRatchet", "id" -> str(id), "participant" -> QtCalls.optional(participant),
      "index" -> index.fold[Json](Null)(i => num(i)))

  override def choose(choices: CallChoices): Unit =
    if (!left) QtCalls.go("roomChoose", "id" -> str(id), "choices" -> QtCalls.choices(choices))

  override def meter(level: Double => Unit): () => Unit = if (left) () => () else {
    val meter = QtCalls.next()
    meters += meter
    QtCalls.listen(meter, said => said.get("level").foreach(l => level(l.asDouble)))
    QtCalls.go("roomMeter", "id" -> str(id), "meter" -> str(meter))
    () => if (meters.contains(meter)) {
      meters -= meter
      QtCalls.forget(meter)
      QtCalls.go("roomUnmeter", "id" -> str(id), "meter" -> str(meter))
    }
  }

  def leave(): Unit = if (!left) {
    left = true
    QtCalls.forget(id)
    meters.foreach(QtCalls.forget)
    meters = Set.empty
    QtCalls.go("roomLeave", "id" -> str(id))
  }

  def send(source: TrackSource, on: Boolean, device: Option[String], done: Option[MediaRefusal] => Unit): Unit =
    if (left) done(if (on) Some(MediaRefusal.Unavailable) else None)
    else if (source == TrackSource.ScreenAudio) done(Some(MediaRefusal.Failed("a screen's sound is shared with the screen")))
    else {
      val req = QtCalls.next()
      if (source == TrackSource.Screen) QtCalls.shareCancelled = false
      QtCalls.listen(req, answer => {
        QtCalls.forget(req)
        val why = QtCalls.refusalFor(answer, source match {
          case TrackSource.Microphone => Set[DeviceKind](DeviceKind.Microphone)
          case TrackSource.Camera => Set[DeviceKind](DeviceKind.Camera)
          case _ => Set.empty[DeviceKind]
        }).filter(_ => on)
        // a screen the person chose not to share, whatever the engine calls it
        done(if (source == TrackSource.Screen && QtCalls.shareCancelled) why.map(_ => MediaRefusal.ByPerson) else why)
      })
      QtCalls.go("roomSend", "id" -> str(id), "req" -> str(req), "source" -> str(QtCallRoom.name(source)),
        "on" -> bool(on), "device" -> QtCalls.optional(device))
    }

  def device(kind: DeviceKind, id: Option[String]): Unit = if (!left)
    QtCalls.go("roomDevice", "id" -> str(this.id), "kind" -> str(QtCallPreview.name(kind)), "device" -> QtCalls.optional(id))

  def audible(on: Boolean): Unit = if (!left) QtCalls.go("roomAudible", "id" -> str(id), "on" -> bool(on))

  def startAudio(): Unit = if (!left) QtCalls.go("roomStartAudio", "id" -> str(id))

  def show(track: CallTrack, into: CallVideo): Unit = if (!left)
    QtCalls.go("roomShow", "id" -> str(id), "sid" -> str(track.id), "tile" -> str(QtCalls.tile(into.node)),
      "cover" -> bool(into.cover()), "mirror" -> bool(into.mirror()))

  def hide(track: CallTrack, into: CallVideo): Unit = if (!left)
    QtCalls.go("roomHide", "id" -> str(id), "sid" -> str(track.id), "tile" -> str(into.node.sg.toString))

  private def heard(said: Json): Unit = {
    said.get("state").map(_.asString).foreach {
      case "connected" => feed.state(CallState.Connected)
      case "reconnecting" => feed.state(CallState.Reconnecting)
      case _ => ()
    }
    said.get("people").foreach { people =>
      val local = people.get("local").filterNot(_.isNull).map(p => QtCallRoom.person(p, true))
      val remote = people.get("remote").map(_.asVector).getOrElse(Vector.empty).map(p => QtCallRoom.person(p, false))
      feed.people(local, remote)
    }
    said.get("sending").foreach { s =>
      feed.sending(TrackSource.Microphone, s.get("microphone").exists(_.asBoolean))
      feed.sending(TrackSource.Camera, s.get("camera").exists(_.asBoolean))
      feed.sending(TrackSource.Screen, s.get("screen").exists(_.asBoolean))
    }
    said.get("blocked").foreach(b => feed.audioBlocked(b.asBoolean))
    said.get("encrypted").foreach(b => feed.encrypted(b.asBoolean))
    said.get("decryptFailed").foreach { d =>
      val message = QtCalls.text(d, "message")
      feed.decryptFailed(DecryptFailure(Option(QtCalls.text(d, "participant")).filter(_.nonEmpty),
        DecryptFailure.reasonOf(message), message))
    }
    said.get("notEncrypted").foreach(w => end(CallEnd.NotEncrypted(w.asString)))
    said.get("ended").foreach(r => end(LiveKitEnds.ended(r.asInt)))
    said.get("failed").foreach(e => end(LiveKitEnds.failed(QtCalls.text(e, "name"), QtCalls.text(e, "message"),
      e.get("reason").map(_.asInt).getOrElse(-1))))
    if (said.get("unavailable").nonEmpty) end(CallEnd.Unavailable)
  }

  private def end(why: CallEnd): Unit = {
    left = true
    QtCalls.forget(id)
    feed.state(CallState.Ended(why))
  }
}

object QtCallRoom {
  /** A source as the page names it. */
  def name(source: TrackSource): String = source match {
    case TrackSource.Microphone => "microphone"
    case TrackSource.Camera => "camera"
    case _ => "screen"
  }

  /** A LiveKit participant as the page tells of them, as the call shows them. */
  def person(p: Json, local: Boolean): CallParticipant = {
    val identity = QtCalls.text(p, "identity")
    def track(name: String, as: TrackSource): Option[CallTrack] =
      Option(QtCalls.text(p, name)).filter(_.nonEmpty).map(sid => CallTrack(sid, as, identity))
    CallParticipant(identity, QtCalls.text(p, "name"), local, p.get("speaking").exists(_.asBoolean),
      p.get("level").map(_.asDouble).getOrElse(0.0), p.get("microphone").exists(_.asBoolean),
      track("camera", TrackSource.Camera), track("screen", TrackSource.Screen),
      LiveKitEnds.quality(QtCalls.text(p, "quality")), p.get("encrypted").exists(_.asBoolean))
  }
}

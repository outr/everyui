package everyui.render

import everyui.call.*
import fabric.{bool, obj, str}

/** A call preview's camera and microphone on Qt (QtCallEngine's `preview`): LiveKit's own local tracks, made in the
  * call's page (call.js's `Preview`, the web's LiveKitPreview there), so that the room the call joins publishes those
  * very tracks (`QtCallRoom.take`). The camera is drawn in each preview's picture by a page of the call's own in its
  * box (`QtCalls.tile`); the microphone's level and a device lost are told as the page says them. */
class QtCallPreview(feed: PreviewFeed) extends PreviewMedia {
  /** Its id in the call's page. */
  val id: String = QtCalls.next()
  private var stopped = false
  // what waits for each kind's opening, and is answered as the page says how it went
  private var answering: Map[DeviceKind, (DeviceKind, Option[MediaRefusal]) => Unit] = Map.empty
  private var views: Set[CameraPreview] = Set.empty

  QtCalls.listen(id, said => if (!stopped) {
    said.get("level").foreach(l => feed.level(l.asDouble))
    said.get("opened").map(k => QtCallPreview.kind(k.asString)).foreach { k =>
      feed.opened(k, QtCalls.text(said, "device"), QtCalls.text(said, "label"))
      answer(k, None)
    }
    said.get("failed").map(k => QtCallPreview.kind(k.asString)).foreach(k =>
      answer(k, QtCalls.refusalFor(said, Set(k)).orElse(Some(MediaRefusal.Failed("")))))
    said.get("lost").map(k => QtCallPreview.kind(k.asString)).foreach(k => feed.lost(k, MediaRefusal.NoDevice))
    if (said.get("unavailable").nonEmpty) {
      val waiting = answering
      answering = Map.empty
      waiting.foreach { case (k, done) => done(k, Some(MediaRefusal.Unavailable)) }
    }
  })

  def open(wanted: Map[DeviceKind, Option[String]], done: (DeviceKind, Option[MediaRefusal]) => Unit): Unit =
    if (!stopped) {
      val asking = wanted.filter { case (k, _) => k != DeviceKind.Speaker }
      if (asking.nonEmpty) {
        asking.keys.foreach(k => answering += k -> done)
        QtCalls.go("previewOpen", "id" -> str(id), "wanted" -> obj(asking.toSeq.map { case (k, device) =>
          QtCallPreview.name(k) -> QtCalls.optional(device) }*))
      }
    }

  def close(kind: DeviceKind): Unit = {
    answering -= kind
    QtCalls.go("previewClose", "id" -> str(id), "kind" -> str(QtCallPreview.name(kind)))
  }

  override def choose(choices: CallChoices): Unit =
    if (!stopped) QtCalls.go("previewChoose", "id" -> str(id), "choices" -> QtCalls.choices(choices))

  def show(into: CameraPreview): Unit = if (!stopped) {
    views += into
    QtCalls.go("previewShow", "id" -> str(id), "tile" -> str(QtCalls.tile(into.picture.node)),
      "cover" -> bool(into.cover()), "mirror" -> bool(into.mirror()))
  }

  def hide(into: CameraPreview): Unit = if (views.contains(into)) {
    views -= into
    QtCalls.go("previewHide", "id" -> str(id), "tile" -> str(into.picture.node.sg.toString))
  }

  def stop(): Unit = if (!stopped) {
    stopped = true
    answering = Map.empty
    views = Set.empty
    QtCalls.forget(id)
    QtCalls.go("previewStop", "id" -> str(id))
  }

  /** Handed to a room (`QtCallRoom.take`): what it no longer previews, the page's room sending its tracks and stopping
    * them as it is left. */
  private[render] def handOver(): Unit = {
    stopped = true
    answering = Map.empty
    QtCalls.forget(id)
  }

  private def answer(kind: DeviceKind, why: Option[MediaRefusal]): Unit = answering.get(kind).foreach { done =>
    answering -= kind
    done(kind, why)
  }
}

object QtCallPreview {
  /** A kind of device as the page names it. */
  def name(kind: DeviceKind): String = kind match {
    case DeviceKind.Camera => "camera"
    case DeviceKind.Microphone => "microphone"
    case DeviceKind.Speaker => "speaker"
  }

  def kind(name: String): DeviceKind = name match {
    case "camera" => DeviceKind.Camera
    case "speaker" => DeviceKind.Speaker
    case _ => DeviceKind.Microphone
  }
}

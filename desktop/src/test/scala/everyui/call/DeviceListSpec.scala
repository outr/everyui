package everyui.call

import everyui.FxSpec

/** The devices `MediaDevices` lists, with those a preview's live tracks opened: a platform that lists none of a kind (a
  * browser asked before it was let: Chromium lists them without ids, which are left out) lists the one opened, a label
  * it lacks is given by the track, and one taken out is listed no more. Voidcraft's pre-join step said "none found"
  * beside the camera's live picture on Qt, the list having been read only before the page was let the devices. */
class DeviceListSpec extends FxSpec {
  private val cam = MediaDevice("cam-1", "Fake camera", DeviceKind.Camera)
  private val mic = MediaDevice("mic-1", "Fake microphone", DeviceKind.Microphone)

  // an engine whose preview opens what it is asked for at once, each track giving the device it opened
  private class OpeningMedia(feed: PreviewFeed, devices: Map[DeviceKind, MediaDevice]) extends PreviewMedia {
    def open(wanted: Map[DeviceKind, Option[String]], done: (DeviceKind, Option[MediaRefusal]) => Unit): Unit =
      wanted.keys.foreach { k =>
        devices.get(k).foreach(d => feed.opened(k, d.id, d.label))
        done(k, None)
      }
    def close(kind: DeviceKind): Unit = ()
    def show(into: CameraPreview): Unit = ()
    def hide(into: CameraPreview): Unit = ()
    def stop(): Unit = ()
    def lose(kind: DeviceKind): Unit = feed.lost(kind, MediaRefusal.NoDevice)
  }

  private class OpeningEngine(devices: Map[DeviceKind, MediaDevice]) extends CallEngine {
    var media: Option[OpeningMedia] = None
    def name: String = "opening"
    def supported: Boolean = true
    def room(feed: CallFeed): CallRoom = CallEngine.Unavailable.room(feed)
    override def preview(feed: PreviewFeed): PreviewMedia = {
      val m = new OpeningMedia(feed, devices)
      media = Some(m)
      m
    }
  }

  "The devices listed" should {
    "be the platform's alone where no track has opened one" in {
      MediaDevices.merged(Vector(cam, mic), Map.empty) shouldBe Vector(cam, mic)
    }
    "list the device a track opened where the platform lists none of its kind" in {
      MediaDevices.merged(Vector.empty, Map(DeviceKind.Camera -> cam)) shouldBe Vector(cam)
      MediaDevices.merged(Vector(mic), Map(DeviceKind.Camera -> cam.copy(index = 3))) shouldBe Vector(mic, cam)
    }
    "keep the platform's own where it lists the kind, giving a label it lacks from the track" in {
      val other = MediaDevice("cam-2", "Other camera", DeviceKind.Camera)
      MediaDevices.merged(Vector(other), Map(DeviceKind.Camera -> cam)) shouldBe Vector(other)
      MediaDevices.merged(Vector(cam.copy(label = "")), Map(DeviceKind.Camera -> cam)) shouldBe Vector(cam)
    }
    "name the devices a preview's live tracks opened, and drop one taken out" in fx {
      // (on the desktop the platform lists none: what is listed is what the preview opened)
      MediaDevices.cameras() shouldBe Vector.empty
      val engine = new OpeningEngine(Map(DeviceKind.Camera -> cam, DeviceKind.Microphone -> mic))
      val preview = new CallPreview(engine)
      try {
        preview.cameraState() shouldBe PreviewState.Live
        preview.micState() shouldBe PreviewState.Live
        MediaDevices.cameras().map(_.shown) shouldBe Vector("Fake camera")
        MediaDevices.microphones().map(_.shown) shouldBe Vector("Fake microphone")
        engine.media.foreach(_.lose(DeviceKind.Camera))
        preview.cameraState() shouldBe PreviewState.NoDevice
        MediaDevices.cameras() shouldBe Vector.empty
      } finally {
        engine.media.foreach(_.lose(DeviceKind.Microphone))
        preview.dispose()
      }
      MediaDevices.microphones() shouldBe Vector.empty
    }
    "list nothing for a track that gives no id" in fx {
      val engine = new OpeningEngine(Map(DeviceKind.Camera -> cam.copy(id = "")))
      val preview = new CallPreview(engine)
      try {
        preview.cameraState() shouldBe PreviewState.Live
        MediaDevices.cameras() shouldBe Vector.empty
      } finally preview.dispose()
    }
  }
}

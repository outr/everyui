package everyui.callpage

import everyui.call.*
import everyui.render.Platform
import everyui.ui

/** The page webcheck's CallDevicesCheck and DialogReturnCheck drive: a call's pre-join step with its camera and
  * microphone previewed (a `CallPreview` and its `CameraPreview`), naming them as Voidcraft's does: the one chosen,
  * else the first listed (`MediaDevices`), else none. Logs `call names camera=<name> microphone=<name>` as they
  * change, and `preview camera <state>` and `preview mic <state>`. `?case=dialog` is EveryUI's ask for them as Qt
  * puts it up instead (`DialogPage`, for DialogReturnCheck), and `?case=scale` a `ScaleControl` (`ScalePage`, for
  * ScaleClickCheck), `?case=picture` a picture to drag (`PicturePage`, for
  * PictureDragCheck, 0.1.147), `?case=e2ee` a call encrypted end to end (`E2eePage`, for CallEncryptionCheck, 0.1.99), and
  * `?case=links` a transcript with a link (`LinksPage`, for LinkMenuCheck, 0.1.100), and
  * `?case=passage` one with passages highlighted (`PassagePage`, for PassageCheck, 0.1.107), and
  * `?case=wheel` a time picker in a page or a dialog that scrolls (`WheelPage`, for TimeWheelCheck, 0.1.108), and
  * `?case=frames` two pages in WebViews beside a field (`FramesPage`, for FrameFocusCheck, 0.1.126). */
object CallPage {
  def main(args: Array[String]): Unit =
    if (Platform.launchArg("case") == "dialog") DialogPage.run()
    else if (Platform.launchArg("case") == "scale") ScalePage.run()
    else if (Platform.launchArg("case") == "picture") PicturePage.run()
    else if (Platform.launchArg("case") == "e2ee") E2eePage.run()
    else if (Platform.launchArg("case") == "links") LinksPage.run()
    else if (Platform.launchArg("case") == "passage") PassagePage.run()
    else if (Platform.launchArg("case") == "wheel") WheelPage.run()
    else if (Platform.launchArg("case") == "frames") FramesPage.run()
    else devices()

  private def devices(): Unit = {
    val names = reactify.Val("camera=" + named(MediaDevices.cameras(), MediaDevices.camera()) +
      " microphone=" + named(MediaDevices.microphones(), MediaDevices.microphone()))
    Platform.log("call names " + names())
    names.attach(n => Platform.log("call names " + n))
    val preview = new CallPreview
    preview.cameraState.attach(s => Platform.log("preview camera " + s))
    preview.micState.attach(s => Platform.log("preview mic " + s))
    val picture = new CameraPreview(preview)
    picture.position.left @= 20.0
    picture.position.top @= 20.0
    picture.size.width @= 420.0
    picture.size.height @= 236.0
    ui.children += picture
    Platform.log("call page ready")
  }

  /** The device of `listed` chosen (`id`), else the first, by the name it shows; "none" where none is listed. */
  def named(listed: Vector[MediaDevice], id: Option[String]): String =
    id.flatMap(i => listed.find(_.id == i)).orElse(listed.headOption).map(_.shown).getOrElse("none")
}

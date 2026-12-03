package everyui.render

import everyui.Permission
import everyui.call.{CallEngine, DeviceKind, MediaDevice, MediaRefusal}

/** Calls (`everyui.call`) and the devices they use. With everyui-qt-web, LiveKit's client in a page of Qt WebEngine's,
  * never shown (`CallHost`: everyui.render.QtCalls, DESIGN.md "Calls on Qt"), as the web has them; without it no devices
  * are listed, the access is refused as unavailable, and a call ends as it connects (`CallEngine.Unavailable`). */
object CallAccess {
  private lazy val host: Option[CallHost] = WebGuest.calls.filter(_.supported())

  def engine: CallEngine = host.fold[CallEngine](CallEngine.Unavailable)(_.engine)

  def supported(): Boolean = host.nonEmpty

  def speakersChosen(): Boolean = host.exists(_.speakersChosen())

  def devices(found: Vector[MediaDevice] => Unit): Unit = host.fold(found(Vector.empty))(_.devices(found))

  def watch(changed: () => Unit, permission: (DeviceKind, Permission) => Unit): Unit =
    host.foreach(_.watch(changed, permission))

  def ask(microphone: Boolean, camera: Boolean, mic: Option[String], cam: Option[String],
          done: Option[MediaRefusal] => Unit): Unit = host match {
    case Some(h) => h.ask(microphone, camera, mic, cam, done)
    case None => done(Some(MediaRefusal.Unavailable))
  }

  def meter(device: Option[String], opened: () => Unit, level: Double => Unit,
            refused: MediaRefusal => Unit): () => Unit = host match {
    case Some(h) => h.meter(device, opened, level, refused)
    case None =>
      refused(MediaRefusal.Unavailable)
      () => ()
  }

  def testSound(speaker: Option[String]): () => Unit = host.fold(() => ())(_.testSound(speaker))
}

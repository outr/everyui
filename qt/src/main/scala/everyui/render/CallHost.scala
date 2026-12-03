package everyui.render

import everyui.Permission
import everyui.call.{CallEngine, DeviceKind, MediaDevice, MediaRefusal}

/** Calls where the build has them: LiveKit's client in a page of Qt WebEngine's (`QtCalls`, in the optional
  * everyui-qt-web, found with the web guests, `WebGuests.calls`). What `CallAccess` asks of it, as the web's has it. */
trait CallHost {
  def engine: CallEngine
  def supported(): Boolean
  def speakersChosen(): Boolean
  def devices(found: Vector[MediaDevice] => Unit): Unit
  def watch(changed: () => Unit, permission: (DeviceKind, Permission) => Unit): Unit
  def ask(microphone: Boolean, camera: Boolean, mic: Option[String], cam: Option[String],
          done: Option[MediaRefusal] => Unit): Unit
  def meter(device: Option[String], opened: () => Unit, level: Double => Unit, refused: MediaRefusal => Unit): () => Unit
  def testSound(speaker: Option[String]): () => Unit
}

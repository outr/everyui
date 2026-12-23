package everyui.render

import everyui.Permission
import everyui.push.{PushAnswer, PushChannel, PushMessage}

/** Push notifications (`everyui.push.Push`). An Apple TV shows an app's notifications as a badge at most, never as
  * something to read or tap, so there are none here: `supported` is false, the permission is refused, and a
  * subscription answers at once as unsupported. */
object PushAccess {
  def supported(): Boolean = false

  def listen(): Unit = ()

  def permission(done: Permission => Unit): Unit = done(Permission.Refused)

  def permit(done: Boolean => Unit): Unit = done(false)

  def subscribe(key: String, done: PushAnswer => Unit): Unit = done(PushAnswer.PushUnsupported)

  def unsubscribe(done: () => Unit): Unit = done()

  def close(tag: String): Unit = ()

  def closeAll(): Unit = ()

  /** Nothing is shown, so there is nothing of the person who signed out to take away (`Push.signedOut`). */
  def signedOut(done: () => Unit): Unit = done()

  def declare(channels: List[PushChannel]): Unit = ()

  def channelSettings(id: String, done: Boolean => Unit): Unit = done(false)

  def deliver(data: Map[String, String]): Unit = ()

  /** No push comes here, so there is no mark to hold one to (`Push.onlyFor`). */
  def onlyFor(mark: String, done: Boolean => Unit): Unit = done(true)

  /** No push notifications to show one as (`Push.show`): answered at once, nothing shown. */
  def show(message: PushMessage, done: () => Unit): Unit = done()
}

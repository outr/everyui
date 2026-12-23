package everyui.render

import everyui.Permission
import everyui.push.{PushAnswer, PushChannel, PushMessage}

/** Push notifications (`everyui.push.Push`). A desktop app has no push service to be woken by, and what it hears
  * while it runs comes over its own connection to its server; so there is no push here: `supported` is false, the
  * permission is refused, and a subscription answers at once as unsupported, as a desktop browser has none with the
  * app closed either. The app's own notices (`Platform.showNotice`) are shown while it runs, and `close` takes one away. */
object PushAccess {
  def supported(): Boolean = false

  def listen(): Unit = ()

  def permission(done: Permission => Unit): Unit = done(Permission.Refused)

  def permit(done: Boolean => Unit): Unit = done(false)

  def subscribe(key: String, done: PushAnswer => Unit): Unit = done(PushAnswer.PushUnsupported)

  def unsubscribe(done: () => Unit): Unit = done()

  /** The app's own notice with `tag` (`Platform.showNotice`) taken away: on Linux, by the notification server. */
  def close(tag: String): Unit = Platform.notices.close(tag)

  /** Every notice this run of the app shows taken away. */
  def closeAll(): Unit = Platform.notices.closeAll()

  /** The notices are all there is of the person who signed out (`Push.signedOut`). */
  def signedOut(done: () => Unit): Unit = {
    closeAll()
    done()
  }

  def declare(channels: List[PushChannel]): Unit = ()

  def channelSettings(id: String, done: Boolean => Unit): Unit = done(false)

  def deliver(data: Map[String, String]): Unit = ()

  /** No push comes here, so there is no mark to hold one to (`Push.onlyFor`). */
  def onlyFor(mark: String, done: Boolean => Unit): Unit = done(true)

  /** No push notifications to show one as (`Push.show`): answered at once, nothing shown. */
  def show(message: PushMessage, done: () => Unit): Unit = done()
}

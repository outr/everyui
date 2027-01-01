package everyui.push

import everyui.Permission
import everyui.app.screen.ScreenManager
import everyui.async.Task
import everyui.background.Background
import everyui.render.{Platform, PushAccess}
import reactify.*

/** Push notifications: the person's permission, a subscription (or token) for the server to push to, and what arrives.
  * A notification that arrives while the app is open is the app's (`received`), to show its own way, and the system
  * shows nothing; one that arrives while it is not is shown by the system, and a tap on it opens the app at the
  * message's path (`opened`, then `ScreenManager.go`).
  *
  * The web subscribes with the Push API through the service worker `WebApp.write` installs (sw.js), with the app's
  * VAPID public key; Android asks Firebase Cloud Messaging for a token, with the app's Firebase configuration
  * (CONSUMING.md). An iPhone and an iPad ask Apple's push service for one; there iOS shows a push itself, and what differs
  * from Android is in CONSUMING.md ("On an iPhone and an iPad"). The desktop, a Roku and an Apple TV have no push
  * (`supported` false).
  *
  * {{{
  *   Push.received.attach(m => Toast.show(m.title + ": " + m.body))
  *   Push.tokens.attach(server.registerPush)
  *   Push.subscribe(vapidPublicKey).map {
  *     case PushAnswer.Subscribed(token) => server.registerPush(token)
  *     case other => scribe.info(other.toString)
  *   }.start()
  * }}} */
object Push {
  /** A notification that arrived while the app was open: the system showed nothing, so the app shows it. */
  val received: Channel[PushMessage] = Channel[PushMessage]

  /** A data push (`PushMessage.isData`: neither title nor body, or `"dataOnly": "true"`) that arrived while the app
    * was in front, its keys as sent (`PushMessage.dataOf`): the system shows nothing, and the app does what it asks (a
    * sync). One that arrives while the app is not in front goes to its `BackgroundApp.onPush` instead, on Android
    * (once either way); where there is none, here. The web hands it to an open window of the app, in sight or not. */
  val data: Channel[Map[String, String]] = Channel[Map[String, String]]

  /** A notification the person tapped while the app was running, before the app goes to its path (if it has one).
    * One tapped while the app was closed opens the app at its path instead, which the app's screens answer as a link. */
  val opened: Channel[PushMessage] = Channel[PushMessage]

  /** A button on a notification chosen (`PushButton`): its id and the push. One that opens the app is heard here
    * before the app goes to its path, with the app running or as it starts. One that runs in the background is heard
    * here while the app's screens run, and by the app's `BackgroundApp.onPushAction` while they do not (on
    * Android; a browser opens the app for it where no window of it is open): once either way. A reply typed into one
    * (`PushButton.input`) goes to `BackgroundApp.onPushReply` on Android, app open or closed, and is heard here on
    * the web, with its words in `PushAction.text` where the browser took any. One of either kind that requires an unlock
    * (`PushButton.requiresUnlock`) opens the app before Android 12, and is heard here as one that opens it is. A copy
    * button (`PushButton.copyText`) is heard neither here nor by `onPushAction` unless it is a background button too.
    * On an iPhone or an iPad one that runs in the background is heard here only while the app is in front: with the app
    * open behind another it is `onPushAction`'s, as iOS lets the app run only until its handler has answered. */
  val acted: Channel[PushAction] = Channel[PushAction]

  /** A new token for the server, where the platform replaced the one it had (a refreshed FCM token, a Web Push
    * subscription the browser renewed). Send it as a `Subscribed` token is sent. */
  val tokens: Channel[PushToken] = Channel[PushToken]

  /** Whether this platform has push notifications for the app. */
  def supported: Boolean = PushAccess.supported()

  /** Whether the person lets the app show notifications. */
  def permission: Task[Permission] = Task.async[Permission](done => PushAccess.permission(done))

  /** Ask for it (the platform's own prompt, where there is one), and whether it was given. The web asks only from a
    * click; best asked once the person knows what the notifications are for. */
  def permit(): Task[Boolean] = Task.async[Boolean](done => PushAccess.permit(done))

  /** A subscription for the server: asks for the permission first where it is not given. `key` is the app's VAPID
    * public key (base64url), which the web subscribes with; Android's token comes from the app's Firebase project
    * instead. Subscribing again answers the same subscription while it lasts, so an app sends it on every start. */
  def subscribe(key: String): Task[PushAnswer] = Task.async[PushAnswer](done => PushAccess.subscribe(key, done))

  /** No more pushes to this app: the subscription (or token) let go. */
  def unsubscribe(): Task[Unit] = Task.async[Unit](done => PushAccess.unsubscribe(() => done(())))

  /** Who is signed in here, by a `mark` the server also puts in the pushes meant for them alone (`PushMessage.onlyFor`,
    * the push's "onlyFor"): from then on one that names another mark is dropped before anything of it is shown, stored,
    * fetched, decrypted or handed to the app, and one that names none is shown as ever. The mark is best new at each
    * sign-in and says nothing of the person (it is no secret, and is kept in the clear). It is kept on the device, so
    * it holds with the app closed and after a restart; one task run as the person signs in, and `onlyForNoOne` as they
    * sign out. True once it is on disk; false where it could not be written. Notifications already showing stay.
    * Where there are no pushes (`supported`), nothing is kept, and it is true. (0.1.107)
    *
    * {{{
    *   Push.onlyFor(session.pushMark).flatMap(_ => server.registerPush(token, session.pushMark)).start()
    *   // signing out: first the mark and what shows, then the rest
    *   Push.signedOut().flatMap(_ => signOut()).start()
    * }}} */
  def onlyFor(mark: String): Task[Boolean] = Task.async[Boolean](done => PushAccess.onlyFor(mark, done))

  /** Nobody is signed in here: the mark forgotten (`onlyFor`), so no push that names one is shown until another is
    * kept. True once that is on disk. (0.1.107) */
  def onlyForNoOne(): Task[Boolean] = onlyFor("")

  /** The person signed out here: nothing of theirs left in the system's hands for the next. In this order, the mark is
    * forgotten (`onlyForNoOne`), every notification closed as `closeAll` closes them, and on Android the shortcuts of
    * their conversations removed (names and faces, which the share sheet and the system's list of conversations show),
    * with the messages, faces and pictures kept for notifications, in memory and as files. A conversation the person
    * pinned on their home screen only they can remove: it is disabled, under the app's own name and icon. True once
    * all that is done and the mark is off the disk; false where it could not be written, all else done all the same.
    * With the app closed too (from a `BackgroundApp`'s handler). (0.1.108) */
  def signedOut(): Task[Boolean] = onlyForNoOne().flatMap(forgotten =>
    Task.async[Boolean](done => PushAccess.signedOut(() => done(forgotten))))

  /** The notifications the system shows on this device with `tag` (`PushMessage.tag`) taken away: the conversation
    * they are for read here. Nothing where there are none, or no push. */
  def close(tag: String): Unit = if (tag.nonEmpty) PushAccess.close(tag)

  /** Every notification of the app's own on this device taken away, a push's and a notice's alike (for the person
    * signing out, `signedOut` does this and the rest): Android's with the app closed too (from a `BackgroundApp`'s handler), conversations with their
    * messages forgotten and groups with their heads; a browser's of the app's origin; a desktop's shown by this run of
    * the app. What says that something runs stays: an ongoing notice (`Ongoing.clear` takes one away by its key), a
    * service's own and a player's. On Android one that came before and is still being made ready (its picture fetched)
    * is not shown after; one the device has yet to hear of shows when it comes. The app is not told of any
    * (`BackgroundApp.onNoticeDismissed` is for the person's own swipe). (0.1.108) */
  def closeAll(): Unit = PushAccess.closeAll()

  /** The app's channels made now where they are not yet (Android 8 and later), so the settings list them, for the
    * person to tune, before the first push of each kind: each at its importance, which Android keeps from then on (the
    * person's to change, never the app's); a channel already made has its name, description and group brought up to
    * date. Called as the app starts (or from its `BackgroundApp`), with every channel its server posts into. Nothing
    * where there are no channels: the web, the desktop, a Roku, an Apple TV, and Android before 8.
    *
    * {{{
    *   Push.channels(List(
    *     PushChannel("calls", "Calls", "talk", "Talk", NoticeImportance.High),
    *     PushChannel("messages", "Messages", "talk", "Talk"),
    *     PushChannel("digest", "Daily digest", importance = NoticeImportance.Low)))
    * }}} */
  def channels(list: List[PushChannel]): Unit = PushAccess.declare(list)

  /** The settings page of the channel `id` opened, for the person to give it its sound or importance (an app's
    * "Notification sound..."), and whether it was: answered as they come back to the app. Android 8 and later open the
    * channel's own page (the app's notifications where the channel is not made yet); before 8, the app's
    * notifications or, where the device lacks that page, the app's details. False where there are no such pages (the
    * web, the desktop, a Roku, an Apple TV), or no window to open one from. */
  def openChannelSettings(id: String): Task[Boolean] =
    Task.async[Boolean](done => PushAccess.channelSettings(id, done))

  /** A reply or a button that runs in the background, handled with a window of the app open by the code the web's
    * service worker runs for the app (`WebPushModule`, `ServiceWorkerPush`): the module sent the reply, so the page
    * is told only to show what became of it, never to send it again. Its `text` is the reply's words. Nothing hears
    * it elsewhere: on Android the app's `BackgroundApp` handles a reply with the app open as with it closed. (0.1.98) */
  val handled: Channel[PushAction] = Channel[PushAction]

  /** `message` shown as a push notification, as a push the server had sent with these words would be shown on this
    * device, from anywhere the app's code runs: the app's `BackgroundApp` (a decrypted message shown from expedited
    * work, `Work.once`, or from `onPushReply`), or its screens. The conversation's notice it names
    * (`PushMessage.conversation`) is stacked with that conversation's others, its buttons and a reply typed into it
    * reach `onPushAction` and `onPushReply` as a push's do, its faces are fetched (or decoded where given whole), and
    * the task answers once it is posted, so the platform holds the process until then. It is shown whether or not the
    * app is in front (an app in front usually shows a message its own way). On Android the push's channel and
    * look, as `PushService` posts one; on the web through the page's service worker (`WebApp.write`'s), which shows it
    * as it shows a push; nothing on the desktop, a Roku or an Apple TV, where `Platform.showNotice` is the app's own
    * notice. (0.1.98) */
  def show(message: PushMessage): Task[Unit] = Task.async[Unit](done => PushAccess.show(message, () => done(())))

  /** A data push arrived, its keys as sent: heard by `data` where the app's screens are in front (`front`) or no
    * `BackgroundApp` is made ready in the process, else by its `onPushNotice` (which runs `onPush` by default), whose
    * task the platform holds the process for. Answers what the app would have shown (`DataPushNotice`), `NoNotice` for
    * `data`. */
  private[everyui] def dataArrived(sent: Map[String, String], front: Boolean): Task[DataPushNotice] = {
    val keys = PushMessage.dataOf(sent)
    val said = "push: data push (" + keys.keys.toList.sorted.mkString(", ") + ") to "
    Background.app match {
      case Some(app) if !front =>
        Platform.log(said + "onPush")
        app.onPushNotice(keys)
      case _ =>
        Platform.log(said + "Push.data")
        data @= keys
        Task.pure(DataPushNotice.NoNotice)
    }
  }

  /** A notification tapped: `opened` hears it, then the running screens go to its path. */
  private[everyui] def tapped(message: PushMessage): Unit = {
    opened @= message
    message.path.foreach(p => ScreenManager.running.foreach(_.go(p)))
  }

  /** A button chosen: `acted` hears it, then, where it opens the app (or `opened` it, a background button that waited
    * for the unlock: `PushButton.opensToUnlock`) and `go`, the running screens go to its path. */
  private[everyui] def chose(action: PushAction, go: Boolean, opened: Boolean = false): Unit = {
    acted @= action
    if (go && (opened || !action.background)) action.path.foreach(p => ScreenManager.running.foreach(_.go(p)))
  }

  /** A push handled as if the platform's push service had delivered `data` (an FCM data message's keys): for the
    * example's demo and checks on a device with no push service. Nothing where the platform has no push. */
  private[everyui] def deliver(data: Map[String, String]): Unit = PushAccess.deliver(data)

  PushAccess.listen()
}

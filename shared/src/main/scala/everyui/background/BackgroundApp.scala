package everyui.background

import everyui.async.Task
import everyui.location.{GeofenceEvent, VisitEvent}
import everyui.push.{DataPushNotice, PushAction, ReplyOutcome}
import everyui.update.UpdateEvent

/** The app's code that runs with no screen: an object the platform loads by name where the app is not running (on
  * Android, the manifest's meta-data "everyui.background", which sbt-everyui writes from `everyuiBackground`), whose
  * handlers hear what the platform delivers in the background: scheduled work, an ongoing notice's actions, a push's
  * buttons and replies, a data push, the device started again or the app updated, a visit to a place. The app also
  * registers it as it starts (`Background.register`), which on the other platforms runs its scheduled work while the
  * app is open.
  *
  * On an iPhone or an iPad `main` registers it, at once and before anything it waits for: iOS starts the app in the
  * background, `main` with it, for a notification's button or reply, one cleared, or a push that asks for it, and holds it
  * 25 seconds for `onPushAction`, `onPushReply`, `onPush`, `onPushNotice`, `onNoticeAction`, `onNoticeReply` and
  * `onNoticeDismissed`. Nothing else runs there with the app closed but a visit's end (`onVisit`).
  *
  * A handler runs where there may be no window: it reads the settings, the secrets, the store and the network, and
  * never touches a component. It is started on the thread that draws, as the app's own tasks are, so heavy work goes
  * `Task.off`. The platform holds its process until the task answers or a deadline passes: about ten seconds for
  * an action, a data push or a restart (one that needs longer schedules `Work.once` and answers), and nine and a
  * half minutes for work.
  *
  * {{{
  *   object Background extends BackgroundApp {
  *     override def prepare(): Unit = Network.origin @= "https://example.com"
  *     override def onWork(key: String, data: Map[String, String]): Task[WorkResult] =
  *       if (key == "sync") Sync.run().map(ok => if (ok) WorkResult.Done else WorkResult.Retry)
  *       else Task.pure(WorkResult.Done)
  *     override def onRestart(reason: RestartReason): Task[Unit] = Task(Tracking.showNotice())
  *   }
  * }}} */
trait BackgroundApp {
  /** Made ready before any handler, once a process, where the app's `main` may not have run: the origin its server
    * is reached at, anything its handlers read. Nothing by default. */
  def prepare(): Unit = ()

  /** Scheduled work whose time has come (`Work.once`, `Work.every`): its key and the data it was scheduled with.
    * Done, Retry to run it again after its backoff, or Failed. Done by default. */
  def onWork(key: String, data: Map[String, String]): Task[WorkResult] = Task.pure(WorkResult.Done)

  /** A notice's action tapped (`NoticeTap.RunAction`), an ongoing one's or one of the app's own (its button, a row of its
    * view, or the notice itself), with the app left closed: the notice's key or tag, and the action's name and args. */
  def onNoticeAction(notice: String, action: String, args: Map[String, String]): Task[Unit] = Task.unit

  /** Words typed into a notice's button (`NoticeAction.input`), app open or closed: the notice's tag or key, its action's
    * name and args, and what was typed. Android spins on the notice until it is shown again or taken away, so the app
    * shows it again with what became of the reply (`Platform.showNotice` with its tag, `Ongoing.show` with its key), or
    * closes it (`Push.close`). Where it has done neither once the task answers, EveryUI does: a button that `stays`, or an
    * ongoing notice's, has the notice put back as it was, with no sound and the reply under it (not under a view the app
    * drew, which has no room for it), and any other has it taken away. One that does not answer in ten seconds, or
    * fails, has the notice put back so too. By default it goes to `onNoticeAction`, the words among its args as "text".
    * Android's. (0.1.110) */
  def onNoticeReply(notice: String, action: String, args: Map[String, String], text: String): Task[Unit] =
    onNoticeAction(notice, action, args + ("text" -> text))

  /** An ongoing notice swiped away, by its key: Android 14 and later let the person do so. The app may show it again,
    * or take the swipe as a wish to stop. A plain notice that asks for it (`Notice.tellsDismissal`, 0.1.108) is told
    * so too, by its tag, so an app with both gives them names of their own. */
  def onNoticeDismissed(notice: String): Task[Unit] = Task.unit

  /** A notification taken away because one more of its set was posted than may stand (`NoticeSet`): its tag (a push's
    * conversation, where it has no tag), and the set's name, for the app to count it in its gathered notice instead.
    * One with neither a tag nor a conversation is taken away and not told. Android's, app open or closed. (0.1.108) */
  def onNoticeFolded(notice: String, set: String): Task[Unit] = Task.unit

  /** A push notification's button that runs in the background (`PushButton.background`) chosen while the app's
    * screens do not run: a reminder ticked off, a request approved. While they run, `Push.acted` hears it instead. */
  def onPushAction(action: PushAction): Task[Unit] = Task.unit

  /** A reply typed into a push notification (`PushButton.input`), the words in `action.text`, app open or closed: a
    * reply goes on to the server in the background whatever the app shows, so it is heard here alone, never by
    * `Push.acted`. What becomes of the notification once it is handled: posted again with the reply under it
    * (`ReplyShown`), taken away (`ReplyClosed`), posted as another (`ReplyUpdated`), or posted again with the reply
    * marked as not sent (`ReplyFailed`, 0.1.98: an encrypted reply that could not be sealed or sent). By default it goes to
    * `onPushAction` and is shown with the reply; one that has not answered in ten seconds is shown so too. */
  def onPushReply(action: PushAction): Task[ReplyOutcome] = onPushAction(action).map(_ => ReplyOutcome.ReplyShown)

  /** A data push (`PushMessage.isData`: no title and no body, or `"dataOnly": "true"`) that arrived while the app was
    * not in front, its keys as sent ("sync" -> "mail"): nothing is shown, and the app does what it asks, a sync of
    * what changed. While the app is in front, `Push.data` hears it instead. On Android it runs in a process started
    * for it where the app was closed, held about ten seconds (Firebase's window for a message); a longer job schedules
    * expedited work (`Work.once(key, expedited = true)`, which has minutes) and answers. The web, which runs no app
    * code with no window open, never calls it. */
  def onPush(data: Map[String, String]): Task[Unit] = Task.unit

  /** A data push the app may show in its own words, as `onPush` hears it (with the app not in front, on Android with
    * it closed): an end-to-end encrypted message fetched or decrypted here and answered as the notice to show
    * (`DataPushNotice.NoticeOf`: "Ann", "Lunch on Friday?", as a conversation's, with Reply and Mark read), nothing
    * (`NoNotice`), or the push's stand-in (`StandInNotice`: it could not be decrypted). The notice is shown as a push
    * the server had sent with those words would be (`PushAccess`: its conversation stacked, its pictures fetched or
    * given whole), so a reply typed into it reaches `onPushReply` and a background button `onPushAction`, the notice's
    * own `data` with them. It has the ten seconds `onPush` has; answer within about five, so its faces have time to be
    * fetched, else hand the work to expedited work and show it from there (`Push.show`). One that does not answer in
    * time shows the push's stand-in where the push asks for one (`"noticeStandIn": "true"`), else nothing. By default
    * it runs `onPush` and shows nothing, as before 0.1.98. (0.1.98) */
  def onPushNotice(data: Map[String, String]): Task[DataPushNotice] = onPush(data).map(_ => DataPushNotice.NoNotice)

  /** The device started again, or the app was updated: what the platform forgot then (an ongoing notice) is put back
    * here. Scheduled work is kept through both and needs nothing. It may be heard with no restart (Android 15 tells
    * an app that leaves its stopped state that the device started), so what it does is safe to do twice. */
  def onRestart(reason: RestartReason): Task[Unit] = Task.unit

  /** A visit to a place begun or ended (`everyui.location.Visits`), app open or closed: on Android as the position that
    * makes it is heard (in the visits' work, or a fix another app asked for), held as that is; on an iPhone as the
    * system wakes the app for it. Nothing by default. */
  def onVisit(event: VisitEvent): Task[Unit] = Task.unit

  /** The person arrived at a place the app named, or left it (`everyui.location.Geofences`), app open or closed: held
    * as a visit is. Android's. Nothing by default. (0.1.119) */
  def onGeofence(event: GeofenceEvent): Task[Unit] = Task.unit

  /** What becomes of an update of the app itself (`everyui.update.SelfUpdate`), app open or closed: it is ready and waits
    * for the app not to be in use, the person must be asked with the app in front (post a notice whose tap opens the app
    * and calls `SelfUpdate.install`), the app was updated (heard by the new version, before `onRestart`), or it was
    * refused. Android's, where the build turns it on (`everyuiSelfUpdate`). Nothing by default. (0.1.112) */
  def onUpdate(event: UpdateEvent): Task[Unit] = Task.unit

  /** Whether an update of the app itself must wait though nobody sees the app: something is under way that being ended
    * would break. Asked on the thread that draws, just before a silent install, so it answers from what it knows; asked
    * again some minutes later where it is so. (0.1.112) */
  def busyForUpdate(): Boolean = false
}

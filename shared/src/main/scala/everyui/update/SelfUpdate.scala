package everyui.update

import everyui.async.Task
import everyui.render.SelfUpdateAccess
import reactify.*

/** An app installed outside a store updating itself: on Android, where the build turns it on (`everyuiSelfUpdate`, with
  * `everyuiBackground`). Everywhere else, in a build without it, and in a copy a store installed, `support` says why not
  * and nothing is done.
  *
  * The app learns of a newer build from its own server and offers it. EveryUI downloads it with the app open or closed
  * (going on where it left off), checks its size and SHA-256, and refuses it unless it is this app, a higher version and
  * signed with the same certificate. It is installed once the app is not in use, or as the app asks. Android 12 and later
  * may install it with no question asked; where Android asks, its question is shown with the app in front, and
  * `BackgroundApp.onUpdate` is told otherwise, to post a notice.
  *
  * {{{
  *   SelfUpdate.support match {
  *     case UpdateSupport.CanUpdate => SelfUpdate.offer(AppUpdate(
  *       UpdateSource.FromAddress(build.url, Map("Authorization" -> token)), build.size, build.sha256, unmetered = true))
  *     case UpdateSupport.NeedsLeave => SelfUpdate.askLeave().start()   // from a button of the person's
  *     case _ => ()
  *   }
  *   val done = SelfUpdate.hold()        // a call, a recording, an upload, words not saved: not now
  *   done()
  *   SelfUpdate.install()                // "Update now", and where the "Update ready" notice's tap leads
  *   SelfUpdate.updated.foreach(u => Toast.show("Updated from " + u.fromName))
  *   SelfUpdate.read()
  * }}} */
object SelfUpdate {
  /** The work that fetches and checks an update, and the one that installs it once the app is not in use. */
  private[everyui] val workKey: String = "everyui.update"
  private[everyui] val installKey: String = "everyui.update.install"
  private[everyui] lazy val current: Var[UpdateState] = Var(SelfUpdateAccess.state())
  private var holds = 0

  /** Whether this copy of the app can update itself, and why not. Read again each time: the person may let it, or stop
    * letting it, in the settings. */
  def support: UpdateSupport = SelfUpdateAccess.support()

  /** The system's page where the person lets this app install apps, opened, and `support` as they come back. From a
    * press of theirs, with the app in front. (Android 11 ends the app as they allow it, so nothing is answered there: the
    * app starts again and reads `support`. Later ones do not.) */
  def askLeave(): Task[UpdateSupport] = Task.async[UpdateSupport](done => SelfUpdateAccess.askLeave(done))

  /** `update` fetched in the background, checked and installed as it says, in place of any other on its way; the same one
    * offered again goes on as it was. None where it was taken, else why not (kept in `failure` too). */
  def offer(update: AppUpdate): Option[UpdateFailure] = SelfUpdateAccess.offer(update)

  /** How far it is. */
  def state: Val[UpdateState] = current

  /** The update installed now, as the person asked, the app in front or not: at once where it is checked, else as soon as
    * it is. It is also what the tap of the app's "Update ready" notice leads to, the app opened first
    * (`NoticeTap.OpenApp`), as Android shows its question only over an app in front. Whether there is one. */
  def install(): Boolean = SelfUpdateAccess.install()

  /** The update on its way given up and its file removed. One Android has begun to install may go in all the same. */
  def cancel(): Unit = SelfUpdateAccess.cancel()

  /** The app is busy until what this returns is called: an update that waits for the app not to be in use waits for that
    * too. (With the app closed, `BackgroundApp.busyForUpdate` is asked.) `install` goes ahead all the same. */
  def hold(): () => Unit = {
    holds += 1
    var held = true
    () => if (held) {
      held = false
      holds -= 1
    }
  }

  /** Whether the app is busy (`hold`). */
  def held: Boolean = holds > 0

  /** The app was updated by itself since `read` was last called: from which version, and whether the person had asked. */
  def updated: Option[UpdatedFrom] = SelfUpdateAccess.updated()

  /** Why the last update was refused or did not go in, kept until `read`, or another is offered. */
  def failure: Option[UpdateFailure] = SelfUpdateAccess.failure()

  /** `updated` and `failure` have been read: neither is told again. */
  def read(): Unit = SelfUpdateAccess.read()
}

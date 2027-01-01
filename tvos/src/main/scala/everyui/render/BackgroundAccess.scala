package everyui.render

import everyui.SettingsPage
import everyui.background.WorkRequest
import everyui.push.OngoingNotice

/** What runs with the app closed (`everyui.background`), ongoing notices (`everyui.push.Ongoing`) and the settings
  * pages (`everyui.SystemSettings`). iOS and tvOS schedule nothing here, so `supported` is false and
  * scheduled work runs while the app is open, as on the web, and there are no ongoing notices; Settings is not opened from
  * here yet: every answer is no. On an iPhone or an iPad the handlers of notifications (a push's buttons and replies, a data
  * push, a notice's actions) do run with the app closed all the same, iOS starting it for them (`AppleNotices`,
  * `PushAccess`). */
object BackgroundAccess {
  /** The app registered its BackgroundApp (`Background.register`): what is done of the app's notifications on an iPhone
    * or an iPad is heard from now on, and what waited for it runs (`AppleNotices`). */
  def registered(): Unit = AppleNotices.registered()

  def supported(): Boolean = false

  def schedule(request: WorkRequest): Boolean = false

  def cancel(key: String): Unit = ()

  def pending(key: String): Boolean = false

  def ongoingSupported(): Boolean = false

  def showOngoing(notice: OngoingNotice): Boolean = false

  def clearOngoing(key: String): Unit = ()

  def openSettings(page: SettingsPage, done: Boolean => Unit): Unit = done(false)

  def unusedAppRestrictions(done: Boolean => Unit): Unit = done(false)
}

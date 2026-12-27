package everyui.render

import everyui.SettingsPage
import everyui.background.WorkRequest
import everyui.push.OngoingNotice

/** What runs with the app closed (`everyui.background`), ongoing notices (`everyui.push.Ongoing`) and the settings
  * pages (`everyui.SystemSettings`). A page runs nothing once it is closed, and has no ongoing notices or settings
  * pages of its own to open: nothing is scheduled or shown, and every answer is no. */
object BackgroundAccess {
  /** The app registered its BackgroundApp (`Background.register`): a notice's button that runs an action, tapped with
    * no window of the app open, opened the page (the service worker, `Notices`), and is run as the worker kept it
    * (`KeptPress`), on a later turn. */
  def registered(): Unit = KeptPress.take(KeptPress.notice) { kept =>
    kept.run = true
    Notices.acted(kept)
  }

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

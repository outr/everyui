package everyui.render

import everyui.SettingsPage
import everyui.background.WorkRequest
import everyui.push.OngoingNotice

/** What runs with the app closed (`everyui.background`), ongoing notices (`everyui.push.Ongoing`) and the settings
  * pages (`everyui.SystemSettings`). An Apple TV app runs nothing of its own once it is closed, and has no ongoing
  * notices; its Settings app is not opened from here yet: nothing is scheduled or shown, and every answer is no. */
object BackgroundAccess {
  /** The app registered its BackgroundApp (`Background.register`): nothing waits for it here. */
  def registered(): Unit = ()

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

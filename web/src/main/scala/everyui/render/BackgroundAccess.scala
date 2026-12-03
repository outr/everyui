package everyui.render

import everyui.SettingsPage
import everyui.background.WorkRequest
import everyui.push.OngoingNotice

/** What runs with the app closed (`everyui.background`), ongoing notices (`everyui.push.Ongoing`) and the settings
  * pages (`everyui.SystemSettings`). A page runs nothing once it is closed, and has no ongoing notices or settings
  * pages of its own to open: nothing is scheduled or shown, and every answer is no. */
object BackgroundAccess {
  /** The app registered its BackgroundApp (`Background.register`): a notice's button that runs an action, tapped with
    * no window of the app open, opened the page with `everyui-notice-action` in its address (the service worker,
    * `Notices`): taken out of the address, and run, on the next turn. */
  def registered(): Unit = {
    val params = new org.scalajs.dom.URLSearchParams(org.scalajs.dom.window.location.search)
    val asked = Option(params.get("everyui-notice-action")).getOrElse("")
    if (asked.nonEmpty) {
      params.delete("everyui-notice-action")
      val rest = params.toString
      val location = org.scalajs.dom.window.location
      org.scalajs.dom.window.history.replaceState(org.scalajs.dom.window.history.state, "",
        location.pathname + (if (rest.isEmpty) "" else "?" + rest) + location.hash)
      try {
        val data = scala.scalajs.js.JSON.parse(asked)
        data.run = true
        org.scalajs.dom.window.setTimeout(() => Notices.acted(data), 0)
      }
      catch { case _: Throwable => Platform.log("notice action not run: " + asked) }
    }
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

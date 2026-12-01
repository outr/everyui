package everyui.render

import everyui.app.Busy
import everyui.qt.{Host, Ids}

/** The app at work (`everyui.app.AppBusy`), on its entry in the dock or the task manager (Unity's LauncherEntry over
  * D-Bus, which KDE's task manager and GNOME's docks show): its progress where it has one, a count of what is new beside
  * it (`Platform.setBadge`); and, where asked, in the window's title. */
object BusyDisplay {
  private[render] var prefix = ""
  private var progress = -1.0
  private[render] var count = -1

  def supported(): Boolean = true
  def permitted(): Boolean = true
  def permit(done: Boolean => Unit): Unit = done(true)
  /** `still` (AppBusy.stillAfter) is the web's: a dock's progress shows no orbit. */
  def show(busy: Option[Busy], inTitle: Boolean, still: Option[Double]): Unit = {
    progress = busy.map(b => b.percent.map(_ / 100.0).getOrElse(0.0)).getOrElse(-1.0)
    told()
    prefix = if (inTitle) Busy.titlePrefix(busy) else ""
    Host.setStr(Host.root, Ids.Title, prefix + title)
  }
  /** The window's title as the app last set it (`Platform.setTitle`). */
  private[render] var title = ""
  private[render] def told(): Unit = everyui.qt.Portal.launcher(progress, count)

  def describe(): String = "launcher entry progress=" + progress + " count=" + count
}

package everyui.tray

import everyui.Color
import everyui.menu.MenuItem
import everyui.window.Windows

/** A `TrayIcon`'s platform in a window that is not the primary (`Windows.primary`): nothing in the tray, its icon's
  * Vars kept as the app sets them, until the primary ends and this window takes over. Then `wake` makes the platform's
  * own (registered with the panel, the app kept going with its windows closed), and it is told the icon as it is now.
  * In the primary it wakes at once. */
private[tray] class WaitingTray(icon: TrayIcon, wake: TrayIcon => Option[TrayHost]) extends TrayHost {
  private var shown: Option[TrayHost] = None
  private var gone = false

  private def woken(): Unit = if (!gone && shown.isEmpty) {
    shown = wake(icon)
    shown.foreach { h =>
      h.picture(icon.icon(), icon.badge())
      h.tip(icon.title(), icon.tooltip())
      h.attention(icon.attention())
      h.menu(icon.menu())
      h.popover(icon.popover().nonEmpty)
    }
  }

  if (Windows.primary()) woken() else Windows.primary.attach(p => if (p) woken())

  def picture(i: TrayImage, b: Option[Color]): Unit = shown.foreach(_.picture(i, b))
  def tip(title: String, tooltip: String): Unit = shown.foreach(_.tip(title, tooltip))
  def attention(on: Boolean): Unit = shown.foreach(_.attention(on))
  def menu(items: List[MenuItem]): Unit = shown.foreach(_.menu(items))
  def popover(on: Boolean): Unit = shown.foreach(_.popover(on))
  def locate(found: Option[(Int, Int)] => Unit): Unit = shown.fold(found(None))(_.locate(found))

  def close(): Unit = if (!gone) {
    gone = true
    shown.foreach(_.close())
  }

  /** The platform's own, once it is in the tray: this window the primary. */
  def host: Option[TrayHost] = shown
}

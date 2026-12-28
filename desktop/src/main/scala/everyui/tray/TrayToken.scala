package everyui.tray

import everyui.Window
import everyui.window.Handed

/** The compositor's leave to bring a window forward, that a panel gives the tray with a choice (`ProvideXdgActivationToken`,
  * said just before the click or the menu's entry it is of) and a notification server with a button
  * (`ActivationToken`): on Wayland a window raised without one is only marked as ready. Kept for the choice that follows
  * it, and given once: to the app's own window as it is raised (`Window.raise`), or to the app (`TrayIcon.activation`),
  * for a program it starts. All of it on the thread that draws. */
private[tray] object TrayToken {
  // how long one is good for: a compositor forgets one itself not much later
  private val Seconds = 10.0
  private var held: Option[(String, Long)] = None

  /** `token` given with the choice that comes next. */
  def offer(token: String): Unit = {
    held = if (Handed.sound(token)) Some(token -> System.nanoTime()) else None
    Window.offered = () => take().getOrElse("")
  }

  /** The one given, where it is good still; none after. */
  def take(): Option[String] = {
    val token = held.filter((_, at) => (System.nanoTime() - at) / 1.0e9 < Seconds).map(_._1)
    held = None
    token
  }
}

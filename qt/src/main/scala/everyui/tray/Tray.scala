package everyui.tray

import everyui.qt.{Abi, Host, Ids}

import scala.scalanative.unsafe.*

/** The desktop's tray, on the Qt backend: an icon in it (`show`, a `TrayIcon` the Qt layer shows through
  * QSystemTrayIcon), and notifications through the desktop's notification server (org.freedesktop.Notifications over
  * D-Bus), each with its buttons. As the JavaFX desktop's `everyui.tray.Tray`, the same calls. */
object Tray {
  /** Whether the desktop has a tray to show an icon in. */
  def supported: Boolean = Abi.eui_tray_available() != 0

  /** `icon` in the tray, `tooltip` what a pointer resting on it says; None where there is no tray. With it shown, the
    * app goes on when its window closes. */
  def show(icon: TrayImage, tooltip: String): Option[TrayIcon] =
    if (!supported) None
    else Some(new TrayIcon(Host.app, icon, tooltip, Host.app, i => new QtTray(i)))

  // the notifications shown, by their id, with what each action key does
  private var actions: Map[Int, Map[String, () => Unit]] = Map.empty
  private var listening = false

  /** A notification, `title` over `body`, a button for each of `actions` (its words, and what it does), and `clicked`
    * where a click on the notification itself is heard. It needs no tray. */
  def notify(title: String, body: String, actions: List[(String, () => Unit)] = Nil,
             clicked: Option[() => Unit] = None): Unit = {
    if (!listening) {
      listening = true
      Host.onWindow(Ids.Notice, (id, closed, key) =>
        if (closed != 0.0) Tray.this.actions = Tray.this.actions - id.toInt
        else Tray.this.actions.get(id.toInt).flatMap(_.get(key)).foreach(_()))
    }
    val keyed = actions.zipWithIndex.map { case ((label, run), i) => ("a" + i, label, run) }
    val pairs = clicked.map(_ => "default\t").toList ++ keyed.map(k => k._1 + "\t" + k._2.replace('\t', ' ').replace('\n', ' '))
    val runs = keyed.map(k => k._1 -> k._3).toMap ++ clicked.map(c => "default" -> c).toMap
    val id = Zone.acquire { implicit z =>
      Abi.eui_notify(toCString(Host.app), toCString(title), toCString(body), toCString(pairs.mkString("\n"))).toInt
    }
    if (id > 0 && runs.nonEmpty) Tray.this.actions = Tray.this.actions + (id -> runs)
  }

  // whether notification `id` is one with actions waiting to be chosen
  private[tray] def knows(id: Int): Boolean = actions.contains(id)
}

package everyui.tray

import reactify.*
import everyui.qt.Host
import everyui.render.Platform

import java.util.concurrent.atomic.AtomicInteger

/** The desktop's tray on the Qt backend: the JavaFX desktop's own on Linux, the same code over the same D-Bus client
  * (here over a POSIX socket, `DBusSocket`): an icon in it (`show`, a StatusNotifierItem with its DBusMenu, `SniTray`)
  * and notifications through the desktop's notification server (org.freedesktop.Notifications), each with its
  * buttons. */
object Tray {
  private val made = new AtomicInteger(0)
  /** A bus of a check's own, in place of the session's. */
  @volatile private[tray] var busPath: Option[String] = None
  // calls to the app, on its thread
  private def deliver(f: () => Unit): Unit = Platform.later(f)

  private def connect(): Option[DBusConnection] =
    busPath.map(p => DBusConnection.open(p, deliver)).getOrElse(DBusConnection.session(deliver))

  // one connection for what is asked of the bus and for notifications, made as it is first wanted
  private var shared: Option[DBusConnection] = None
  private def bus: Option[DBusConnection] = {
    if (!shared.exists(_.isOpen)) {
      shared = connect()
      shared.foreach(listen)
    }
    shared
  }

  /** Whether the desktop has a tray to show an icon in: a panel's StatusNotifierWatcher on the session bus. */
  def supported: Boolean = bus.exists(b => owned(b, TrayIcon.Watcher))

  private def owned(b: DBusConnection, name: String): Boolean =
    b.ask(DBusConnection.Bus, DBusConnection.BusPath, DBusConnection.Bus, "NameHasOwner", "s", List(name))
      .flatMap(_.body.headOption).contains(true)

  /** `icon` in the tray, `tooltip` what a pointer resting on it says; None where there is no tray. With it shown, the
    * app goes on when its window closes. In a window that is not the primary (`everyui.window.Windows`) the icon is
    * kept out of the tray, set by the app as ever, until this window takes over as the primary ends. */
  def show(icon: TrayImage, tooltip: String): Option[TrayIcon] = if (!supported) None else {
    val name = "org.kde.StatusNotifierItem-" + everyui.qt.Os.pid() + "-" + made.incrementAndGet()
    Some(new TrayIcon(name, icon, tooltip, Host.app, i => new WaitingTray(i, j => connect().map { c =>
      c.ask(DBusConnection.Bus, DBusConnection.BusPath, DBusConnection.Bus, "RequestName", "su", List(name, 4))
      val s = new SniTray(c, name, j, Host.app)
      s.register()
      everyui.qt.Abi.eui_keep_running(1)
      s
    })))
  }

  // the notifications shown, by their id, with what each action key does
  private var actions: Map[Int, Map[String, () => Unit]] = Map.empty

  private def listen(b: DBusConnection): Unit = {
    b.addMatch("type='signal',interface='" + Notifications + "'")
    b.onSignal { m =>
      // (a button's token comes just before its choice)
      if (m.interface == Notifications && m.member == "ActivationToken") {
        if (actions.contains(m.body.head.asInstanceOf[Int])) TrayToken.offer(m.body.lift(1).fold("")(_.toString))
      }
      else if (m.interface == Notifications && m.member == "ActionInvoked") {
        val id = m.body.head.asInstanceOf[Int]
        actions.get(id).flatMap(_.get(m.body(1).toString)).foreach(_())
      }
      else if (m.interface == Notifications && m.member == "NotificationClosed")
        actions = actions - m.body.head.asInstanceOf[Int]
    }
  }

  /** The desktop entry `notify` names the app by on Linux, without its `.desktop`: whose icon, name and settings the
    * desktop gives its notifications. "", the app's own id (the launcher's `id`): for a tray whose program has no entry
    * of its own, the app's it stands for. */
  val desktopEntry: Var[String] = Var("")

  /** The compositor's leave to bring a window forward that came with the choice being acted on (`TrayIcon.activation`). */
  def activation(): Option[String] = TrayToken.take()

  /** A notification, `title` over `body`, a button for each of `actions` (its words, and what it does), and `clicked`
    * where a click on the notification itself is heard. It needs no tray. Nothing from a window that is not the primary
    * (`everyui.window.Windows`): the primary, running the same app, says it once for all of them. */
  def notify(title: String, body: String, actions: List[(String, () => Unit)] = Nil,
             clicked: Option[() => Unit] = None): Unit = if (everyui.window.Windows.primary()) bus.foreach { b =>
    val keyed = actions.zipWithIndex.map { case ((label, run), i) => ("a" + i, label, run) }
    val pairs = (clicked.map(_ => List("default", "")).getOrElse(Nil) ++ keyed.flatMap(k => List(k._1, k._2))).toVector
    val runs = keyed.map(k => k._1 -> k._3).toMap ++ clicked.map(c => "default" -> c).toMap
    val entry = if (desktopEntry().trim.nonEmpty) desktopEntry().trim else everyui.window.Windows.id
    val hints = if (entry.nonEmpty) Vector("desktop-entry" -> DBusVariant("s", entry)) else Vector.empty[(String, DBusVariant)]
    b.call(Notifications, "/org/freedesktop/Notifications", Notifications, "Notify", "susssasa{sv}i",
      List(Host.app, 0, "", title, body, pairs, hints, -1)) { reply =>
      reply.body.headOption.foreach(id => if (runs.nonEmpty) Tray.this.actions = Tray.this.actions + (id.asInstanceOf[Int] -> runs))
    }
  }

  // whether notification `id` is one with actions waiting to be chosen
  private[tray] def knows(id: Int): Boolean = actions.contains(id)

  val Notifications: String = "org.freedesktop.Notifications"
}

package everyui.tray

/** A notification server of a spec's own (`org.freedesktop.Notifications`) on a spec's bus (`QuietBus`), as KDE's or
  * dunst is: it records each Notify and CloseNotification, answers Notify with a number (the one it replaces, or a
  * new one), says NotificationClosed as one is closed, and, as the spec asks, says what a person did with one: clicked
  * it (its activation token, then ActionInvoked "default"), chose a button, or dismissed it. `stop()` lets the name
  * and the connection go. */
class FakeNotifications(bus: QuietBus) {
  // its calls answered on a thread of its own, and what the spec asks it to say sent from that thread after them (`said`):
  // the spec saw a call recorded as it was being answered and had a notice's action said at once, which went out before
  // the call's answer, so the app did not yet know the notice it named and ran nothing (QtNoticeSpec, once in a loaded
  // full run: the portal's button chosen, no action run)
  private val worker = java.util.concurrent.Executors.newSingleThreadExecutor { r =>
    val t = new Thread(r, "everyui-fake-notices")
    t.setDaemon(true)
    t
  }
  private val connection = DBusConnection.open(bus.path, f => worker.execute(() => f()))
    .getOrElse(throw new IllegalStateException("no connection to the spec's bus at " + bus.path))

  // `f` once every call heard before it is answered
  private def said(f: => Unit): Unit = worker.execute(() => f)
  @volatile private var next = 0
  @volatile var notified: Vector[FakeNotify] = Vector.empty
  @volatile var closed: Vector[Int] = Vector.empty

  connection.serve(DesktopNotices.NotificationsPath) { m =>
    m.member match {
      case "GetCapabilities" => Some(("as", List(Vector("actions", "body", "body-markup", "icon-static", "persistence"))))
      case "GetServerInformation" => Some(("ssss", List("fake", "everyui", "1.0", "1.2")))
      case "Notify" =>
        val b = m.body
        val replaces = b(1).asInstanceOf[Number].intValue
        val id = if (replaces != 0) replaces else synchronized { next += 1; next }
        val hints = b(6).asInstanceOf[Vector[?]].collect { case (k: String, DBusVariant(_, v)) => k -> v }.toMap
        val actions = b(5).asInstanceOf[Vector[?]].map(_.toString)
        synchronized {
          notified = notified :+ FakeNotify(id, b(0).toString, replaces, b(2).toString, b(3).toString, b(4).toString,
            actions, hints, b(7).asInstanceOf[Number].intValue)
        }
        Some(("u", List(id)))
      case "CloseNotification" =>
        val id = m.body.head.asInstanceOf[Number].intValue
        synchronized { closed = closed :+ id }
        connection.signal(DesktopNotices.NotificationsPath, DesktopNotices.Notifications, "NotificationClosed", "uu", List(id, 3))
        Some(("", Nil))
      case _ => None
    }
  }
  connection.ask(DBusConnection.Bus, DBusConnection.BusPath, DBusConnection.Bus, "RequestName", "su",
    List(DesktopNotices.Notifications, 4))

  /** The notification `id` clicked: the activation token the window system gave (where it is not ""), then its default
    * action, then closed, as a server does. */
  def click(id: Int, token: String = ""): Unit = said {
    if (token.nonEmpty)
      connection.signal(DesktopNotices.NotificationsPath, DesktopNotices.Notifications, "ActivationToken", "us", List(id, token))
    connection.signal(DesktopNotices.NotificationsPath, DesktopNotices.Notifications, "ActionInvoked", "us", List(id, "default"))
    connection.signal(DesktopNotices.NotificationsPath, DesktopNotices.Notifications, "NotificationClosed", "uu", List(id, 2))
  }

  /** The button `key` of notification `id` chosen. */
  def choose(id: Int, key: String, token: String = ""): Unit = said {
    if (token.nonEmpty)
      connection.signal(DesktopNotices.NotificationsPath, DesktopNotices.Notifications, "ActivationToken", "us", List(id, token))
    connection.signal(DesktopNotices.NotificationsPath, DesktopNotices.Notifications, "ActionInvoked", "us", List(id, key))
  }

  /** The notification `id` dismissed by the person. */
  def dismiss(id: Int): Unit = said {
    connection.signal(DesktopNotices.NotificationsPath, DesktopNotices.Notifications, "NotificationClosed", "uu", List(id, 2))
  }

  /** The server gone from the bus (its name let go, its connection closed). */
  def stop(): Unit = {
    connection.ask(DBusConnection.Bus, DBusConnection.BusPath, DBusConnection.Bus, "ReleaseName", "s",
      List(DesktopNotices.Notifications))
    connection.close()
    worker.shutdown()
  }
}

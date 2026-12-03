package everyui.tray

/** The desktop portal's notifications (`org.freedesktop.portal.Notification`) of a spec's own, on a spec's bus
  * (`QuietBus`), as a sandboxed (Flatpak) app reaches them: it records each AddNotification (its id and fields) and
  * RemoveNotification, and says ActionInvoked as the spec asks, with an activation token in its platform data.
  * `stop()` lets the name and the connection go. */
class FakeNotificationPortal(bus: QuietBus) {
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
  @volatile var added: Vector[(String, Map[String, Any])] = Vector.empty
  @volatile var removed: Vector[String] = Vector.empty

  connection.serve(DesktopNotices.PortalPath) { m =>
    m.member match {
      case "AddNotification" =>
        val fields = m.body(1).asInstanceOf[Vector[?]].collect { case (k: String, DBusVariant(_, v)) => k -> v }.toMap
        synchronized { added = added :+ (m.body.head.toString -> fields) }
        Some(("", Nil))
      case "RemoveNotification" =>
        synchronized { removed = removed :+ m.body.head.toString }
        Some(("", Nil))
      case _ => None
    }
  }
  connection.ask(DBusConnection.Bus, DBusConnection.BusPath, DBusConnection.Bus, "RequestName", "su",
    List(DesktopNotices.PortalService, 4))

  /** `action` of the notification `id` invoked ("default" for a click on it), the token in its platform data. */
  def invoke(id: String, action: String, token: String = ""): Unit = said {
    connection.signal(DesktopNotices.PortalPath, DesktopNotices.PortalNotification, "ActionInvoked", "ssav",
      List(id, action, if (token.isEmpty) Vector.empty
        else Vector(DBusVariant("a{sv}", Vector("activation-token" -> DBusVariant("s", token))))))
  }

  def stop(): Unit = {
    connection.ask(DBusConnection.Bus, DBusConnection.BusPath, DBusConnection.Bus, "ReleaseName", "s",
      List(DesktopNotices.PortalService))
    connection.close()
    worker.shutdown()
  }
}

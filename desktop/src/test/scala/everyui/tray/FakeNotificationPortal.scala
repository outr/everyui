package everyui.tray

/** The desktop portal's notifications (`org.freedesktop.portal.Notification`) of a spec's own, on a spec's bus
  * (`QuietBus`), as a sandboxed (Flatpak) app reaches them: it records each AddNotification (its id and fields) and
  * RemoveNotification, and says ActionInvoked as the spec asks, with an activation token in its platform data.
  * `stop()` lets the name and the connection go. */
class FakeNotificationPortal(bus: QuietBus) {
  private val connection = bus.connect()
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
  def invoke(id: String, action: String, token: String = ""): Unit =
    connection.signal(DesktopNotices.PortalPath, DesktopNotices.PortalNotification, "ActionInvoked", "ssav",
      List(id, action, if (token.isEmpty) Vector.empty
        else Vector(DBusVariant("a{sv}", Vector("activation-token" -> DBusVariant("s", token))))))

  def stop(): Unit = {
    connection.ask(DBusConnection.Bus, DBusConnection.BusPath, DBusConnection.Bus, "ReleaseName", "s",
      List(DesktopNotices.PortalService))
    connection.close()
  }
}

package everyui.window

import everyui.tray.DBusConnection

/** The primary chosen on the session bus: the holder of a well-known name. Asked for without queueing first, so that a
  * launch that hands itself over finds the primary there; then in the line, so that the next takes the name as its
  * holder ends (the bus tells it with NameAcquired). The primary answers the others' calls on `Path`: `Open` (a new
  * window at a path, "" the app's own start) and `Raise` (its own window brought forward). */
private[window] object WindowBus {
  val Path: String = "/everyui/Windows"
  val Interface: String = "everyui.Windows"

  // RequestName's flags and answers
  private val Queue = 0
  private val DoNotQueue = 4
  private val PrimaryOwner = 1

  /** This launch's place, `ask` being what it hands over where the app runs already ("open" and the path, "raise"; None
    * for nothing): false where it handed itself over, and so is to end. */
  def elect(bus: DBusConnection, name: String, ask: Option[(String, String)]): Boolean = {
    bus.serve(Path) { m =>
      (m.interface, m.member) match {
        case (Interface, "Open") => Some(("b", List(Windows.asked("open", m.body.headOption.fold("")(_.toString)))))
        case (Interface, "Raise") => Some(("b", List(Windows.asked("raise", ""))))
        case ("org.freedesktop.DBus.Introspectable", "Introspect") => Some(("s", List(introspection)))
        case _ => None
      }
    }
    bus.onSignal { m =>
      if (m.member == "NameAcquired" && m.body.headOption.contains(name)) Windows.tookOver()
    }
    def request(flags: Int): Int = bus.ask(DBusConnection.Bus, DBusConnection.BusPath, DBusConnection.Bus,
      "RequestName", "su", List(name, flags)).flatMap(_.body.headOption).collect { case n: Int => n }.getOrElse(0)
    if (request(DoNotQueue) == PrimaryOwner) true
    else {
      val handed = ask.exists { (what, path) =>
        val (member, signature, body) = if (what == "raise") ("Raise", "", Nil) else ("Open", "s", List(path))
        bus.ask(name, Path, Interface, member, signature, body).flatMap(_.body.headOption).contains(true)
      }
      if (handed) {
        bus.close()
        false
      }
      else {
        // in the line, or the primary itself where the one before has just gone
        if (request(Queue) != PrimaryOwner) Windows.secondary()
        true
      }
    }
  }

  private val introspection: String =
    """<!DOCTYPE node PUBLIC "-//freedesktop//DTD D-BUS Object Introspection 1.0//EN"
      | "http://www.freedesktop.org/standards/dbus/1.0/introspect.dtd">
      |<node>
      | <interface name="everyui.Windows">
      |  <method name="Open"><arg name="path" type="s" direction="in"/><arg type="b" direction="out"/></method>
      |  <method name="Raise"><arg type="b" direction="out"/></method>
      | </interface>
      |</node>""".stripMargin
}

package everyui.qt

import everyui.tray.{DBusConnection, DBusVariant}

/** What at-spi2's `at-spi-bus-launcher` says on a desktop's session bus, said by a check on the session bus of an
  * AtSpiBus (`bus`): the name `org.a11y.Bus`, the AT-SPI bus's address (`GetAddress`) and that accessibility and a
  * screen reader are on (`org.a11y.Status`). An app finds its accessibility bus this way when it is not given one by
  * AT_SPI_BUS_ADDRESS, as on a person's desktop, and Qt 6.4 must be: given the address, it connects to the bus and never
  * turns its accessibility on (its DBusConnection says so before its bridge listens). `close()` lets the name go. */
class AtSpiLauncher(bus: AtSpiBus) {
  private val session: DBusConnection = DBusConnection.open(bus.env("DBUS_SESSION_BUS_ADDRESS").stripPrefix("unix:path="),
    f => f()).getOrElse(throw new IllegalStateException("no connection to the check's session bus"))

  session.serve("/org/a11y/bus") { m =>
    (m.interface, m.member) match {
      case ("org.a11y.Bus", "GetAddress") => Some(("s", List("unix:path=" + bus.path)))
      case ("org.freedesktop.DBus.Properties", "Get") => m.body match {
        case List("org.a11y.Status", "IsEnabled" | "ScreenReaderEnabled") => Some(("v", List(DBusVariant("b", true))))
        case _ => None
      }
      case _ => None
    }
  }
  session.ask(DBusConnection.Bus, DBusConnection.BusPath, DBusConnection.Bus, "RequestName", "su",
    List("org.a11y.Bus", 4)).getOrElse(throw new IllegalStateException("org.a11y.Bus was not taken"))

  def close(): Unit = session.close()
}

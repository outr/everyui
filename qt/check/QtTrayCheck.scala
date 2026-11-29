//> using scala 3.10.0
// Run: scala-cli run --server=false --classpath "$(cat desktop/out/classpath.txt)" qt/check/QtTrayCheck.scala -- <the linked
// everyui.qt.QtApp> (sbt desktop/desktopClasspath qt/nativeLink first), from the build's root; or, for the JVM edition,
// the command that launches it (java ... -cp <sbt qtJvm/qtJvmClasspath> everyui.qt.QtApp, or a native image of it).
import everyui.tray.{DBusConnection, DBusMessage, DBusStruct, DBusVariant}

import java.io.File

/** The Qt build's tray on a D-Bus of its own: a fake panel (a StatusNotifierWatcher with a host) and a fake
  * notification server, the app run with `--demo=tray` under Xvfb, its item and menu read, a click and a menu entry
  * sent. Nothing reaches the person's own bus or panel. */
object QtTrayCheck {
  def main(args: Array[String]): Unit = {
    val command = args.toList
    val dir = new File("/data/storage/everyui-scratch/tray"); dir.mkdirs()
    val path = new File(dir, "qtbus-" + System.nanoTime()).getPath
    val daemon = new ProcessBuilder("dbus-daemon", "--config-file=/usr/share/dbus-1/session.conf", "--nofork",
      "--nopidfile", "--address=unix:path=" + path).redirectErrorStream(true).start()
    while (!new File(path).exists) Thread.sleep(10)
    def connect() = DBusConnection.open(path, f => f()).get
    def own(c: DBusConnection, name: String) =
      c.ask(DBusConnection.Bus, DBusConnection.BusPath, DBusConnection.Bus, "RequestName", "su", List(name, 4))
    val registered = new java.util.concurrent.CopyOnWriteArrayList[String]()
    val notified = new java.util.concurrent.CopyOnWriteArrayList[String]()
    val w = connect()
    w.serve("/StatusNotifierWatcher") { m =>
      m.member match {
        case "RegisterStatusNotifierItem" => registered.add(m.sender + "|" + m.body.head.toString); Some(("", Nil))
        case "RegisterStatusNotifierHost" => Some(("", Nil))
        case "Get" if m.body.lift(1).contains("IsStatusNotifierHostRegistered") => Some(("v", List(DBusVariant("b", true))))
        case "Get" if m.body.lift(1).contains("ProtocolVersion") => Some(("v", List(DBusVariant("i", 0))))
        case "Get" if m.body.lift(1).contains("RegisteredStatusNotifierItems") => Some(("v", List(DBusVariant("as", Vector.empty[String]))))
        case _ => None
      }
    }
    own(w, "org.kde.StatusNotifierWatcher")
    val n = connect()
    n.serve("/org/freedesktop/Notifications") { m =>
      m.member match {
        case "Notify" => notified.add(m.body(3).toString + " / " + m.body(4).toString + " " + m.body(5)); Some(("u", List(7)))
        case "GetCapabilities" => Some(("as", List(Vector("actions", "body"))))
        case _ => None
      }
    }
    own(n, "org.freedesktop.Notifications")
    val log = new File(dir, "qttray.log")
    val pb = new ProcessBuilder((List("xvfb-run", "-a") ++ command ++ List("--demo=tray", "--headless=1", "--assets=assets"))*)
    pb.environment().put("DBUS_SESSION_BUS_ADDRESS", "unix:path=" + path)
    pb.environment().remove("WAYLAND_DISPLAY")
    pb.redirectErrorStream(true).redirectOutput(log)
    val app = pb.start()
    def until(f: => Boolean): Boolean = { val end = System.currentTimeMillis() + 15000; while (!f && System.currentTimeMillis() < end) Thread.sleep(50); f }
    try {
      println("registered: " + until(!registered.isEmpty) + " " + registered)
      if (!registered.isEmpty) {
        val Array(sender, item) = registered.get(0).split('|')
        val (dest, obj) = if (item.startsWith("/")) (sender, item) else (item, "/StatusNotifierItem")
        val p = connect()
        def get(prop: String) = p.ask(dest, obj, "org.freedesktop.DBus.Properties", "Get", "ss", List("org.kde.StatusNotifierItem", prop)).flatMap(_.body.headOption)
        List("Id", "Title", "Status", "ToolTip", "Menu").foreach(k => println("  " + k + " = " + get(k).map(_.toString.take(160))))
        println("  IconPixmap = " + get("IconPixmap").map(v => v.toString.take(80)))
        val menu = get("Menu").map { case DBusVariant(_, p: everyui.tray.DBusPath) => p.path; case o => o.toString }.getOrElse("/MenuBar")
        val layout = p.ask(dest, menu, "com.canonical.dbusmenu", "GetLayout", "iias", List(0, -1, Vector.empty[String]))
        println("  menu layout: " + layout.map(_.body.toString.take(900)))
        // the entry labelled Notify chosen, as a panel sends it
        def ids(v: Any): List[(Int, String)] = v match {
          case s: DBusStruct => s.fields match {
            case (id: Int) :: (props: Vector[?]) :: (kids: Vector[?]) :: Nil =>
              val label = props.collectFirst { case (k: String, DBusVariant(_, l)) if k == "label" => l.toString }.getOrElse("")
              (id, label) :: kids.toList.flatMap(k => ids(k match { case DBusVariant(_, x) => x; case x => x }))
            case _ => Nil
          }
          case _ => Nil
        }
        val entries = layout.toList.flatMap(_.body.lift(1)).flatMap(ids)
        println("  entries: " + entries.map(_._2).mkString(" | "))
        entries.find(_._2 == "Notify").foreach { case (id, _) =>
          p.ask(dest, menu, "com.canonical.dbusmenu", "Event", "isvu", List(id, "clicked", DBusVariant("s", ""), 0))
          println("notified: " + until(!notified.isEmpty) + " " + notified)
        }
        // Stop chosen: the demo asks to be looked at (TrayIcon.attention), its Status NeedsAttention
        entries.find(_._2 == "Stop").foreach { case (id, _) =>
          p.ask(dest, menu, "com.canonical.dbusmenu", "Event", "isvu", List(id, "clicked", DBusVariant("s", ""), 0))
          println("attention: " + until(get("Status").exists(_.toString.contains("NeedsAttention"))) + " " + get("Status"))
        }
        // a click on the icon, as the panel sends it
        p.ask(dest, obj, "org.kde.StatusNotifierItem", "Activate", "ii", List(100, 100))
        println("activated")
      }
    } finally {
      app.descendants().forEach(_.destroy()); app.destroy(); app.waitFor()
      daemon.destroy(); daemon.waitFor()
      new File(path).delete()
      println("--- app log ---"); scala.io.Source.fromFile(log).getLines().take(30).foreach(println)
    }
  }
}

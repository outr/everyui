package everyui.qt

import everyui.location.LocationAnswer
import everyui.render.LocationAccess
import everyui.tray.{DBusConnection, DBusPath, DBusStruct, DBusVariant}
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import scala.scalanative.posix.stdlib
import scala.scalanative.unsafe.*

/** Where the device is, through the desktop portal's Location, against a fake portal on a D-Bus of the spec's own:
  * nothing is asked until the app asks, a session started and its fix heard, a refusal heard as one. */
class LocationSpec extends AnyWordSpec with Matchers {
  private val dir = new java.io.File("/data/storage/everyui-scratch/tray")
  dir.mkdirs()
  private val path = new java.io.File(dir, "locbus-" + System.nanoTime()).getPath
  private val daemon = new ProcessBuilder("dbus-daemon", "--config-file=/usr/share/dbus-1/session.conf", "--nofork",
    "--nopidfile", "--address=unix:path=" + path).redirectErrorStream(true).start()
  while (!new java.io.File(path).exists) Thread.sleep(10)
  Zone.acquire { implicit z => stdlib.setenv(c"DBUS_SESSION_BUS_ADDRESS", toCString("unix:path=" + path), 1) }
  // and a bus standing in for the system's, where GeoClue is
  private val systemPath = new java.io.File(dir, "locsys-" + System.nanoTime()).getPath
  private val systemDaemon = new ProcessBuilder("dbus-daemon", "--config-file=/usr/share/dbus-1/session.conf", "--nofork",
    "--nopidfile", "--address=unix:path=" + systemPath).redirectErrorStream(true).start()
  while (!new java.io.File(systemPath).exists) Thread.sleep(10)
  Zone.acquire { implicit z => stdlib.setenv(c"DBUS_SYSTEM_BUS_ADDRESS", toCString("unix:path=" + systemPath), 1) }
  QtLayerSpec.started

  @volatile private var starts = 0
  @volatile private var refuse = false
  private val portal = DBusConnection.open(path, f => f()).get
  private val desktop = "/org/freedesktop/portal/desktop"
  portal.serve(desktop) { m =>
    m.member match {
      case "Get" => Some(("v", List(DBusVariant("u", 1))))
      case "CreateSession" => Some(("o", List(DBusPath(desktop + "/session/spec/" + starts))))
      case "Start" =>
        starts += 1
        val session = m.body.head
        val token = m.body(2).asInstanceOf[Vector[(String, DBusVariant)]].toMap.apply("handle_token").value.toString
        val request = desktop + "/request/" + m.sender.stripPrefix(":").replace('.', '_') + "/" + token
        val answered = refuse
        new Thread(() => {
          Thread.sleep(200)
          portal.signal(request, "org.freedesktop.portal.Request", "Response", "ua{sv}",
            List(if (answered) 1 else 0, Vector.empty[(String, DBusVariant)]))
          if (!answered) portal.signal(desktop, "org.freedesktop.portal.Location", "LocationUpdated", "oa{sv}",
            List(session, Vector("Latitude" -> DBusVariant("d", 52.52), "Longitude" -> DBusVariant("d", 13.405),
              "Accuracy" -> DBusVariant("d", 25.0), "Timestamp" -> DBusVariant("(tt)", DBusStruct(List(1700000000L, 0L))))))
        }).start()
        Some(("o", List(DBusPath(request))))
      case _ => None
    }
  }
  portal.ask(DBusConnection.Bus, DBusConnection.BusPath, DBusConnection.Bus, "RequestName", "su",
    List("org.freedesktop.portal.Desktop", 4))

  // a fake GeoClue: its Manager hands out a client, which, started, says it moved, its Location read by its properties
  @volatile private var clients = 0
  @volatile private var geoRefuse = false
  private val geoclue = DBusConnection.open(systemPath, f => f()).get
  private val client = "/org/freedesktop/GeoClue2/Client/1"
  private val located = "/org/freedesktop/GeoClue2/Location/1"
  geoclue.serve("/org/freedesktop/GeoClue2/Manager") { m =>
    if (m.member == "GetClient") {
      clients += 1
      Some(("o", List(DBusPath(client))))
    } else None
  }
  geoclue.serve(client) { m =>
    m.member match {
      case "Set" | "Stop" => Some(("", Nil))
      case "Start" if geoRefuse => None
      case "Start" =>
        new Thread(() => {
          Thread.sleep(200)
          geoclue.signal(client, "org.freedesktop.GeoClue2.Client", "LocationUpdated", "oo", List(DBusPath("/"), DBusPath(located)))
        }).start()
        Some(("", Nil))
      case _ => None
    }
  }
  geoclue.serve(located) { m =>
    m.body.lift(1).map(_.toString) match {
      case Some("Latitude") => Some(("v", List(DBusVariant("d", 48.8566))))
      case Some("Longitude") => Some(("v", List(DBusVariant("d", 2.3522))))
      case Some("Accuracy") => Some(("v", List(DBusVariant("d", 40.0))))
      case Some("Altitude") => Some(("v", List(DBusVariant("d", 35.0))))
      case Some("Speed") | Some("Heading") => Some(("v", List(DBusVariant("d", -1.0))))
      case Some("Timestamp") => Some(("v", List(DBusVariant("(tt)", DBusStruct(List(1700000100L, 500000L))))))
      case _ => None
    }
  }
  geoclue.ask(DBusConnection.Bus, DBusConnection.BusPath, DBusConnection.Bus, "RequestName", "su",
    List("org.freedesktop.GeoClue2", 4))

  private def until(f: => Boolean): Boolean = {
    var left = 50
    while (!f && left > 0) {
      Abi.eui_test_pump(100.0)
      left -= 1
    }
    f
  }

  "The location" should {
    "ask nothing until the app asks" in {
      LocationAccess.supported() shouldBe true
      var said: Option[everyui.Permission] = None
      LocationAccess.permission(p => said = Some(p))
      said shouldBe Some(everyui.Permission.NotAsked)
      starts shouldBe 0
    }

    "start a session as the app asks, and hear its fix" in {
      var got: Option[LocationAnswer] = None
      LocationAccess.current(precise = true, 20.0, a => got = Some(a))
      until(got.nonEmpty) shouldBe true
      starts shouldBe 1
      got match {
        case Some(LocationAnswer.Located(p)) =>
          p.latitude shouldBe 52.52 +- 1e-6
          p.longitude shouldBe 13.405 +- 1e-6
          p.accuracy shouldBe 25.0
          p.time shouldBe 1700000000000L
        case other => fail("no fix: " + other)
      }
      var said: Option[everyui.Permission] = None
      LocationAccess.permission(p => said = Some(p))
      said shouldBe Some(everyui.Permission.Granted)
    }

    "hear a refusal as one" in {
      refuse = true
      var got: Option[LocationAnswer] = None
      LocationAccess.current(precise = false, 20.0, a => got = Some(a))
      until(got.nonEmpty) shouldBe true
      got shouldBe Some(LocationAnswer.LocationDenied)
    }

    "come from GeoClue where there is no portal, asking nothing until the app asks" in {
      portal.ask(DBusConnection.Bus, DBusConnection.BusPath, DBusConnection.Bus, "ReleaseName", "s",
        List("org.freedesktop.portal.Desktop"))
      LocationAccess.supported() shouldBe true
      clients shouldBe 0
      var got: Option[LocationAnswer] = None
      LocationAccess.current(precise = true, 20.0, a => got = Some(a))
      until(got.nonEmpty) shouldBe true
      clients shouldBe 1
      got match {
        case Some(LocationAnswer.Located(p)) =>
          p.latitude shouldBe 48.8566 +- 1e-6
          p.longitude shouldBe 2.3522 +- 1e-6
          p.accuracy shouldBe 40.0
          p.altitude shouldBe Some(35.0)
          p.time shouldBe 1700000100500L
        case other => fail("no fix: " + other)
      }
    }

    "hear GeoClue's refusal as one" in {
      geoRefuse = true
      var got: Option[LocationAnswer] = None
      LocationAccess.current(precise = false, 20.0, a => got = Some(a))
      until(got.nonEmpty) shouldBe true
      got shouldBe Some(LocationAnswer.LocationDenied)
      daemon.destroy()
      systemDaemon.destroy()
    }
  }
}

package everyui.render

import everyui.Permission
import everyui.location.{LocationAnswer, Position, VisitOptions}
import everyui.qt.Portal
import everyui.tray.{DBusConnection, DBusMessage, DBusPath, DBusStruct, DBusVariant}

import scala.collection.mutable

/** Where the device is (`everyui.location.Location`): the desktop portal's Location (a session the person allows as it
  * starts), else GeoClue on the system bus, both over EveryUI's own D-Bus client (`Portal`). Opt-in, as ruled: nothing
  * here asks by itself, and declaring a use of it asks nothing; only `permit`, `current` and `watch`, which the app
  * calls, start a session, and so ask. The person's answer is known only from a session's, so the permission is
  * NotAsked until one has been started this run. No background location on a desktop, no visits,
  * and no places watched. */
object LocationAccess {
  private val Location = "org.freedesktop.portal.Location"
  private val GeoClue = "org.freedesktop.GeoClue2"
  private var said: Permission = Permission.NotAsked
  private var last: Option[Position] = None
  private var next = 1L
  private val heard = mutable.LongMap.empty[LocationAnswer => Unit]
  // what ends each session: its portal session closed or its GeoClue client stopped, and what hears it let go
  private val ends = mutable.LongMap.empty[() => Unit]

  def supported(): Boolean = source() != 0

  // 1 the portal's Location, 2 GeoClue, 0 neither
  private def source(): Int =
    if (Portal.session.exists(b => Portal.owned(b, Portal.Service) && b.ask(Portal.Service, Portal.Path, Portal.Properties,
      "Get", "ss", List(Location, "version")).nonEmpty)) 1
    else if (Portal.system.exists(Portal.present(_, GeoClue))) 2
    else 0

  /** As the last session this run found it, without asking. */
  def permission(done: Permission => Unit): Unit = done(if (supported()) said else Permission.Refused)

  /** Asked, by a session started and stopped at its first answer. */
  def permit(done: Boolean => Unit): Unit = current(precise = false, 30.0, a => done(a.isInstanceOf[LocationAnswer.Located]))

  /** One fix, the session stopped at it, or after `timeout` seconds with none (unavailable). */
  def current(precise: Boolean, timeout: Double, done: LocationAnswer => Unit): Unit = {
    var answered = false
    var stop: () => Unit = () => ()
    def once(a: LocationAnswer): Unit = if (!answered) {
      answered = true
      stop()
      done(a)
    }
    stop = watch(precise, 0.0, once)
    Platform.after(timeout, () => once(LocationAnswer.LocationUnavailable))
  }

  /** Each fix as the device moves `distance` metres, until what is answered is called. */
  def watch(precise: Boolean, distance: Double, answer: LocationAnswer => Unit): () => Unit = source() match {
    case 0 =>
      answer(LocationAnswer.LocationUnsupported)
      () => ()
    case via =>
      val token = next
      next += 1
      heard(token) = answer
      if (via == 1) Portal.session.foreach(portal(_, token, precise, distance))
      else Portal.system.foreach(geoclue(_, token, precise, distance))
      () => if (heard.remove(token).nonEmpty) ends.remove(token).foreach(end => end())
  }

  def backgroundPermission(done: Permission => Unit): Unit = done(Permission.Refused)
  def permitBackground(done: Boolean => Unit): Unit = done(false)
  def lastKnown(done: Option[Position] => Unit): Unit = done(last)
  def visitsSupported(): Boolean = false
  def visitsStart(options: VisitOptions): Boolean = false
  def visitsStop(): Unit = ()
  def visitsCheck(delay: Double): Unit = ()
  def visitsArm(motion: Boolean, still: Boolean): Unit = ()
  def fixesWake(at: Option[Long]): Unit = ()
  def geofencesSupported(): Boolean = false
  def geofencesStart(): Boolean = false
  def geofencesStop(): Unit = ()

  // the portal's session: made, heard (before it starts), then started, which asks the person
  private def portal(bus: DBusConnection, token: Long, precise: Boolean, distance: Double): Unit = {
    val options = Map("session_handle_token" -> DBusVariant("s", Portal.token()),
      "distance-threshold" -> DBusVariant("u", math.max(0.0, distance).toInt),
      "accuracy" -> DBusVariant("u", if (precise) 5 else 3))   // exact, else neighbourhood
    bus.ask(Portal.Service, Portal.Path, Location, "CreateSession", "a{sv}", List(options)).flatMap(_.body.headOption) match {
      case Some(DBusPath(session)) =>
        val unhear = Portal.hear(bus, Portal.Path, Location, "LocationUpdated") { m =>
          if (m.body.headOption.contains(DBusPath(session))) {
            val at = m.body.lift(1).map(Portal.dictionary).getOrElse(Map.empty)
            fixed(token, at.getOrElse("Latitude", 0.0), at.getOrElse("Longitude", 0.0), at.getOrElse("Accuracy", 0.0),
              at.get("Altitude"), at.get("Speed"), at.get("Heading"), at.get("Timestamp"))
          }
        }
        ends(token) = () => {
          unhear()
          bus.call(Portal.Service, session, "org.freedesktop.portal.Session", "Close")()
        }
        // (the window its question belongs to)
        val parent = everyui.qt.Abi.eui_window_handle(everyui.qt.QtWindow.current.root)
        Portal.request(bus)(handle => (Location, "Start", "osa{sv}",
          List(DBusPath(session), parent, Map("handle_token" -> DBusVariant("s", handle))))) { (code, _) =>
          if (code != 0) failed(token, "denied")
        }
      case _ => failed(token, "unavailable")
    }
  }

  // GeoClue's client on the system bus: its desktop id told, its threshold and accuracy, started; each new Location
  // read by its properties
  private def geoclue(bus: DBusConnection, token: Long, precise: Boolean, distance: Double): Unit =
    bus.ask(GeoClue, "/org/freedesktop/GeoClue2/Manager", GeoClue + ".Manager", "GetClient").flatMap(_.body.headOption) match {
      case Some(DBusPath(client)) =>
        def set(name: String, value: DBusVariant): Unit =
          bus.ask(GeoClue, client, Portal.Properties, "Set", "ssv", List(GeoClue + ".Client", name, value))
        set("DesktopId", DBusVariant("s", everyui.window.Windows.id))
        set("DistanceThreshold", DBusVariant("u", math.max(0.0, distance).toInt))
        set("RequestedAccuracyLevel", DBusVariant("u", if (precise) 8 else 4))   // exact, else street
        val unhear = Portal.hear(bus, client, GeoClue + ".Client", "LocationUpdated") { m =>
          m.body.lift(1).foreach {
            case DBusPath(at) =>
              def get(name: String): Option[Any] =
                bus.ask(GeoClue, at, Portal.Properties, "Get", "ss", List(GeoClue + ".Location", name))
                  .flatMap(_.body.headOption).collect { case DBusVariant(_, v) => v }
              fixed(token, get("Latitude").getOrElse(0.0), get("Longitude").getOrElse(0.0), get("Accuracy").getOrElse(0.0),
                get("Altitude"), get("Speed"), get("Heading"), get("Timestamp"))
            case _ => ()
          }
        }
        ends(token) = () => {
          unhear()
          bus.call(GeoClue, client, GeoClue + ".Client", "Stop")()
        }
        bus.call(GeoClue, client, GeoClue + ".Client", "Start") { reply =>
          if (reply.kind == DBusMessage.Error) failed(token, "denied")
        }
      case _ => failed(token, "unavailable")
    }

  // a fix, its numbers as the bus has them: an altitude below -1e300 none, a speed or heading below 0 none, and its
  // time a (seconds, microseconds) pair, else now
  private def fixed(token: Long, lat: Any, lon: Any, accuracy: Any, altitude: Option[Any], speed: Option[Any],
                    heading: Option[Any], stamp: Option[Any]): Unit = heard.get(token).foreach { f =>
    val ms = stamp match {
      case Some(DBusStruct(List(s, us))) => Portal.number(s, 0.0) * 1000.0 + Portal.number(us, 0.0) / 1000.0
      case _ => System.currentTimeMillis().toDouble
    }
    def known(v: Option[Any]): Option[Double] = v.map(Portal.number(_, -1.0)).filter(_ >= 0.0)
    val p = Position(Portal.number(lat, 0.0), Portal.number(lon, 0.0), Portal.number(accuracy, 0.0),
      altitude.map(Portal.number(_, -1.7976931348623157e308)).filter(_ > -1e300), known(heading), known(speed), ms.toLong)
    said = Permission.Granted
    last = Some(p)
    f(LocationAnswer.Located(p))
  }

  // why there is no fix: denied (and the session over), or unavailable for now
  private def failed(token: Long, why: String): Unit = heard.get(token).foreach { f =>
    if (why == "denied") {
      said = Permission.Refused
      heard.remove(token)
      ends.remove(token).foreach(end => end())
    }
    f(if (why == "denied") LocationAnswer.LocationDenied else LocationAnswer.LocationUnavailable)
  }
}

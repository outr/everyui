package everyui.qt

import everyui.render.Platform
import everyui.tray.{DBusConnection, DBusMessage, DBusPath, DBusStruct, DBusVariant}
import everyui.window.Windows

import java.util.concurrent.atomic.AtomicLong

/** The desktop's services over D-Bus, through EveryUI's own client (the tray's and the windows'), so the Qt layer links
  * no QtDBus and runs no moc: the desktop portal (org.freedesktop.portal.Desktop) and its file chooser, keeping the
  * screen awake (the portal's Inhibit, else the session's screensaver) and the dock's progress (Unity's LauncherEntry);
  * the system bus for GeoClue (`LocationAccess`). What the buses say is heard on the thread that draws. */
object Portal {
  val Service: String = "org.freedesktop.portal.Desktop"
  val Path: String = "/org/freedesktop/portal/desktop"
  val Request: String = "org.freedesktop.portal.Request"
  val Properties: String = "org.freedesktop.DBus.Properties"

  private def deliver(f: () => Unit): Unit = Platform.later(f)
  private var sessionBus: Option[DBusConnection] = None
  /** Buses of a check's own, by their sockets' paths, in place of the session's and the system's. */
  @volatile private[qt] var sessionPath: Option[String] = None
  @volatile private[qt] var systemPath: Option[String] = None
  private var systemBus: Option[DBusConnection] = None
  private var listeners = Map.empty[Long, DBusMessage => Unit]
  private val serial = new AtomicLong(0)

  /** The session bus, connected as it is first wanted, and again where it closed; None without one. */
  def session: Option[DBusConnection] = synchronized {
    if (!sessionBus.exists(_.isOpen))
      sessionBus = sessionPath.fold(DBusConnection.session(deliver))(DBusConnection.open(_, deliver)).map(heard)
    sessionBus
  }

  /** The system bus, as `session`. */
  def system: Option[DBusConnection] = synchronized {
    if (!systemBus.exists(_.isOpen))
      systemBus = systemPath.fold(DBusConnection.system(deliver))(DBusConnection.open(_, deliver)).map(heard)
    systemBus
  }

  private def heard(bus: DBusConnection): DBusConnection = {
    bus.onSignal(m => listeners.values.foreach(_(m)))
    bus
  }

  /** Both buses let go of, to be connected afresh as they are next wanted (a spec's buses of its own). */
  private[qt] def disconnect(): Unit = synchronized {
    sessionBus.foreach(_.close())
    systemBus.foreach(_.close())
    sessionBus = None
    systemBus = None
  }

  /** A token of this run's own, for a request's or a session's handle. */
  def token(): String = "everyui" + serial.incrementAndGet()

  /** Whether `name` has an owner on `bus`. */
  def owned(bus: DBusConnection, name: String): Boolean =
    bus.ask(DBusConnection.Bus, DBusConnection.BusPath, DBusConnection.Bus, "NameHasOwner", "s", List(name))
      .flatMap(_.body.headOption).contains(true)

  /** Whether `name` has an owner on `bus`, or would be started for a call. */
  def present(bus: DBusConnection, name: String): Boolean = owned(bus, name) ||
    bus.ask(DBusConnection.Bus, DBusConnection.BusPath, DBusConnection.Bus, "ListActivatableNames")
      .flatMap(_.body.headOption).exists { case names: Vector[?] => names.contains(name); case _ => false }

  /** `f` told each signal `member` of `interface` from `path` on `bus` (the bus asked to send them, before any call
    * that could make one), until what is answered is called. */
  def hear(bus: DBusConnection, path: String, interface: String, member: String)(f: DBusMessage => Unit): () => Unit = {
    val id = serial.incrementAndGet()
    val rule = "type='signal',interface='" + interface + "',member='" + member + "',path='" + path + "'"
    listeners += id -> (m => if (m.path == path && m.interface == interface && m.member == member) f(m))
    bus.addMatch(rule)
    () => if (listeners.contains(id)) {
      listeners -= id
      bus.call(DBusConnection.Bus, DBusConnection.BusPath, DBusConnection.Bus, "RemoveMatch", "s", List(rule))()
    }
  }

  /** The path the portal answers a request of `handle` on, made of this connection's name. */
  def requestPath(bus: DBusConnection, handle: String): String =
    Path + "/request/" + bus.uniqueName.stripPrefix(":").replace('.', '_') + "/" + handle

  /** A request to the portal: `call` made with the request's handle token, and its Response (a code, 0 for yes, and
    * the results) told to `answered`, once, heard on the path the portal says (an older portal's own) and where it is
    * refused, as 2. */
  def request(bus: DBusConnection)(call: String => (String, String, String, List[Any]))(answered: (Int, Map[String, Any]) => Unit): Unit = {
    val handle = token()
    var path = requestPath(bus, handle)
    var done = false
    var stop: () => Unit = () => ()
    def answer(code: Int, results: Map[String, Any]): Unit = if (!done) {
      done = true
      stop()
      answered(code, results)
    }
    def listen(): Unit = stop = hear(bus, path, Request, "Response") { m =>
      answer(m.body.headOption.collect { case n: Int => n }.getOrElse(2), m.body.lift(1).map(dictionary).getOrElse(Map.empty))
    }
    listen()
    val (interface, member, signature, args) = call(handle)
    bus.call(Service, Path, interface, member, signature, args) { reply =>
      if (reply.kind == DBusMessage.Error) answer(2, Map.empty)
      else reply.body.headOption.foreach {
        case DBusPath(p) if p != path && !done =>
          stop()
          path = p
          listen()
        case _ => ()
      }
    }
  }

  /** An `a{sv}` as names to their values (unwrapped from their variants). */
  def dictionary(v: Any): Map[String, Any] = v match {
    case items: Vector[?] => items.collect { case (k: String, DBusVariant(_, x)) => k -> x }.toMap
    case _ => Map.empty
  }

  /** A number of any of D-Bus's kinds as a Double. */
  def number(v: Any, otherwise: Double): Double = v match {
    case n: Number => n.doubleValue
    case DBusVariant(_, x) => number(x, otherwise)
    case _ => otherwise
  }

  /** The file chooser of the portal: mode 0 a file, 1 files, 2 where to save `name`, 3 a folder; `filters` "label\t
    * pattern pattern" a line each, a pattern with a "/" a MIME type; `done` told the paths chosen, none where it was
    * cancelled; `parent` the window that asks, as the portal names one (`Abi.eui_window_handle`), which its window opens
    * over. False where there is no portal (a bare X session), for Qt's own dialog instead. */
  def choose(mode: Int, title: String, name: String, filters: String, parent: String = "")(done: List[String] => Unit): Boolean =
    session.filter(owned(_, Service)) match {
      case None => false
      case Some(bus) =>
        val patterns = filters.split('\n').toVector.filter(_.nonEmpty).map { line =>
          val label = line.takeWhile(_ != '\t')
          val globs = line.drop(label.length + 1).split(' ').toVector.filter(_.nonEmpty)
            .map(p => DBusStruct(List(if (p.contains('/')) 1 else 0, p)))
          DBusStruct(List(label, globs))
        }.filter(_.fields(1).asInstanceOf[Vector[?]].nonEmpty)
        request(bus) { handle =>
          val options = Map[String, DBusVariant]("handle_token" -> DBusVariant("s", handle)) ++
            (if (mode == 1) Map("multiple" -> DBusVariant("b", true)) else Map.empty) ++
            (if (mode == 3) Map("directory" -> DBusVariant("b", true)) else Map.empty) ++
            (if (mode == 2 && name.nonEmpty) Map("current_name" -> DBusVariant("s", name)) else Map.empty) ++
            (if (patterns.nonEmpty) Map("filters" -> DBusVariant("a(sa(us))", patterns)) else Map.empty)
          ("org.freedesktop.portal.FileChooser", if (mode == 2) "SaveFile" else "OpenFile", "ssa{sv}", List(parent, title, options))
        } { (code, results) =>
          val uris = if (code != 0) Nil else results.get("uris").toList.flatMap {
            case all: Vector[?] => all.map(_.toString)
            case _ => Nil
          }
          done(uris.map(u => try new java.net.URI(u).getPath catch { case _: Exception => u }))
        }
        true
    }

  // the screen kept on: the portal's Inhibit request (closed to let go), else the screensaver's cookie
  private var awake = false
  private var inhibition: Option[String] = None
  private var cookie = 0

  /** The screen kept on (and the session kept from going idle) while `on`. */
  def keepAwake(on: Boolean): Unit = if (on != awake) {
    awake = on
    session.foreach { bus =>
      if (on) {
        if (owned(bus, Service))
          bus.call(Service, Path, "org.freedesktop.portal.Inhibit", "Inhibit", "sua{sv}",
            List("", 8, Map("reason" -> DBusVariant("s", Windows.id + " is showing something")))) { reply =>
            reply.body.headOption.foreach {
              case DBusPath(p) => inhibition = Some(p)
              case _ => ()
            }
            if (!awake) release(bus)   // let go of while it was asked for
          }
        else
          bus.call("org.freedesktop.ScreenSaver", "/org/freedesktop/ScreenSaver", "org.freedesktop.ScreenSaver", "Inhibit",
            "ss", List(Windows.id, "showing something")) { reply =>
            reply.body.headOption.foreach {
              case n: Int => cookie = n
              case _ => ()
            }
            if (!awake) release(bus)
          }
      }
      else release(bus)
    }
  }

  private def release(bus: DBusConnection): Unit = {
    inhibition.foreach(h => bus.call(Service, h, Request, "Close")())
    if (cookie != 0) bus.call("org.freedesktop.ScreenSaver", "/org/freedesktop/ScreenSaver", "org.freedesktop.ScreenSaver",
      "UnInhibit", "u", List(cookie))()
    inhibition = None
    cookie = 0
  }

  /** What the app's entry in a dock or a task manager shows (Unity's LauncherEntry, which KDE's and GNOME's docks
    * read): a progress from 0 to 1 (below 0 none) and a count (below 0 none). */
  def launcher(progress: Double, count: Int): Unit = session.foreach(_.signal("/com/everyui/launcher",
    "com.canonical.Unity.LauncherEntry", "Update", "sa{sv}", List("application://" + Windows.id + ".desktop", Map(
      "progress" -> DBusVariant("d", math.max(0.0, math.min(1.0, progress))), "progress-visible" -> DBusVariant("b", progress >= 0),
      "count" -> DBusVariant("x", math.max(count, 0).toLong), "count-visible" -> DBusVariant("b", count >= 0)))))
}

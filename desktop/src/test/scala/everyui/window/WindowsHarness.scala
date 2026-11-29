package everyui.window

import everyui.tray.{DBusConnection, DBusStruct, DBusVariant, PrivateBus, TrayIcon, TrayMenu}

import java.io.File
import java.nio.file.Files
import java.util.concurrent.ConcurrentLinkedQueue
import scala.jdk.CollectionConverters.*

/** The example's windows (`--demo=windows`) checked end to end over a launch command: `java … DesktopApp` for the
  * JavaFX desktop (WindowsSpec), the linked binary for the Qt backend (qt/check/QtWindowsCheck.scala). Every process
  * runs on a session bus of the check's own with a panel's watcher played by a connection of its own (`bus`), or on
  * none, where the lock file and the socket choose the primary; with its own runtime and config directories, and Qt's
  * offscreen platform. Nothing reaches the desktop's session, its panel or its display. Each process is marked with a
  * `--check=` of the run's own, which the windows it opens are launched with too, so that every one is found and
  * stopped at the end, however it was started. */
class WindowsHarness(launch: List[String], root: File, bus: Boolean) {
  private val nonce = "windows-" + ProcessHandle.current().pid() + "-" + System.nanoTime()
  private val dir = new File("/data/storage/everyui-scratch/tray/" + nonce)
  dir.mkdirs()
  private val log = new File(dir, "app.log")
  private val runtime = new File(dir, "run")
  runtime.mkdirs()

  private val privateBus = if (bus) Some(new PrivateBus) else None
  // the items registered with the panel, by their names
  private val registered = new ConcurrentLinkedQueue[String]()
  private val watcher: Option[DBusConnection] = privateBus.map { b =>
    val w = b.connect()
    w.serve(TrayIcon.WatcherPath) { m =>
      m.member match {
        case "RegisterStatusNotifierItem" =>
          registered.add(m.body.head.toString)
          Some(("", Nil))
        case _ => Some(("", Nil))
      }
    }
    w.ask(DBusConnection.Bus, DBusConnection.BusPath, DBusConnection.Bus, "RequestName", "su",
      List(TrayIcon.Watcher, 4))
    w
  }
  private lazy val panel: DBusConnection = privateBus.get.connect()

  /** A launch of the app, with `args` after the check's own. */
  def start(args: String*): Process = {
    val command = launch ++ List("--demo=windows", "--assets=" + new File(root, "assets").getAbsolutePath,
      "--check=" + nonce) ++ args
    val pb = new ProcessBuilder(command*).directory(root)
    val env = pb.environment()
    env.put("DBUS_SESSION_BUS_ADDRESS", "unix:path=" + privateBus.fold(new File(dir, "no-bus").getPath)(_.path))
    env.put("XDG_RUNTIME_DIR", runtime.getPath)
    env.put("XDG_CONFIG_HOME", new File(dir, "config").getPath)
    env.put("QT_QPA_PLATFORM", "offscreen")
    env.remove("WAYLAND_DISPLAY")
    pb.redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.appendTo(log)).start()
  }

  /** A window as it said itself: its process, its path, and whether it was the primary. */
  case class Said(pid: Long, path: String, primary: Boolean)
  private val Line = """.*\[windows\] pid (\d+) at (\S+), primary (true|false).*""".r

  def said: List[Said] =
    if (!log.isFile) Nil
    else Files.readAllLines(log.toPath).asScala.toList.collect { case Line(p, at, pr) => Said(p.toLong, at, pr == "true") }

  def until(seconds: Double)(f: => Boolean): Boolean = {
    val end = System.currentTimeMillis() + (seconds * 1000).toLong
    while (!f && System.currentTimeMillis() < end) Thread.sleep(100L)
    f
  }

  /** The first window to say `f`, within `seconds`. */
  def await(seconds: Double)(f: Said => Boolean): Option[Said] = {
    until(seconds)(said.exists(f))
    said.find(f)
  }

  /** The processes of this run (marked with its `--check=`), by their ids. */
  def processes: List[Long] =
    Option(new File("/proc").listFiles()).toList.flatten.flatMap(_.getName.toLongOption).filter(pid => commandLine(pid)
      .contains("--check=" + nonce))

  /** A process's command line, its arguments one by one. */
  def commandLine(pid: Long): List[String] =
    try new String(Files.readAllBytes(new File("/proc/" + pid + "/cmdline").toPath), "UTF-8").split('\u0000').toList
    catch { case _: Exception => Nil }

  /** The process that holds the app's name on the bus. */
  def owner: Option[Long] = panel.ask(DBusConnection.Bus, DBusConnection.BusPath, DBusConnection.Bus, "GetNameOwner",
    "s", List("everyui.EveryUI")).flatMap(_.body.headOption).flatMap { unique =>
    panel.ask(DBusConnection.Bus, DBusConnection.BusPath, DBusConnection.Bus, "GetConnectionUnixProcessID", "s",
      List(unique.toString)).flatMap(_.body.headOption).map(_.toString.toLong)
  }

  /** The tray items registered so far by process `pid`. */
  def items(pid: Long): List[String] = registered.asScala.toList.filter(_.contains("-" + pid + "-"))
  def allItems: List[String] = registered.asScala.toList

  /** The entry labelled `label` chosen in the menu of `item`, as a panel sends it. */
  def choose(item: String, label: String): Boolean = {
    val layout = panel.ask(item, TrayMenu.Path, TrayMenu.Interface, "GetLayout", "iias", List(0, 1, Vector.empty))
    val entries = layout.toList.flatMap(_.body(1).asInstanceOf[DBusStruct].fields(2).asInstanceOf[Vector[DBusVariant]])
      .map(_.value.asInstanceOf[DBusStruct].fields)
      .map(f => f.head.asInstanceOf[Int] -> f(1).asInstanceOf[Vector[(String, DBusVariant)]].toMap
        .get("label").map(_.value.toString).getOrElse(""))
    entries.find(_._2 == label).exists { case (id, _) =>
      panel.ask(item, TrayMenu.Path, TrayMenu.Interface, "Event", "isvu", List(id, "clicked", DBusVariant("s", ""), 0))
        .nonEmpty
    }
  }

  /** Each check of the run, said to `check` with whether it held: the first launch the primary (in the tray), a window
    * opened at a path, a launch again handed to the primary, the tray the primary's alone, and the primary's end
    * handing it to another window, which hears the next launch. */
  def scenario(seconds: Double)(check: (String, Boolean) => Unit): Unit = {
    val a = start()
    val first = await(seconds)(s => s.pid == a.pid && s.path == "/")
    check("the first launch is the primary", first.exists(_.primary))
    if (bus) check("the primary shows the tray icon", until(seconds)(items(a.pid).nonEmpty))

    val opened = if (bus) {
      // New window, chosen in the primary's tray menu: Platform.openWindow("/w/<pid>-1")
      val chosen = items(a.pid).headOption.exists(choose(_, "New window"))
      val path = "/w/" + a.pid + "-1"
      val b = await(seconds)(_.path == path)
      val line = b.map(w => commandLine(w.pid)).getOrElse(Nil)
      check("openWindow starts a second process at its path, not the primary", chosen &&
        b.exists(w => w.pid != a.pid && !w.primary) && line.contains("--path=" + path) && line.contains("--new-window"))
      b.toList
    } else Nil

    val c = start()
    val handed = c.waitFor(seconds.toLong, java.util.concurrent.TimeUnit.SECONDS) && c.exitValue == 0
    val d = await(seconds)(s => s.path == "/" && s.pid != a.pid)
    check("a second plain launch hands itself to the primary and ends, and the primary opens a window", handed &&
      !said.exists(_.pid == c.pid) && d.exists(w => !w.primary && commandLine(w.pid).contains("--new-window")))

    if (bus) {
      Thread.sleep(1500L)
      check("only the primary registers a tray item", allItems.nonEmpty && allItems.forall(_.contains("-" + a.pid + "-")))
    }

    // the primary ends: another window takes over
    a.destroy()
    a.waitFor(seconds.toLong, java.util.concurrent.TimeUnit.SECONDS)
    val others = (opened ++ d.toList).map(_.pid).toSet
    val next = await(seconds)(s => s.primary && others.contains(s.pid))
    check("the primary's end makes another window the primary", next.nonEmpty)
    next.foreach { n =>
      if (bus) check("which shows the tray icon, and holds the name", until(seconds)(items(n.pid).nonEmpty) &&
        owner.contains(n.pid))
      val e = start()
      val again = e.waitFor(seconds.toLong, java.util.concurrent.TimeUnit.SECONDS) && e.exitValue == 0
      check("and hears the next launch, which it opens a window for", again &&
        await(seconds)(s => s.path == "/" && !others.contains(s.pid) && s.pid != a.pid && s.pid != e.pid).nonEmpty)
    }
  }

  private val Asked = """.*\[windows\] asked to (\S+), shown (true|false) before and (true|false) after.*""".r

  /** What the primary was asked by the launches handed to it, and whether its own window was shown before and after. */
  def asked: List[(String, Boolean, Boolean)] =
    if (!log.isFile) Nil
    else Files.readAllLines(log.toPath).asScala.toList.collect { case Asked(what, before, after) =>
      (what, before == "true", after == "true") }

  /** A tray's primary, its window never shown (`--headless=1`), launched again: a launch handed over to raise it
    * (`Relaunch.Raise`) shows nothing, neither the primary's hidden window nor one of its own; a plain one
    * (`Relaunch.NewWindow`) opens a window apart, and the primary's stays hidden. */
  def headless(seconds: Double)(check: (String, Boolean) => Unit): Unit = {
    val a = start("--headless=1", "--relaunch=raise")
    check("a headless launch is the primary", await(seconds)(_.pid == a.pid).exists(_.primary))
    val b = start("--relaunch=raise")
    val raised = b.waitFor(seconds.toLong, java.util.concurrent.TimeUnit.SECONDS) && b.exitValue == 0 &&
      until(seconds)(asked.exists(_._1 == "raise"))
    Thread.sleep(1500L)
    check("a launch handed over to raise a headless primary ends, and nothing is shown", raised &&
      asked.filter(_._1 == "raise") == List(("raise", false, false)) && said.forall(_.pid == a.pid))
    val c = start()
    val opened = c.waitFor(seconds.toLong, java.util.concurrent.TimeUnit.SECONDS) && c.exitValue == 0
    val d = await(seconds)(s => s.pid != a.pid && s.pid != c.pid)
    check("a plain launch opens a window apart, and the headless primary's stays hidden", opened &&
      d.exists(w => !w.primary && commandLine(w.pid).contains("--new-window")) &&
      until(seconds)(asked.exists(_._1 == "open")) && asked.filter(_._1 == "open") == List(("open", false, false)))
  }

  /** What the app logged, for a failure's report. */
  def logged: String = if (log.isFile) new String(Files.readAllBytes(log.toPath), "UTF-8") else ""

  /** Every process of the run stopped, the bus with them, and the run's files deleted: whether none was left. */
  def stop(): Boolean = {
    def stopAll(): Unit = processes.foreach(p => ProcessHandle.of(p).ifPresent(h => h.destroy()))
    stopAll()
    until(10.0)(processes.isEmpty)
    processes.foreach(p => ProcessHandle.of(p).ifPresent(h => h.destroyForcibly()))
    val clean = until(5.0)(processes.isEmpty)
    if (bus) panel.close()
    watcher.foreach(_.close())
    privateBus.foreach(_.stop())
    def delete(f: File): Unit = {
      Option(f.listFiles()).toList.flatten.foreach(delete)
      f.delete()
    }
    delete(dir)
    clean
  }
}

package everyui.window

import everyui.tray.{DBusConnection, DBusStruct, DBusVariant, PrivateBus, TrayIcon, TrayMenu}

import java.io.File
import java.nio.file.Files
import java.util.concurrent.ConcurrentLinkedQueue
import scala.jdk.CollectionConverters.*

/** The example's windows (`--demo=windows`) checked end to end over a launch command: `java … DesktopApp` for the
  * JavaFX desktop (WindowsSpec), the linked binary or the JVM edition's command for the Qt backend
  * (qt/check/QtWindowsCheck.scala). Every window of the app is in one process: the harness reads which window each is
  * and which process it is in from what each logs. Every process runs on a session bus of the check's own with a
  * panel's watcher played by a connection of its own (`bus`), or on none, where the lock file and the socket choose the
  * primary; with its own runtime and config directories, and Qt's offscreen platform. Nothing reaches the desktop's
  * session, its panel or its display. Each process is marked with a `--check=` of the run's own, so that every one is
  * found and stopped at the end, however it was started. */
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

  /** The token the launches after have in their environment, as a launcher gives one ("" none). */
  var token: String = ""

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
    env.remove("XDG_ACTIVATION_TOKEN")
    if (token.nonEmpty) env.put("XDG_ACTIVATION_TOKEN", token)
    pb.redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.appendTo(log)).start()
  }

  /** A window as it said itself: its process, its number there, its path, and whether its process is the primary. */
  case class Said(pid: Long, window: Int, path: String, primary: Boolean)
  private val Line = """.*\[windows\] pid (\d+) window (\d+) at (\S+), primary (true|false).*""".r
  private val Closed = """.*\[windows\] pid (\d+) window (\d+) closed.*""".r
  private val Done = """.*\[windows\] pid (\d+) steps done, open ?(.*)""".r

  private def lines: List[String] = if (!log.isFile) Nil else Files.readAllLines(log.toPath).asScala.toList

  def said: List[Said] = lines.collect { case Line(p, w, at, pr) => Said(p.toLong, w.toInt, at, pr == "true") }

  /** The windows that said they closed, by process and number. */
  def closed: List[(Long, Int)] = lines.collect { case Closed(p, w) => (p.toLong, w.toInt) }

  /** The windows still open as a process's steps were done, by process. */
  def done: List[(Long, List[Int])] = lines.collect { case Done(p, open) =>
    (p.toLong, open.split(' ').toList.filter(_.nonEmpty).map(_.toInt)) }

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

  // a launch that ends within `seconds`, as one handed to the primary does, with nothing wrong
  private def ended(p: Process, seconds: Double): Boolean =
    p.waitFor(seconds.toLong, java.util.concurrent.TimeUnit.SECONDS) && p.exitValue == 0

  /** Each check of the run, said to `check` with whether it held: the first launch the primary (in the tray); a window
    * opened from the tray, a plain launch again and a launch with `--new-window` at a path each opened as a window of
    * the primary's own process, the launches ending; every window in the one process; and the tray the primary's
    * alone. */
  def scenario(seconds: Double)(check: (String, Boolean) => Unit): Unit = {
    val a = start()
    val first = await(seconds)(s => s.pid == a.pid && s.window == 1 && s.path == "/")
    check("the first launch is the primary, its first window at /", first.exists(_.primary))
    if (bus) check("the primary shows the tray icon", until(seconds)(items(a.pid).nonEmpty))

    if (bus) {
      // New window, chosen in the primary's tray menu: Platform.openWindow("/w/<pid>-1")
      val chosen = items(a.pid).headOption.exists(choose(_, "New window"))
      val path = "/w/" + a.pid + "-1"
      val b = await(seconds)(_.path == path)
      check("New window in the tray opens a window in the primary's own process, at its path",
        chosen && b.exists(w => w.pid == a.pid && w.window > 1))
    }

    val before = said.size
    val c = start()
    val handed = ended(c, seconds)
    val d = await(seconds)(s => s.path == "/" && s.window > 1 && said.indexOf(s) >= before)
    check("a second plain launch hands itself to the primary and ends, and the primary opens a window of its own",
      handed && !said.exists(_.pid == c.pid) && d.exists(_.pid == a.pid))

    val e = start("--new-window", "--path=/x/1")
    val newWindow = ended(e, seconds)
    val f = await(seconds)(_.path == "/x/1")
    check("a launch with --new-window hands itself to the primary and ends, and the primary opens a window at its path",
      newWindow && !said.exists(_.pid == e.pid) && f.exists(w => w.pid == a.pid && w.window > 1))

    check("every window is in the one process", until(seconds)(processes == List(a.pid)) &&
      said.map(_.pid).distinct == List(a.pid) && said.map(_.window).distinct.size == said.size)

    if (bus) {
      Thread.sleep(1000L)
      check("only the primary registers a tray item", allItems.nonEmpty && allItems.forall(_.contains("-" + a.pid + "-")))
    }
  }

  /** Windows closed in one process (the demo's own steps, `--auto=`): a window closed leaves the others working, one
    * opened after it among them; and the last closed ends the process, with nothing wrong. */
  def closing(seconds: Double)(check: (String, Boolean) => Unit): Unit = {
    val a = start("--auto=open:/w/a,open:/w/b,close:2,open:/w/c,close:1,close:3,close:4")
    val opened = until(seconds)(List("/w/a", "/w/b", "/w/c").forall(p => said.exists(s => s.pid == a.pid && s.path == p)))
    check("windows open in the one process, beside the first", opened && said.map(_.pid).distinct == List(a.pid))
    val after = said.find(_.path == "/w/c")
    check("closing a window leaves the others working: another opens after it, in the same process",
      until(seconds)(closed.contains((a.pid, 2))) && after.exists(w => w.pid == a.pid && w.window == 4))
    val gone = ended(a, seconds)
    check("closing the last window ends the process, with nothing wrong",
      gone && List(1, 2, 3, 4).forall(n => closed.contains((a.pid, n))))
  }

  /** `--maximized`: the first window shown maximised, as its geometry says. */
  def maximized(seconds: Double)(check: (String, Boolean) => Unit): Unit = {
    start("--maximized", "--auto=say")
    val said = until(seconds)(lines.exists(_.contains(" geometry ")))
    check("--maximized shows the first window maximised", said &&
      lines.find(_.contains(" geometry ")).exists(_.split(" geometry ").last.split(',').lift(4).contains("true")))
  }

  /** The app kept going with every window closed (`Windows.keepRunning`, as a tray icon keeps it): its last window
    * closed, the process goes on. */
  def kept(seconds: Double)(check: (String, Boolean) => Unit): Unit = {
    val a = start("--auto=keep,close:1")
    val closing = until(seconds)(closed.contains((a.pid, 1)) && done.exists(_._1 == a.pid))
    Thread.sleep(2000L)
    check("an app kept going goes on with its last window closed", closing && a.isAlive &&
      done.find(_._1 == a.pid).exists(_._2.isEmpty))
  }

  private val Asked = """.*\[windows\] asked to (\S+), shown (true|false) before and (true|false) after.*""".r

  /** What the primary was asked by the launches handed to it, and whether a window of it was shown before and after. */
  def asked: List[(String, Boolean, Boolean)] =
    lines.collect { case Asked(what, before, after) => (what, before == "true", after == "true") }

  /** A tray's primary, its window never shown (`--headless=1`), launched again: a launch handed over to raise it
    * (`Relaunch.Raise`) shows nothing; a plain one (`Relaunch.NewWindow`) opens a window of its own in the primary's
    * process, nothing of the hidden one shown before it. */
  def headless(seconds: Double)(check: (String, Boolean) => Unit): Unit = {
    val a = start("--headless=1", "--relaunch=raise")
    check("a headless launch is the primary", await(seconds)(_.pid == a.pid).exists(_.primary))
    val b = start("--relaunch=raise")
    val raised = ended(b, seconds) && until(seconds)(asked.exists(_._1 == "raise"))
    Thread.sleep(1000L)
    check("a launch handed over to raise a headless primary ends, and nothing is shown", raised &&
      asked.filter(_._1 == "raise") == List(("raise", false, false)) && said.forall(s => s.pid == a.pid && s.window == 1))
    val c = start()
    val opened = ended(c, seconds)
    val d = await(seconds)(s => s.window > 1)
    check("a plain launch opens a window of the primary's own, nothing of the headless one shown before it", opened &&
      d.exists(_.pid == a.pid) && until(seconds)(asked.exists(_._1 == "open")) &&
      asked.filter(_._1 == "open") == List(("open", false, true)))
  }

  private val Made = """.*\[windows\] pid (\d+) window (\d+) made.*""".r
  private val Failed = """.*\[windows\] pid (\d+) window (\d+) run failed: .*""".r
  private val Unanswered = """.*\[windows\] the running app did not answer in (\d+) ms.*""".r

  /** The windows whose content was made, and those whose `run` threw, by process and number. */
  def made: List[(Long, Int)] = lines.collect { case Made(p, w) => (p.toLong, w.toInt) }
  def failed: List[(Long, Int)] = lines.collect { case Failed(p, w) => (p.toLong, w.toInt) }
  /** How long each launch the running app did not answer waited, in milliseconds. */
  def unanswered: List[Long] = lines.collect { case Unanswered(ms) => ms.toLong }

  /** A window whose `run` throws, opened for a launch handed to the primary: the launch ends, the window is kept, shown
    * with what went wrong (the demo's `Window.onRunFailed` says it failed, then shows EveryUI's own), and the app goes
    * on opening windows; with `--onfail=close` the app's handler closes it. */
  def failing(seconds: Double, close: Boolean)(check: (String, Boolean) => Unit): Unit = {
    val a = start((if (close) List("--onfail=close") else Nil)*)
    val first = await(seconds)(s => s.pid == a.pid && s.window == 1)
    check("the first launch is the primary", first.exists(_.primary))
    val b = start("--path=/fail/1")
    val handed = ended(b, seconds)
    check("a launch whose window's run throws hands itself over and ends, with nothing wrong", handed)
    check("the primary hears that window's run fail", until(seconds)(failed.nonEmpty) && failed == List((a.pid, 2)))
    if (close) check("the app's onRunFailed closes it", until(seconds)(closed.contains((a.pid, 2))))
    else {
      val c = start("--path=/x/1")
      check("the app goes on: another launch's window opens beside it", ended(c, seconds) &&
        until(seconds)(made.contains((a.pid, 3))))
      check("the failed window is kept open", closed.isEmpty)
    }
    check("no launch waited for an answer", unanswered.isEmpty)
    check("every window is in the one process", processes == List(a.pid))
  }

  /** A launch handed over ends as soon as the primary hears it, however long its window takes (the app's thread
    * held until the check lets it go, once both launches have ended), and another launch meanwhile is answered at once
    * too. */
  def slow(seconds: Double)(check: (String, Boolean) => Unit): Unit = {
    val gate = new File(dir, "made")
    val a = start("--gate=" + gate.getPath)
    await(seconds)(s => s.pid == a.pid && s.window == 1)
    val b = start("--path=/slow/gate/a")
    val handed = ended(b, seconds)
    check("a launch whose window is not made yet ends on the answer, before its window is made",
      handed && !made.exists(_._2 == 2))
    val c = start("--path=/x/2")
    check("another launch, while the app's thread is held, is answered and ends", ended(c, seconds) &&
      !made.exists(_._2 == 2))
    Files.createFile(gate.toPath)
    check("both windows are made in the primary, in turn", until(seconds)(made.contains((a.pid, 2)) &&
      made.contains((a.pid, 3))) && said.filter(_.window > 1).map(_.path) == List("/slow/gate/a", "/x/2"))
    check("no launch waited for an answer", unanswered.isEmpty)
    check("every window is in the one process", processes == List(a.pid))
  }

  /** The primary stopped (SIGSTOP: hung, its socket and its bus connection still there): a launch waits a short while,
    * then runs as a window of its own, which the primary, going on again, does not open a second time. */
  def hung(seconds: Double)(check: (String, Boolean) => Unit): Unit = {
    val a = start()
    await(seconds)(s => s.pid == a.pid && s.window == 1)
    def signal(name: String): Unit =
      new ProcessBuilder("kill", "-" + name, a.pid.toString).start().waitFor(10L, java.util.concurrent.TimeUnit.SECONDS)
    signal("STOP")
    try {
      val b = start("--path=/y/1")
      check("a launch the primary does not answer runs as a window of its own", await(seconds)(s =>
        s.pid == b.pid && s.path == "/y/1").exists(!_.primary))
      check("after a short wait", unanswered.size == 1 && unanswered.forall(ms => ms >= 1900L && ms < 3500L))
    }
    finally signal("CONT")
    Thread.sleep(3000L)
    check("the primary, going on again, does not open that window too",
      !said.exists(s => s.pid == a.pid && s.path == "/y/1") && processes.size == 2)
  }

  /** A launch that names what to tell (`--tell=`) heard by the running app, with no window opened for it; one whose
    * parameters have no value a plain launch again, a window opened; and one with a token alone as well. */
  def telling(seconds: Double)(check: (String, Boolean) => Unit): Unit = {
    val a = start("--data=first")
    await(seconds)(s => s.pid == a.pid && s.window == 1)
    def told(value: String): Boolean = lines.exists(_.endsWith("[windows] pid " + a.pid + " told data=" + value +
      " launchArg " + value))
    token = "kwin-42_TIME7"
    val b = start("--tell=data", "--data=mailto:a@b.example?subject=Hé & co")
    check("a launch that tells ends", ended(b, seconds))
    check("the running app hears it, and launchArg reads it", until(seconds)(told("mailto:a@b.example?subject=Hé & co")))
    val c = start("--tell=data", "--data=")
    check("one with nothing to tell ends", ended(c, seconds))
    check("and opens a window, the only one opened", until(seconds)(said.exists(_.window == 2)) &&
      said.map(_.window).distinct.sorted == List(1, 2))
    token = ""
    check("every window is in the one process", until(seconds)(processes == List(a.pid)))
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

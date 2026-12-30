package everyui.qt

import everyui.webcheck.WatchedStart

import java.io.File
import java.util.concurrent.TimeUnit

/** An app run as a program of its own on an X display of the spec's own (Xvfb, which no person sees and whose input is
  * the app's own hooks alone), through Qt's X11 platform: what the screen shows of a window holding an embed is
  * composed by Qt from the window's pixels and the web views' own pictures, which only a real platform does (the
  * specs' offscreen one keeps the window's pixels alone). No bus of the desktop's (an address that leads nowhere), its
  * settings, data and cache in `dir`. Driven by its `--walk=` (QtWalk), it ends as the walk quits. */
object QtOnDisplay {
  /** What the app said, a line each, and its exit code (-1 where it ran past `seconds` and was stopped). `share`: how
    * much of its time it was given, from its start to the line `timed` names (`run`), 1 where nothing kept it waiting for
    * a CPU. */
  case class Ran(code: Int, lines: List[String], share: Double = 1.0) {
    /** The lines from the first with `from` in it on (all where none has). */
    def after(from: String): List[String] = lines.dropWhile(l => !l.contains(from))
    /** The lines before the first with `to` in it. */
    def before(to: String): List[String] = lines.takeWhile(l => !l.contains(to))
  }

  /** The renderers an app can draw with (EVERYUI_QT_RENDERER, DESIGN.md: "The Qt layer's two renderers"). */
  val renderers: Seq[String] = Seq("raster", "quick")

  /** Whether this run of the specs draws with the quick renderer on an X display it started for itself, and named:
    * `EVERYUI_QT_RENDERER=quick` and `EVERYUI_QT_SPEC_DISPLAY` the very display it is on (`test` and `testFull`, quick being
    * the default renderer, through QtXvfb.shared; QtScaled's quick runs). Raster's runs (`rasterTest`, `scaledTest`) are
    * offscreen. */
  def quickRun: Boolean = sys.env.get("EVERYUI_QT_RENDERER").contains("quick") &&
    sys.env.get("EVERYUI_QT_SPEC_DISPLAY").exists(d => d.nonEmpty && sys.env.get("DISPLAY").contains(d))

  /** The renderer the specs' own layer draws with, and so the apps they run as programs (`run`'s default). */
  def renderer: String = if (quickRun) "quick" else "raster"

  /** `command` with `args` on a display of its own at `scale` (QT_SCALE_FACTOR), its walk `walk` (none for "", as a
    * person's launch has none), in `dir`, its runtime directory (where the app's lock elects its primary) one of its own,
    * drawn by `renderer` (EVERYUI_QT_RENDERER: raster or quick). With `lose`, its display's server is stopped once the app
    * has logged a line with it in (QtDisplaySpec: an app whose display goes away). `env` gives what the app's environment
    * has besides, once its display is known (a bus of the check's own: QtAccessSpec's AT-SPI); `alongside` runs as the app
    * does, given its log as it grows (a check reading the app from outside while its walk waits: `await`). With `wayland`
    * it runs on a headless KWin of its own instead (`kwin`), through Qt's Wayland platform, scaled by the compositor.
    * With `scratch` its environment is built from nothing (PATH, HOME, LANG and what is given here), none of the spec's
    * own reaching it (QtCallSpec: no bus, sound server or device of the person's). How the Wayland compositor is lost is
    * `loss` (QtDisplaySpec): "stop" stops it; "restart" runs KWin behind kwin_wayland_wrapper, as Plasma does,
    * and kills KWin (-9), which the wrapper starts again on the same socket; "slow" the same, KWin away for 12 seconds, the
    * wrapper held meanwhile (a driver that lets the screens go late); "stand-in" kills it and puts on its socket
    * a stand-in that takes each connection and shuts it, as a compositor going away as the app reconnects. On the two with it
    * started again KWin has a bus of its own, and `compositor` runs beside the app (as `alongside`, after it) given the app's log, that
    * bus's address (for `capture`) and the loss, which it makes itself, when it likes. With `ending`, the app is given
    * that many seconds of waiting from the line it logs with `endsFrom` in it, whatever `seconds` left it: the bound on
    * its end timed from where it should end (QtDisplaySpec: from its display going), not from its start. With `wm`, on X, i3 manages
    * the display (`i3`), so the app's window is active as a person's is; a display with no window manager has no window
    * active, and Chromium draws a page's selection in a window that is not active as it draws one not focused. A run that does
    * not end says why in its last lines: whether its display's server is still there, and its threads as the kernel has
    * them; a server stopped that has not gone five seconds on is killed, and said to have been. With `timed`, the time the app
    * took to log a line with that in it was the machine's and its own: `Ran.share` is the part it was given (what a
    * `Progress` counted by then of what the clock did), so a bound on a time the app logs holds what it was given of it. */
  def run(command: Seq[String], args: Seq[String], walk: String, scale: String, dir: File, seconds: Int = 180,
          renderer: String = QtOnDisplay.renderer, env: String => Map[String, String] = _ => Map.empty,
          alongside: File => Unit = _ => (), lose: String = "", wayland: Boolean = false, scratch: Boolean = false,
          loss: String = "stop", compositor: (File, String, () => Unit) => Unit = (_, _, _) => (),
          ending: Int = 0, endsFrom: String = "", wm: Boolean = false, timed: String = ""): Ran = {
    dir.mkdirs()
    // (KWin behind the wrapper, which starts it again)
    val again = loss == "restart" || loss == "slow"
    // (short: the lock's socket is in it, and a socket's path is at most 108 bytes; a lock and a socket, nothing more, and
    // on Wayland the compositor's)
    val runtime = java.nio.file.Files.createTempDirectory("eui-rt").toFile
    java.nio.file.Files.setPosixFilePermissions(runtime.toPath, java.nio.file.attribute.PosixFilePermissions.fromString("rwx------"))
    val mark = "everyui-kwin-" + System.nanoTime()
    val bus = if (wayland && again) Some(dbus(runtime)) else None
    val (display, server) = if (wayland) kwin(runtime, scale, dir, again, mark, bus.map(_._1)) else xvfb()
    val manager = if (!wm || wayland) None else
      try Some(i3(display, dir))
      catch {
        case t: Throwable =>
          server.destroyForcibly()
          removeAll(runtime)
          throw t
      }
    var standIn: Option[Process] = None
    def loseServer(): Unit = loss match {
      case "restart" => stop(holding(mark).filter(p => cmdline(p).startsWith("/usr/bin/kwin_wayland\u0000")))
      case "slow" =>
        // (the wrapper holds the socket as it stands still, and starts KWin again as it goes on)
        def signal(which: String): Unit = new ProcessBuilder("kill", which, server.pid().toString).start().waitFor()
        signal("-STOP")
        try {
          stop(holding(mark).filter(p => cmdline(p).startsWith("/usr/bin/kwin_wayland\u0000")))
          Thread.sleep(12000L)
        } finally signal("-CONT")
      case "stand-in" =>
        val socket = new File(runtime, display)
        socket.delete()
        standIn = Some(new ProcessBuilder("socat", "UNIX-LISTEN:" + socket.getPath + ",fork", "/dev/null")
          .redirectErrorStream(true).redirectOutput(new File(dir, "stand-in.log")).start())
        Progress.until(standIn.toSeq.map(_.pid()), 5.0, 0.02)(socket.exists)
        server.destroyForcibly()
      case _ => server.destroy()
    }
    try {
      val log = new File(dir, "app.log")
      val pb = new ProcessBuilder((command ++ args ++ (if (walk.isEmpty) Nil else List("--walk=" + walk)))*)
      val own = pb.environment()
      // (an environment built from nothing: none of the spec's own, its buses, sound or devices, reaches the app)
      if (scratch) {
        own.clear()
        own.put("PATH", "/usr/bin:/bin")
        own.put("HOME", dir.getAbsolutePath)
        own.put("LANG", "C.UTF-8")
      }
      own.remove("WAYLAND_DISPLAY")
      own.remove("DISPLAY")
      if (wayland) {
        // (the compositor scales the window, as KDE's does: Qt's own scale 1)
        own.put("WAYLAND_DISPLAY", display)
        own.put("QT_QPA_PLATFORM", "wayland")
        own.put("QT_SCALE_FACTOR", "1")
        // (what the spec's environment has must not decide how Qt meets the compositor going away: Plasma's session asks
        // it to reconnect; a spec asks for it by `env`, QtDisplaySpec)
        own.remove("QT_WAYLAND_RECONNECT")
      } else {
        own.put("DISPLAY", display)
        own.put("QT_QPA_PLATFORM", "xcb")
        own.put("QT_SCALE_FACTOR", scale)
      }
      own.put("EVERYUI_QT_RENDERER", renderer)
      own.remove("EVERYUI_QT_SPEC_DISPLAY")
      own.put("DBUS_SESSION_BUS_ADDRESS", "unix:path=/nonexistent/everyui-qt-display-spec-bus")
      List("XDG_CONFIG_HOME", "XDG_DATA_HOME", "XDG_CACHE_HOME").foreach(v => own.put(v, dir.getAbsolutePath))
      own.put("XDG_RUNTIME_DIR", runtime.getAbsolutePath)
      env(display).foreach((k, v) => own.put(k, v))
      pb.redirectErrorStream(true)
      pb.redirectOutput(log)
      val app = pb.start()
      // (what goes wrong beside it ends the app at once, and is thrown once its display and directories are let go)
      val aside = try {
        alongside(log)
        compositor(log, bus.map(_._1).getOrElse(""), () => loseServer())
        None
      } catch { case t: Throwable => Some(t) }
      // waited for until it has ended (`isAlive`), a short wait at a time: Scala Native's timed `waitFor` reaps whichever
      // child ended and can come back before this one has, and a run read its log, and took its display away, half way
      // through its walk
      // (`seconds` of waiting counted as QtWalk's bounds count theirs, on the app and the processes it started: a turn
      // counting for no more than 350 ms, so a spell in which this process did not run at all is not counted, and each
      // only as much as the app was given of the CPU it asked for, `Progress`; its walk's waits, so counted, fit in it
      // however starved the machine)
      if (aside.nonEmpty) app.destroyForcibly()
      var lost = false
      val progress = new Progress(Seq(app.pid()), 0.1)
      var counted = 0L
      // (with `ending`: the waiting done since the app logged `endsFrom`, -1 before; its own bound from there)
      var since = -1L
      var endsAt = -1L
      // (when the server was stopped, by this count; -1 before, and once it is known to have gone)
      var stoppedAt = -1L
      // (the part of its time the app was given by the line `timed` names, 0 before it)
      var share = 0.0
      val noted = scala.collection.mutable.ListBuffer.empty[String]
      def said(words: String): Boolean = log.isFile &&
        new String(java.nio.file.Files.readAllBytes(log.toPath), "UTF-8").contains(words)
      while (app.isAlive && counted < seconds * 1000L && progress.clock < seconds * Progress.cap &&
        (since < 0L || since < ending * 1000L)) {
        app.waitFor(100L, TimeUnit.MILLISECONDS)
        counted = math.round(progress.seconds() * 1000.0)
        if (timed.nonEmpty && share <= 0.0 && said(timed)) share = math.min(1.0, counted / (progress.clock * 1000.0))
        if (endsAt >= 0L) since = counted - endsAt
        if (ending > 0 && endsAt < 0L && said(endsFrom)) {
          endsAt = counted
          since = 0L
        }
        if (lose.nonEmpty && !lost && said(lose)) {
          lost = true
          loseServer()
          stoppedAt = counted
        }
        // a server that has not gone five seconds after it was stopped is killed, and said to have been: the app's end is
        // timed from its display going, which a server slow to go (or never going) would otherwise have stood for
        if (stoppedAt >= 0L && counted - stoppedAt > 5000L && loss == "stop") {
          stoppedAt = -1L
          if (server.isAlive) {
            noted += "[spec] the display's server was still there 5 s after it was stopped: killed"
            server.destroyForcibly()
          }
        }
      }
      if (app.isAlive) noted += "[spec] still running " + (if (since >= 0L) since + " ms after \"" + endsFrom + "\"" else
        counted + " ms after it started") + "; the display's server " + (if (server.isAlive) "still there" else "gone") +
        "; its threads: " + threads(app.pid())
      val code = if (!app.isAlive) app.exitValue() else {
        app.destroyForcibly()
        while (app.isAlive) app.waitFor(100L, TimeUnit.MILLISECONDS)
        -1
      }
      val lines = new String(java.nio.file.Files.readAllBytes(log.toPath), "UTF-8").linesIterator.toList ++ noted
      aside.foreach(t => throw t)
      Ran(code, lines, if (share > 0.0) share else 1.0)
    } finally {
      manager.foreach { case (p, own) =>
        p.destroyForcibly()
        removeAll(own)
      }
      server.destroy()
      if (!server.waitFor(10L, TimeUnit.SECONDS)) server.destroyForcibly()
      standIn.foreach(_.destroyForcibly())
      bus.foreach(_._2.destroyForcibly())
      if (wayland) stop(holding(mark))   // (a KWin the wrapper started again)
      removeAll(runtime)
    }
  }

  /** A headless KWin of the spec's own (`--virtual`: no person's input, none but the app's own hooks; no bus), its
    * socket in `runtime`, its output at `scale` (a fractional scale handed to the app as KDE's is): the socket's name,
    * and its process, which logs into `dir`. `wrapped`, behind kwin_wayland_wrapper (Plasma's), which holds the socket
    * (naming it itself) and starts KWin again where it dies; `mark` in each one's command line; on `bus`, where given, a
    * bus of the spec's own (its screenshots let through: `capture`). `outputs` virtual outputs (side by side), each
    * `width` by `height` (QtWindowRestoreSpec: windows on outputs of their own, one taken away). */
  private[qt] def kwin(runtime: File, scale: String, dir: File, wrapped: Boolean = false, mark: String = "everyui-kwin",
                       bus: Option[String] = None, outputs: Int = 1, width: Int = 2600,
                       height: Int = 1700): (String, Process) = {
    val launch = if (wrapped) List("kwin_wayland_wrapper") else List("kwin_wayland", "--socket=wayland-spec")
    val pb = new ProcessBuilder((launch ++
      List("--virtual", "--width=" + width, "--height=" + height, "--scale=" + scale) ++
      (if (outputs > 1) List("--output-count=" + outputs) else Nil) ++ List("--no-lockscreen", "--no-global-shortcuts",
        "--no-kactivities", "--desktopfile=" + mark))*)
    // (without its Overview, the one part of it here drawn in QML: loaded on a thread of its own as KWin starts, it now
    // and then took KWin down with it, Kirigami's plugin crashing in `installEventFilter`, and the app lost its display)
    val config = new File(dir, "kwin-config")
    config.mkdirs()
    java.nio.file.Files.write(new File(config, "kwinrc").toPath, "[Plugins]\noverviewEnabled=false\n".getBytes("UTF-8"))
    val env = pb.environment()
    env.clear()
    env.put("PATH", "/usr/bin:/bin")
    env.put("HOME", dir.getAbsolutePath)
    env.put("XDG_RUNTIME_DIR", runtime.getAbsolutePath)
    env.put("XDG_CONFIG_HOME", config.getAbsolutePath)
    env.put("QT_QPA_PLATFORM", "offscreen")
    env.put("DBUS_SESSION_BUS_ADDRESS", bus.getOrElse("unix:path=/nonexistent/everyui-qt-kwin-spec-bus"))
    if (bus.nonEmpty) env.put("KWIN_SCREENSHOT_NO_PERMISSION_CHECKS", "1")
    pb.redirectErrorStream(true)
    pb.redirectOutput(new File(dir, "kwin.log"))
    val server = pb.start()
    def socket: Option[File] = Option(runtime.listFiles()).toList.flatten.find(_.getName.matches("wayland-[a-z0-9]+"))
    Progress.until(Seq(server.pid()), 30.0, 0.05)(socket.nonEmpty || !server.isAlive)
    if (socket.isEmpty) {
      server.destroyForcibly()
      throw new IllegalStateException("KWin made no Wayland socket (" + new File(dir, "kwin.log") + ")")
    }
    (socket.get.getName, server)
  }

  /** i3 managing the X display `display`, as a person's window manager does: each window floating at the size and place
    * it asks for (none tiled over the screen) with no border, and given the focus as it is mapped, so the app's window is
    * the active one. Its configuration and log in `dir`, its runtime directory (its IPC socket) one of its own, apart
    * from the app's: its process and that directory, once its socket is there (it then manages the display). */
  private[qt] def i3(display: String, dir: File): (Process, File) = {
    val config = new File(dir, "i3.config")
    java.nio.file.Files.write(config.toPath, ("# i3 config file (v4)\n" + "font pango:monospace 8\n" +
      "for_window [class=\".*\"] floating enable, border none\n" + "focus_on_window_activation focus\n" +
      "focus_follows_mouse no\n").getBytes("UTF-8"))
    val own = java.nio.file.Files.createTempDirectory("eui-i3").toFile
    val pb = new ProcessBuilder("i3", "-c", config.getAbsolutePath)
    val env = pb.environment()
    env.clear()
    env.put("PATH", "/usr/bin:/bin")
    env.put("HOME", dir.getAbsolutePath)
    env.put("DISPLAY", display)
    env.put("XDG_RUNTIME_DIR", own.getAbsolutePath)
    env.put("DBUS_SESSION_BUS_ADDRESS", "unix:path=/nonexistent/everyui-qt-i3-spec-bus")
    pb.redirectErrorStream(true)
    pb.redirectOutput(new File(dir, "i3.log"))
    val wm = pb.start()
    def socket: Boolean = Option(new File(own, "i3").listFiles()).toList.flatten.exists(_.getName.startsWith("ipc-socket"))
    Progress.until(Seq(wm.pid()), 20.0, 0.05)(socket || !wm.isAlive)
    if (!socket) {
      wm.destroyForcibly()
      removeAll(own)
      throw new IllegalStateException("i3 made no IPC socket (" + new File(dir, "i3.log") + ")")
    }
    (wm, own)
  }

  /** A D-Bus session bus of the spec's own, its socket in `runtime`: its address, and its process. */
  private[qt] def dbus(runtime: File): (String, Process) = {
    val socket = new File(runtime, "bus")
    val address = "unix:path=" + socket.getPath
    val bus = new ProcessBuilder("dbus-daemon", "--session", "--nofork", "--address=" + address)
      .redirectErrorStream(true).redirectOutput(new File("/dev/null")).start()
    Progress.until(Seq(bus.pid()), 10.0, 0.02)(socket.exists || !bus.isAlive)
    if (!socket.exists) {
      bus.destroyForcibly()
      throw new IllegalStateException("dbus-daemon made no socket")
    }
    (address, bus)
  }

  /** The app's window as the KWin on `bus` (`run`'s `compositor`) has it on the screen: its pixels' bytes (KWin's raw
    * capture, 4 a pixel), none where KWin has no window of the app's or gives none. Through KWin's own capture (its
    * ScreenShot2 interface, let through on the spec's bus), so what the compositor shows, not what the app drew. */
  def capture(bus: String): Option[Array[Byte]] = {
    def out(command: String*): String = {
      val p = new ProcessBuilder(command*).redirectErrorStream(true).start()
      val said = new String(p.getInputStream.readAllBytes(), "UTF-8")
      p.waitFor(20L, TimeUnit.SECONDS)
      said
    }
    val listed = out("busctl", "--address=" + bus, "call", "org.kde.KWin", "/WindowsRunner", "org.kde.krunner1", "Match",
      "s", "")
    "0_(\\{[^}]*\\})".r.findFirstMatchIn(listed).map(_.group(1)).flatMap { window =>
      val shot = File.createTempFile("eui-capture", ".raw")
      try {
        // (the capture is written to a pipe busctl hands on as its own descriptor 3: the file)
        val said = out("sh", "-c", "exec busctl --address=\"$0\" call org.kde.KWin /org/kde/KWin/ScreenShot2 " +
          "org.kde.KWin.ScreenShot2 CaptureWindow 'sa{sv}h' \"$1\" 0 3 3>\"$2\"", bus, window, shot.getPath)
        val size = "\"width\" u (\\d+)".r.findFirstMatchIn(said).map(_.group(1).toLong).getOrElse(0L) *
          "\"height\" u (\\d+)".r.findFirstMatchIn(said).map(_.group(1).toLong).getOrElse(0L) * 4L
        Progress.until(Seq(Progress.self), 5.0, 0.02)(size <= 0 || shot.length >= size)
        if (size > 0 && shot.length >= size) Some(java.nio.file.Files.readAllBytes(shot.toPath)) else None
      } finally shot.delete()
    }
  }

  /** `pid`'s command line, its arguments apart by NULs (none where it has ended). */
  private def cmdline(pid: Long): String =
    try new String(java.nio.file.Files.readAllBytes(new File("/proc/" + pid + "/cmdline").toPath), "UTF-8")
    catch { case _: Throwable => "" }

  /** The processes running now whose command line holds `mark`: an app's, and any window it opened, which a launch
    * passes its arguments on to. */
  def holding(mark: String): List[Long] = Option(new File("/proc").listFiles()).toList.flatten
    .filter(_.getName.forall(_.isDigit)).filter { p =>
      try new String(java.nio.file.Files.readAllBytes(new File(p, "cmdline").toPath), "UTF-8").contains(mark)
      catch { case _: Throwable => false }
    }.map(_.getName.toLong)

  private def removeAll(f: File): Unit = {
    Option(f.listFiles()).toList.flatten.foreach(removeAll)
    f.delete()
  }

  /** Processes stopped (a check's leftovers). */
  def stop(pids: List[Long]): Unit = if (pids.nonEmpty)
    new ProcessBuilder(("kill" :: "-9" :: pids.map(_.toString))*).start().waitFor(10L, TimeUnit.SECONDS)

  /** The assets the example draws with: the build's own. */
  def assets: String = Seq("assets", "../assets").map(new File(_)).find(_.isDirectory).getOrElse(new File("assets"))
    .getAbsolutePath

  /** The pixels of `png` (ARGB, a row after another), its width and height, decoded by the layer. */
  def decode(png: File): (Array[Int], Int, Int) = {
    val bytes = java.nio.file.Files.readAllBytes(png.toPath)
    val size = new Array[Int](2)
    val px = OnQtThread.run(Abi.eui_decode(bytes, size))
    (px, size(0), size(1))
  }

  /** An X server of the spec's own, on a display no other has: its name, and its process. Xvfb picks the display itself
    * (`-displayfd`): it takes the first whose lock it can make, which no other server then can, and says which once it
    * listens. Chosen here, by the first display with no socket and no lock, two runs at once (the two editions, another
    * clone's) could choose the same: the second's server stopped at the first's lock, but the first's socket was there
    * and the second's server not yet gone, so it took the display for its own, its app ran on the first's server, and as
    * the first run ended and stopped it, the app lost its display half way through its walk (QtAirspaceSpec's tip
    * "never shown", the journal saying "The X11 connection broke"). */
  /** A process's threads as the kernel has them: each one's name, state (R running, S sleeping, D waiting on the disk)
    * and what it waits in (`wchan`), for a run that did not end. */
  private def threads(pid: Long): String = {
    def read(f: File): String = try new String(java.nio.file.Files.readAllBytes(f.toPath), "UTF-8").trim
      catch { case _: Throwable => "?" }
    Option(new File("/proc/" + pid + "/task").listFiles()).toList.flatten.sortBy(_.getName).map { t =>
      val stat = read(new File(t, "stat"))
      val state = stat.drop(stat.lastIndexOf(')') + 2).take(1)
      read(new File(t, "comm")) + " " + state + " " + read(new File(t, "wchan"))
    }.mkString(", ")
  }

  private[qt] def xvfb(): (String, Process) = {
    // (watched: the spec's process killed, SIGKILL and no `finally`, takes its server with it, and the watcher goes with
    // the server, however many are started at once: WatchedStart)
    val server = new ProcessBuilder(WatchedStart.xvfb("-displayfd", "1", "-screen", "0", "2600x1700x24", "-nolisten",
      "tcp", "-noreset")*).redirectError(new File("/dev/null")).start()
    val said = new java.io.BufferedReader(new java.io.InputStreamReader(server.getInputStream, "UTF-8")).readLine()
    if (said == null || said.trim.isEmpty || !said.trim.forall(_.isDigit)) {
      server.destroyForcibly()
      throw new IllegalStateException("Xvfb started on no display")
    }
    (":" + said.trim, server)
  }
}

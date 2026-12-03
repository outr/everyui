package everyui.qt

import java.io.File
import java.util.concurrent.TimeUnit

/** An app run as a program of its own on an X display of the spec's own (Xvfb, which no person sees and whose input is
  * the app's own hooks alone), through Qt's X11 platform: what the screen shows of a window holding an embed is
  * composed by Qt from the window's pixels and the web views' own pictures, which only a real platform does (the
  * specs' offscreen one keeps the window's pixels alone). No bus of the desktop's (an address that leads nowhere), its
  * settings, data and cache in `dir`. Driven by its `--walk=` (QtWalk), it ends as the walk quits. */
object QtOnDisplay {
  /** What the app said, a line each, and its exit code (-1 where it ran past `seconds` and was stopped). */
  case class Ran(code: Int, lines: List[String]) {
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
    * own reaching it (QtCallSpec: no bus, sound server or device of the person's). */
  def run(command: Seq[String], args: Seq[String], walk: String, scale: String, dir: File, seconds: Int = 180,
          renderer: String = QtOnDisplay.renderer, env: String => Map[String, String] = _ => Map.empty,
          alongside: File => Unit = _ => (), lose: String = "", wayland: Boolean = false, scratch: Boolean = false): Ran = {
    dir.mkdirs()
    // (short: the lock's socket is in it, and a socket's path is at most 108 bytes; a lock and a socket, nothing more, and
    // on Wayland the compositor's)
    val runtime = java.nio.file.Files.createTempDirectory("eui-rt").toFile
    java.nio.file.Files.setPosixFilePermissions(runtime.toPath, java.nio.file.attribute.PosixFilePermissions.fromString("rwx------"))
    val (display, server) = if (wayland) kwin(runtime, scale, dir) else xvfb()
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
        // it to reconnect, which the layer declines; a spec asks for it by `env`, QtDisplaySpec)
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
        None
      } catch { case t: Throwable => Some(t) }
      // waited for until it has ended (`isAlive`), a short wait at a time: Scala Native's timed `waitFor` reaps whichever
      // child ended and can come back before this one has, and a run read its log, and took its display away, half way
      // through its walk
      val until = System.nanoTime() + seconds * 1000000000L
      if (aside.nonEmpty) app.destroyForcibly()
      var lost = false
      while (app.isAlive && System.nanoTime() < until) {
        app.waitFor(100L, TimeUnit.MILLISECONDS)
        if (lose.nonEmpty && !lost && log.isFile &&
            new String(java.nio.file.Files.readAllBytes(log.toPath), "UTF-8").contains(lose)) {
          lost = true
          server.destroy()
        }
      }
      val code = if (!app.isAlive) app.exitValue() else {
        app.destroyForcibly()
        while (app.isAlive) app.waitFor(100L, TimeUnit.MILLISECONDS)
        -1
      }
      val lines = new String(java.nio.file.Files.readAllBytes(log.toPath), "UTF-8").linesIterator.toList
      aside.foreach(t => throw t)
      Ran(code, lines)
    } finally {
      server.destroy()
      if (!server.waitFor(10L, TimeUnit.SECONDS)) server.destroyForcibly()
      removeAll(runtime)
    }
  }

  /** A headless KWin of the spec's own (`--virtual`: no person's input, none but the app's own hooks; no bus), its
    * socket in `runtime`, its output at `scale` (a fractional scale handed to the app as KDE's is): the socket's name,
    * and its process, which logs into `dir`. */
  private[qt] def kwin(runtime: File, scale: String, dir: File): (String, Process) = {
    val name = "wayland-spec"
    val pb = new ProcessBuilder("kwin_wayland", "--virtual", "--socket=" + name, "--width=2600", "--height=1700",
      "--scale=" + scale, "--no-lockscreen", "--no-global-shortcuts", "--no-kactivities")
    val env = pb.environment()
    env.clear()
    env.put("PATH", "/usr/bin:/bin")
    env.put("HOME", dir.getAbsolutePath)
    env.put("XDG_RUNTIME_DIR", runtime.getAbsolutePath)
    env.put("XDG_CONFIG_HOME", new File(dir, "kwin-config").getAbsolutePath)
    env.put("QT_QPA_PLATFORM", "offscreen")
    env.put("DBUS_SESSION_BUS_ADDRESS", "unix:path=/nonexistent/everyui-qt-kwin-spec-bus")
    pb.redirectErrorStream(true)
    pb.redirectOutput(new File(dir, "kwin.log"))
    val server = pb.start()
    val socket = new File(runtime, name)
    val end = System.nanoTime() + 30000000000L
    while (!socket.exists && server.isAlive && System.nanoTime() < end) Thread.sleep(50L)
    if (!socket.exists) {
      server.destroyForcibly()
      throw new IllegalStateException("KWin made no Wayland socket (" + new File(dir, "kwin.log") + ")")
    }
    (name, server)
  }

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
  private[qt] def xvfb(): (String, Process) = {
    val server = new ProcessBuilder("Xvfb", "-displayfd", "1", "-screen", "0", "2600x1700x24", "-nolisten", "tcp",
      "-noreset").redirectError(new File("/dev/null")).start()
    val said = new java.io.BufferedReader(new java.io.InputStreamReader(server.getInputStream, "UTF-8")).readLine()
    if (said == null || said.trim.isEmpty || !said.trim.forall(_.isDigit)) {
      server.destroyForcibly()
      throw new IllegalStateException("Xvfb started on no display")
    }
    (":" + said.trim, server)
  }
}

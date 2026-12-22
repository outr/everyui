package everyui.qt

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.File
import java.nio.file.Files
import java.util.concurrent.TimeUnit

/** The example's windows (`--demo=windows`) brought back under their names (`Window.name`, `--window-name=`,
  * `Platform.openWindow(path, geometry, name)`) by a Wayland compositor of the spec's own with three outputs, through
  * the standard session management (xdg_session_manager_v1), never on the person's own session: each compositor headless,
  * its socket, its bus and its storage the spec's, every path handed to it and to the app explicitly.
  *
  * The first run opens three named windows, takes each to an output of its own and maximises one, logs where they are,
  * keeps them as a session (`remember`) and quits. The second, under the same compositor, opens them again under their
  * names: each back on its output, its size and its state. The third, under the compositor started again with two outputs
  * (the third taken away): each on an output that is there, its size and its state. Where the compositor offers no
  * session manager, the size and the state alone come back, and that is what is checked.
  *
  * How a window is taken to an output: on KWin by a KWin script on the spec's bus (`workspace.sendClientToScreen`), the
  * spec's own doing; on Mutter, which has no scripting of its own, by Mutter's own keys for it (move-to-monitor-left
  * and -right, Super+Shift+Left/Right) pressed through its remote desktop on the spec's bus (`MutterKeys`), each window
  * as it is made and focused, before the next is made. A window that does not end on its output is said, and the output
  * part of the check given up. cosmic-comp offers neither the protocol nor a headless mode: said, not run. */
class QtWindowRestoreSpec extends AnyWordSpec with Matchers {
  private val Where = """.*\[windows\] pid \d+ window \d+ name (\S+) screen (\S+) size (\d+)x(\d+) maximized (true|false).*""".r

  /** A window as the app said it: its name, its screen, its content's size, maximised or not. */
  private case class Seen(name: String, screen: String, width: Int, height: Int, maximized: Boolean)

  /** A compositor of the spec's own: started with so many outputs, its socket in `runtime`. */
  private case class Running(runtime: File, socket: String, process: Process, bus: Option[(String, Process)]) {
    def stop(): Unit = {
      process.destroy()
      if (!process.waitFor(10L, TimeUnit.SECONDS)) process.destroyForcibly()
      bus.foreach(_._2.destroyForcibly())
      delete(runtime)
    }
  }

  private def delete(f: File): Unit = {
    Option(f.listFiles()).toList.flatten.foreach(delete)
    f.delete()
  }

  private def runtimeDir(): File = {
    val r = Files.createTempDirectory("eui-rt").toFile
    Files.setPosixFilePermissions(r.toPath, java.nio.file.attribute.PosixFilePermissions.fromString("rwx------"))
    r
  }

  private def installed(binary: String): Boolean = new File("/usr/bin/" + binary).canExecute

  private def out(env: Map[String, String], command: String*): String = {
    val pb = new ProcessBuilder(command*).redirectErrorStream(true)
    env.foreach((k, v) => pb.environment().put(k, v))
    val p = pb.start()
    val said = new String(p.getInputStream.readAllBytes(), "UTF-8")
    p.waitFor(20L, TimeUnit.SECONDS)
    said
  }

  /** What the compositor offers a client on `c`'s socket (wayland-info): whether it has a session manager, and its
    * outputs' names. */
  private def offered(c: Running): (Boolean, List[String]) = {
    val info = out(Map("WAYLAND_DISPLAY" -> c.socket, "XDG_RUNTIME_DIR" -> c.runtime.getAbsolutePath), "wayland-info")
    // (an output named by wl_output quoted and by xdg_output bare, each once; a seat has a name too)
    val names = info.linesIterator.filterNot(_.contains("interface:")).map(_.trim)
      .collect { case l if l.startsWith("name: ") => l.drop(6).trim.stripPrefix("'").stripSuffix("'") }
      .filterNot(_.startsWith("seat")).toList.distinct.sorted
    (info.contains("'xdg_session_manager_v1'"), names)
  }

  /** The app run once on `c`: its arguments, its config, data and cache in `appDir`, its log; `during` given the log as
    * it grows, before the run is waited for. Its windows as it said them, after the last `where`. */
  private def runApp(c: Running, appDir: File, desktop: String, args: Seq[String], log: File)(during: () => Unit): List[Seen] = {
    val mark = "qt-restore-" + System.nanoTime()
    val pb = new ProcessBuilder((SpecApps.example ++ List("--demo=windows", "--assets=" + QtOnDisplay.assets,
      "--check=" + mark) ++ args)*)
    val env = pb.environment()
    env.remove("DISPLAY")
    env.remove("EVERYUI_QT_SPEC_DISPLAY")
    env.put("WAYLAND_DISPLAY", c.socket)
    env.put("QT_QPA_PLATFORM", "wayland")
    env.put("QT_SCALE_FACTOR", "1")
    env.remove("QT_WAYLAND_RECONNECT")
    env.put("XDG_CURRENT_DESKTOP", desktop)
    env.put("EVERYUI_QT_RENDERER", QtOnDisplay.renderer)
    env.put("DBUS_SESSION_BUS_ADDRESS", "unix:path=/nonexistent/everyui-qt-restore-spec-bus")
    List("XDG_CONFIG_HOME", "XDG_DATA_HOME", "XDG_CACHE_HOME").foreach(v => env.put(v, appDir.getAbsolutePath))
    env.put("XDG_RUNTIME_DIR", c.runtime.getAbsolutePath)
    pb.redirectErrorStream(true)
    pb.redirectOutput(log)
    val app = pb.start()
    try {
      during()
      Progress.until(Seq(app.pid()), 90.0)(!app.isAlive)
      app.isAlive shouldBe false
    } finally {
      if (app.isAlive) app.destroyForcibly()
      QtOnDisplay.stop(QtOnDisplay.holding(mark))
    }
    lines(log).collect { case Where(n, s, w, h, m) => Seen(n, s, w.toInt, h.toInt, m == "true") }.reverse
      .distinctBy(_.name).reverse
  }

  private def lines(log: File): List[String] =
    if (!log.isFile) Nil else new String(Files.readAllBytes(log.toPath), "UTF-8").linesIterator.toList

  private def until(log: File, seconds: Double)(words: String): Boolean =
    Progress.patiently(seconds)(lines(log).exists(_.contains(words)))

  /** Where each window should be taken in the first run, and which is maximised. */
  private val plan = List(("w1", 0, false), ("w2", 1, false), ("w3", 2, true))

  /** The three runs on a compositor `start` starts (with so many outputs), `desktop` the XDG_CURRENT_DESKTOP the app is
    * told. In the first run the windows are taken to their outputs by `place` once the three are made (given the
    * running compositor, its outputs and the first run's log), or, with `eachMade`, each as it is made, before the next
    * is (given the running compositor and the window's place in `plan`): Mutter's way, which moves the focused window,
    * and a window is focused as it is mapped. */
  private def restoreOn(name: String, desktop: String, dir: File, start: Int => Running,
                        place: (Running, List[String], File) => Unit,
                        eachMade: Option[(Running, Int) => Unit]): Unit = {
    val appDir = new File(dir, "app")
    appDir.mkdirs()
    var c = start(3)
    try {
      val (protocol, outputs) = offered(c)
      info(name + ": xdg_session_manager_v1 " + (if (protocol) "offered" else "not offered") + ", outputs " +
        outputs.mkString(" "))
      outputs.size shouldBe 3

      // the first run: three named windows, each taken to an output of its own, the third maximised
      val gate1 = new File(dir, "gate1")
      val log1 = new File(dir, "run1.log")
      val first = eachMade match {
        case None => runApp(c, appDir, desktop, List("--window-name=w1",
          "--auto=named:w2:/w/2,named-max:w3:/w/3,await:" + gate1.getPath + ",where,remember,quit"), log1) { () =>
          until(log1, 60.0)("window 3 made") shouldBe true
          Progress.sleep(Seq(Progress.self), 2.0)
          place(c, outputs, log1)
          Progress.sleep(Seq(Progress.self), 3.0)
          Files.write(gate1.toPath, Array.emptyByteArray)
        }
        case Some(take) =>
          // (each window made only once the one before it is where it goes: a gate after each)
          val gates = plan.indices.map(i => new File(dir, "gate1-" + (i + 1))).toList
          runApp(c, appDir, desktop, List("--window-name=w1", "--auto=await:" + gates(0).getPath +
            ",named:w2:/w/2,await:" + gates(1).getPath + ",named-max:w3:/w/3,await:" + gates(2).getPath +
            ",where,remember,quit"), log1) { () =>
            plan.indices.foreach { i =>
              until(log1, 60.0)("window " + (i + 1) + " made") shouldBe true
              Progress.sleep(Seq(Progress.self), 2.0)
              take(c, i)
              Progress.sleep(Seq(Progress.self), 2.0)
              Files.write(gates(i).toPath, Array.emptyByteArray)
            }
          }
      }
      info("first run: " + first.mkString(", "))
      first.map(_.name).sorted shouldBe List("w1", "w2", "w3")
      first.find(_.name == "w3").map(_.maximized) shouldBe Some(true)
      // (each on an output of its own: KWin's order of its outputs need not be wayland-info's)
      val placed = first.map(_.screen).distinct.size == 3 && first.forall(s => outputs.contains(s.screen))
      // (the first window's size handed to the next runs, as an app hands it with its session)
      val firstSize = first.find(_.name == "w1").map(s => "--size=" + s.width + "x" + s.height).toList
      // (Mutter's state is written three seconds after a window goes)
      Progress.sleep(Seq(Progress.self), 4.0)

      // the second: the same three opened again under their names
      val gate2 = new File(dir, "gate2")
      val log2 = new File(dir, "run2.log")
      val second = runApp(c, appDir, desktop, List("--window-name=w1", "--reopen=1") ++ firstSize ++ List(
        "--auto=await:" + gate2.getPath + ",where,quit"), log2) { () =>
        until(log2, 60.0)("window 3 made") shouldBe true
        Progress.sleep(Seq(Progress.self), 3.0)
        Files.write(gate2.toPath, Array.emptyByteArray)
      }
      info("second run: " + second.mkString(", "))
      second.map(_.name).sorted shouldBe List("w1", "w2", "w3")
      first.foreach { was =>
        val now = second.find(_.name == was.name).get
        now.maximized shouldBe was.maximized
        if (!was.maximized) {
          math.abs(now.width - was.width) should be <= 4
          math.abs(now.height - was.height) should be <= 4
        }
        if (protocol && placed) now.screen shouldBe was.screen
      }
      Progress.sleep(Seq(Progress.self), 4.0)

      // the third: the compositor started again with two outputs, the third's gone
      c.stop()
      c = start(2)
      val (_, left) = offered(c)
      left.size shouldBe 2
      val gate3 = new File(dir, "gate3")
      val log3 = new File(dir, "run3.log")
      val third = runApp(c, appDir, desktop, List("--window-name=w1", "--reopen=1") ++ firstSize ++ List(
        "--auto=await:" + gate3.getPath + ",where,quit"), log3) { () =>
        until(log3, 60.0)("window 3 made") shouldBe true
        Progress.sleep(Seq(Progress.self), 3.0)
        Files.write(gate3.toPath, Array.emptyByteArray)
      }
      info("third run, two outputs: " + third.mkString(", "))
      third.map(_.name).sorted shouldBe List("w1", "w2", "w3")
      first.foreach { was =>
        val now = third.find(_.name == was.name).get
        now.maximized shouldBe was.maximized
        // on an output that is there: the gone one's window too
        left should contain(now.screen)
        if (!was.maximized) {
          math.abs(now.width - was.width) should be <= 4
          math.abs(now.height - was.height) should be <= 4
        }
      }
      if (!protocol) cancel(name + " offers no xdg_session_manager_v1: only the size and the state came back, as checked")
      if (!placed) cancel(name + " did not keep each window on the output it was taken to in the first run (" +
        first.mkString(", ") + "): the outputs were not checked")
    } finally c.stop()
  }

  private def scratch(what: String): File = {
    val d = new File("/data/storage/everyui-scratch/restore/" + what + "-" + System.nanoTime())
    d.mkdirs()
    d
  }

  "Windows kept under names" should {
    "come back on their outputs, their size and state, under KWin (KDE Plasma)" in {
      assume(installed("kwin_wayland") && installed("wayland-info") && installed("dbus-send"),
        "kwin_wayland, wayland-info and dbus-send are needed")
      val dir = scratch("kwin")
      val mark = "everyui-kwin-restore-" + System.nanoTime()
      try restoreOn("KWin", "KDE", dir, outputs => {
        val runtime = runtimeDir()
        val bus = QtOnDisplay.dbus(runtime)
        // (its session store, KSharedDataCache's, under HOME/.cache: the spec's `dir`, kept between its starts)
        val (socket, kwin) = QtOnDisplay.kwin(runtime, "1", dir, mark = mark, bus = Some(bus._1), outputs = outputs,
          width = 1600, height = 1000)
        Running(runtime, socket, kwin, Some(bus))
      }, (c, outputs, _) => {
        // each window sent to its output by a KWin script on the spec's own bus
        val script = new File(dir, "place.js")
        Files.write(script.toPath, ("const want = [" + plan.map((n, i, _) => "[\"Windows demo " + n + "\", " + i + "]")
          .mkString(", ") + "];\n" +
          "for (const w of workspace.windowList()) {\n" +
          "  for (const [title, i] of want) {\n" +
          "    if (w.caption.indexOf(title) === 0 && i < workspace.screens.length) workspace.sendClientToScreen(w, workspace.screens[i]);\n" +
          "  }\n" +
          "}\n").getBytes("UTF-8"))
        val address = c.bus.get._1
        out(Map.empty, "dbus-send", "--bus=" + address, "--print-reply", "--dest=org.kde.KWin", "/Scripting",
          "org.kde.kwin.Scripting.loadScript", "string:" + script.getAbsolutePath, "string:everyui-restore")
        out(Map.empty, "dbus-send", "--bus=" + address, "--print-reply", "--dest=org.kde.KWin", "/Scripting",
          "org.kde.kwin.Scripting.start")
        ()
      }, None)
      finally {
        QtOnDisplay.stop(QtOnDisplay.holding(mark))
        delete(dir)
      }
    }

    "come back on their outputs, their size and state, under Mutter (GNOME)" in {
      assume(installed("mutter") && installed("wayland-info") && installed("dbus-daemon"),
        "mutter, wayland-info and dbus-daemon are needed")
      val dir = scratch("mutter")
      // (the first run's keys, held from its first window to its last: Mutter ends the session when they go)
      var keys: Option[MutterKeys] = None
      def letGo(): Unit = {
        keys.foreach(_.close())
        keys = None
      }
      try restoreOn("Mutter", "GNOME", dir, outputs => {
        val runtime = runtimeDir()
        val bus = QtOnDisplay.dbus(runtime)
        // (outputs larger than the app's windows: Mutter maximises a window nearly as large as its output)
        val pb = new ProcessBuilder((List("mutter", "--headless", "--wayland", "--no-x11", "--wayland-display=wayland-spec") ++
          List.fill(outputs)(List("--virtual-monitor", "2560x1600")).flatten)*)
        val env = pb.environment()
        env.clear()
        env.put("PATH", "/usr/bin:/bin")
        env.put("HOME", dir.getAbsolutePath)
        env.put("XDG_RUNTIME_DIR", runtime.getAbsolutePath)
        // (its session store, session.gvdb, under XDG_DATA_HOME: the spec's `dir`, kept between its starts)
        env.put("XDG_DATA_HOME", new File(dir, "mutter-data").getAbsolutePath)
        env.put("XDG_CONFIG_HOME", new File(dir, "mutter-config").getAbsolutePath)
        env.put("GSETTINGS_BACKEND", "memory")
        env.put("DBUS_SESSION_BUS_ADDRESS", bus._1)
        pb.redirectErrorStream(true)
        pb.redirectOutput(ProcessBuilder.Redirect.appendTo(new File(dir, "mutter.log")))
        val mutter = pb.start()
        val socket = new File(runtime, "wayland-spec")
        Progress.until(Seq(mutter.pid()), 30.0, 0.05)(socket.exists || !mutter.isAlive)
        if (!socket.exists) {
          mutter.destroyForcibly()
          bus._2.destroyForcibly()
          throw new IllegalStateException("Mutter made no Wayland socket (" + new File(dir, "mutter.log") + ")")
        }
        Running(runtime, "wayland-spec", mutter, Some(bus))
      }, (_, _, _) => (), Some((c: Running, i: Int) => {
        // each window, focused as Mutter maps it, taken as a person takes it with Mutter's own keys
        // (move-to-monitor-left/-right, Super+Shift+Left/Right): to the leftmost output (there is none beyond it), then
        // right once for each output before its own; outputs side by side in their names' order (Meta-0, Meta-1, …)
        if (keys.isEmpty) keys = MutterKeys.open(c.bus.get._1)
        if (keys.isEmpty) info("Mutter's remote desktop (org.gnome.Mutter.RemoteDesktop) is not on its bus: the " +
          "windows stay where Mutter put them")
        keys.foreach { k =>
          val moves = List.fill(plan.size - 1)(false) ++ List.fill(plan(i)._2)(true)
          moves.foreach { right =>
            k.moveToOutput(right) shouldBe true
            Progress.sleep(Seq(Progress.self), 0.4)
          }
        }
        if (i == plan.size - 1) letGo()
      }))
      finally {
        letGo()
        delete(dir)
      }
    }

    "be said not to come back under cosmic-comp (COSMIC), which has no session management yet" in {
      cancel("cosmic-comp (1.0 here) offers no xdg_session_manager_v1 nor its draft, and has no headless or " +
        "virtual-output mode to run it in a spec's own: on COSMIC a window comes back at its size and state only")
    }
  }
}

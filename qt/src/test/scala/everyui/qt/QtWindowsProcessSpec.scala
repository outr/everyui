package everyui.qt

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.File
import java.util.concurrent.TimeUnit

/** The example's windows (`--demo=windows`) run as programs: every window of the app in the one process. A second
  * launch, plain or with `--new-window` at a path (the desktop file's New Window), hands itself to the running app and
  * ends, and the app opens its window as a window of its own; a window closed leaves the others working; the last
  * closed ends the process, unless the app keeps going (`Windows.keepRunning`, as a tray icon keeps it). Each run is on
  * Qt's offscreen platform (or, where the specs run under the quick renderer, on their own X display drawn by it) with
  * no bus (a lock file and a socket in a runtime directory of its own choose the primary),
  * its settings in a directory of its own, every process it started marked and stopped at the end. On both editions
  * (`SpecApps.example`); QtWindowsSpec has each window's own state. */
class QtWindowsProcessSpec extends AnyWordSpec with Matchers {
  private val Line = """.*\[windows\] pid (\d+) window (\d+) at (\S+), primary (true|false).*""".r
  private val Closed = """.*\[windows\] pid (\d+) window (\d+) closed.*""".r
  private val Done = """.*\[windows\] pid (\d+) steps done, open ?(.*)""".r
  private val Made = """.*\[windows\] pid (\d+) window (\d+) made.*""".r
  private val Failed = """.*\[windows\] pid (\d+) window (\d+) run failed: .*""".r
  private val Unanswered = """.*\[windows\] the running app did not answer in (\d+) ms.*""".r

  /** One run's launches, its log and its directories. */
  private class Run(bus: Boolean = false) {
    // a session bus of the run's own, which starts nothing, where the primary is chosen on one
    val quiet: Option[everyui.tray.QuietBus] = if (bus) Some(new everyui.tray.QuietBus) else None
    val mark: String = "qt-windows-" + System.nanoTime()
    val dir: File = new File("/data/storage/everyui-scratch/tray/" + mark)
    // (short: the lock's socket is in it, and a socket's path is at most 108 bytes)
    val runtime: File = java.nio.file.Files.createTempDirectory("eui-rt").toFile
    dir.mkdirs()
    java.nio.file.Files.setPosixFilePermissions(runtime.toPath,
      java.nio.file.attribute.PosixFilePermissions.fromString("rwx------"))
    val log = new File(dir, "app.log")

    def start(args: String*): Process = {
      val pb = new ProcessBuilder((SpecApps.example ++ List("--demo=windows", "--assets=" + QtOnDisplay.assets,
        "--check=" + mark) ++ args)*)
      val env = pb.environment()
      env.remove("WAYLAND_DISPLAY")
      env.remove("EVERYUI_QT_SPEC_DISPLAY")
      // drawn as the specs' own layer draws: the quick renderer on the run's own X display (QtOnDisplay.quickRun), else
      // raster on Qt's offscreen platform
      if (QtOnDisplay.quickRun) {
        env.put("QT_QPA_PLATFORM", "xcb")
        env.put("EVERYUI_QT_RENDERER", "quick")
      } else {
        env.remove("DISPLAY")
        env.put("QT_QPA_PLATFORM", "offscreen")
        env.put("EVERYUI_QT_RENDERER", "raster")
      }
      env.put("DBUS_SESSION_BUS_ADDRESS", "unix:path=" + quiet.fold("/nonexistent/everyui-qt-windows-spec-bus")(_.path))
      List("XDG_CONFIG_HOME", "XDG_DATA_HOME", "XDG_CACHE_HOME").foreach(v => env.put(v, dir.getAbsolutePath))
      env.put("XDG_RUNTIME_DIR", runtime.getAbsolutePath)
      pb.redirectErrorStream(true)
      pb.redirectOutput(ProcessBuilder.Redirect.appendTo(log))
      pb.start()
    }

    def lines: List[String] =
      if (!log.isFile) Nil else new String(java.nio.file.Files.readAllBytes(log.toPath), "UTF-8").linesIterator.toList
    /** Each window as it said itself: its process, its number, its path. */
    def said: List[(Long, Int, String)] = lines.collect { case Line(p, w, at, _) => (p.toLong, w.toInt, at) }
    def closed: List[(Long, Int)] = lines.collect { case Closed(p, w) => (p.toLong, w.toInt) }
    def done: List[(Long, List[Int])] = lines.collect { case Done(p, open) =>
      (p.toLong, open.split(' ').toList.filter(_.nonEmpty).map(_.toInt)) }
    /** The windows whose content was made, and those whose `run` threw, by process and number. */
    def made: List[(Long, Int)] = lines.collect { case Made(p, w) => (p.toLong, w.toInt) }
    def failed: List[(Long, Int)] = lines.collect { case Failed(p, w) => (p.toLong, w.toInt) }
    /** How long each launch the running app did not answer waited, in milliseconds. */
    def unanswered: List[Long] = lines.collect { case Unanswered(ms) => ms.toLong }
    def processes: List[Long] = QtOnDisplay.holding("--check=" + mark)
    /** Its processes, once `pid` is the only one, or after a wait where another stays: what an app starts (a driver's
      * helper, Qt WebEngine's) has the app's own command line until it is the other program, a moment after. */
    def left(pid: Long): List[Long] = {
      // (the look that found it so is the answer: another after it may meet a helper just started)
      var seen = processes
      until(10.0) {
        seen = processes
        seen == List(pid)
      }
      seen
    }

    def until(seconds: Double)(f: => Boolean): Boolean = Progress.patiently(seconds)(f)

    /** Whether `p` ends within `seconds` with nothing wrong (waited for a short wait at a time: Scala Native's timed
      * `waitFor` may come back for another child). */
    def ended(p: Process, seconds: Double): Boolean = {
      until(seconds)(!p.isAlive)
      !p.isAlive && p.exitValue == 0
    }

    /** Every process of the run stopped, and its directories deleted: whether none was left. */
    def stop(): Boolean = {
      QtOnDisplay.stop(processes)
      val clean = until(10.0)(processes.isEmpty)
      def delete(f: File): Unit = {
        Option(f.listFiles()).toList.flatten.foreach(delete)
        f.delete()
      }
      delete(dir)
      delete(runtime)
      quiet.foreach(_.stop())
      clean
    }
  }

  private def run(check: Run => Unit): Unit = runOn(false)(check)

  private def runOn(bus: Boolean)(check: Run => Unit): Unit = {
    val r = new Run(bus)
    try check(r)
    catch {
      case t: Throwable =>
        info(r.lines.filter(_.contains("[windows]")).take(40).mkString("\n"))
        throw t
    }
    finally r.stop() shouldBe true
  }

  "The app's windows" should {
    "open in the one process: a second launch, plain or with --new-window at a path, handed to it and ended" in run { r =>
      val a = r.start()
      r.until(60.0)(r.said.exists(s => s._2 == 1 && s._3 == "/")) shouldBe true
      val pid = r.said.head._1
      r.left(pid) shouldBe List(pid)
      a.isAlive shouldBe true
      val b = r.start()
      r.ended(b, 60.0) shouldBe true
      r.until(30.0)(r.said.exists(s => s._2 == 2 && s._3 == "/")) shouldBe true
      val c = r.start("--new-window", "--path=/x/1")
      r.ended(c, 60.0) shouldBe true
      r.until(30.0)(r.said.exists(_._3 == "/x/1")) shouldBe true
      // every window the first process's, which alone is left running
      r.said.map(_._1).distinct shouldBe List(pid)
      r.said.map(_._2) shouldBe List(1, 2, 3)
      r.left(pid) shouldBe List(pid)
    }

    "leave the others working as one closes, and end the process as the last does" in run { r =>
      val a = r.start("--auto=open:/w/a,open:/w/b,close:2,open:/w/c,close:1,close:3,close:4")
      r.until(60.0)(r.said.exists(_._3 == "/w/c")) shouldBe true
      val pid = r.said.head._1
      // window 2 closed, and window 4 opened after it, in the same process
      r.closed.contains((pid, 2)) shouldBe true
      r.said.find(_._3 == "/w/c").map(s => (s._1, s._2)) shouldBe Some((pid, 4))
      r.said.map(_._1).distinct shouldBe List(pid)
      r.ended(a, 60.0) shouldBe true
      r.closed.map(_._2).sorted shouldBe List(1, 2, 3, 4)
    }

    "show its first window maximised with --maximized, its place told as it is" in run { r =>
      r.start("--maximized", "--auto=say")
      r.until(60.0)(r.lines.exists(_.contains(" geometry "))) shouldBe true
      val said = r.lines.find(_.contains(" geometry ")).get
      said.split(" geometry ").last.split(',').lift(4) shouldBe Some("true")
    }

    "go on with every window closed where the app keeps going" in run { r =>
      val a = r.start("--auto=keep,close:1")
      r.until(60.0)(r.closed.exists(_._2 == 1) && r.done.nonEmpty) shouldBe true
      Progress.sleep(Seq(Progress.self), 2.0)
      a.isAlive shouldBe true
      r.done.head._2 shouldBe Nil
    }

    "open a window whose run throws in the running app, the launch handed over ending, the window kept" in run { r =>
      r.start()
      r.until(60.0)(r.said.exists(s => s._2 == 1 && s._3 == "/")) shouldBe true
      val pid = r.said.head._1
      val b = r.start("--path=/fail/1")
      r.ended(b, 60.0) shouldBe true
      r.until(30.0)(r.failed.nonEmpty) shouldBe true
      r.failed shouldBe List((pid, 2))
      // shown with what went wrong (`Window.showRunFailed`), not closed; and the app goes on opening windows
      val c = r.start("--path=/x/1")
      r.ended(c, 60.0) shouldBe true
      r.until(30.0)(r.made.contains((pid, 3))) shouldBe true
      r.closed shouldBe Nil
      r.unanswered shouldBe Nil
      r.left(pid) shouldBe List(pid)
    }

    "close a window whose run throws where the app's onRunFailed closes it" in run { r =>
      r.start("--onfail=close")
      r.until(60.0)(r.said.exists(s => s._2 == 1 && s._3 == "/")) shouldBe true
      val pid = r.said.head._1
      val b = r.start("--path=/fail/2")
      r.ended(b, 60.0) shouldBe true
      r.until(30.0)(r.closed.contains((pid, 2))) shouldBe true
      r.failed shouldBe List((pid, 2))
      r.left(pid) shouldBe List(pid)
    }

    "end a launch handed over as soon as the running app hears it, however long its window takes" in run { r =>
      r.start()
      r.until(60.0)(r.said.exists(s => s._2 == 1 && s._3 == "/")) shouldBe true
      val pid = r.said.head._1
      // a window whose content takes ten seconds, the app's thread held all the while
      val b = r.start("--path=/slow/10/a")
      r.ended(b, 60.0) shouldBe true
      // the launch ended on the answer, before the window was made
      r.made.exists(_._2 == 2) shouldBe false
      // another launch while the app's thread is held is answered at once too, and its window opened after
      val c = r.start("--path=/x/2")
      r.ended(c, 60.0) shouldBe true
      r.until(60.0)(r.made.contains((pid, 2)) && r.made.contains((pid, 3))) shouldBe true
      r.said.filter(_._2 > 1).map(_._3) shouldBe List("/slow/10/a", "/x/2")
      r.unanswered shouldBe Nil
      r.left(pid) shouldBe List(pid)
    }

    "go its own way, after a short wait, where the running app answers nothing (on the lock's socket)" in run(hung)
    "and on the bus" in runOn(true)(hung)
  }

  // the primary stopped (SIGSTOP: hung, its socket and its bus connection still there): a launch waits a short while,
  // then runs as a window of its own, which the primary, going on again, does not open a second time
  private def hung(r: Run): Unit = {
    r.start()
    r.until(60.0)(r.said.exists(s => s._2 == 1 && s._3 == "/")) shouldBe true
    val pid = r.said.head._1
    def signal(name: String): Unit =
      new ProcessBuilder("kill", "-" + name, pid.toString).start().waitFor(10L, TimeUnit.SECONDS)
    signal("STOP")
    try {
      r.start("--path=/y/1")
      r.until(60.0)(r.said.exists(s => s._1 != pid && s._3 == "/y/1")) shouldBe true
      r.unanswered.size shouldBe 1
      r.unanswered.head should (be >= 1900L and be < 3500L)
    }
    finally signal("CONT")
    Progress.sleep(Seq(Progress.self), 3.0)
    r.said.exists(s => s._1 == pid && s._3 == "/y/1") shouldBe false
    // (looked at until it is so: one look may meet a helper just started, as `left` says)
    r.until(10.0)(r.processes.size == 2) shouldBe true
  }
}

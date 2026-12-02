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

  /** One run's launches, its log and its directories. */
  private class Run {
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
      env.put("DBUS_SESSION_BUS_ADDRESS", "unix:path=/nonexistent/everyui-qt-windows-spec-bus")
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
    def processes: List[Long] = QtOnDisplay.holding("--check=" + mark)

    def until(seconds: Double)(f: => Boolean): Boolean = {
      val end = System.nanoTime() + (seconds * 1e9).toLong
      while (!f && System.nanoTime() < end) Thread.sleep(100L)
      f
    }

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
      clean
    }
  }

  private def run(check: Run => Unit): Unit = {
    val r = new Run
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
      r.processes shouldBe List(pid)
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
      r.processes shouldBe List(pid)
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
      Thread.sleep(2000L)
      a.isAlive shouldBe true
      r.done.head._2 shouldBe Nil
    }
  }
}

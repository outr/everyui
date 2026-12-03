package everyui.qt

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.File

/** An app with players ends cleanly however it ends (`--demo=exit`, ExitDemo, as a program: `SpecApps.example`, on both
  * editions): a video and a sound made, muted, looping and playing, then the app quit, ended by System.exit on a thread
  * of its own while its loop runs, by System.exit in a handler on the drawing thread, by System.exit before its loop has
  * run (the players made, not yet playing), and by an exception thrown out of its setup and the program's main before
  * its loop has run. Each exits 0 (1 where it threw), with no SIGSEGV (Scala Native's "Unhandled signal") and no hs_err.
  * Quit, Qt is let go of with its players first and the process ends as C ends it; where Qt's thread never comes back to
  * end it (a handler's System.exit; on the JVM, System.exit before the loop and the throw too), the process ends at its
  * exit without C++'s teardown of Qt's statics, which once let go of Qt Multimedia with the application still there and
  * crashed in it (`eui_exit_guard` on the JVM, the layer's exit on Scala Native, which say so). On Scala Native, whose
  * shutdown hooks run inside C's exit after Qt's statics have gone, the program's exit and main's return come to the
  * layer first (everyui_exit.cpp), which lets Qt go wherever it can: on its thread before the loop, and through the loop
  * where the exit is asked for on another thread. The same cases run on macOS through `qt/macExitCheck` (a probe of the
  * layer's exit with Homebrew's Qt Widgets on the Mac). Each run on Qt's offscreen platform (or, where the specs run
  * under the quick renderer, on their own X display drawn by it), its environment made afresh: no bus, no sound server
  * (a runtime directory of its own, the players muted besides), its settings in a directory of its own, every process it
  * started stopped at the end. */
class QtExitSpec extends AnyWordSpec with Matchers {
  private val guardSays = "ended without Qt's own teardown"

  /** One run of the demo ended `how`: its exit code, its log's lines, whether it left an hs_err file, and its directory. */
  private def ended(how: String): (Int, List[String], Boolean, File) = {
    val mark = "qt-exit-" + how + "-" + System.nanoTime()
    val dir = new File("target/everyui-qt-exit/" + mark).getAbsoluteFile
    // (short: a runtime directory's socket paths are at most 108 bytes)
    val runtime = java.nio.file.Files.createTempDirectory("eui-exit").toFile
    dir.mkdirs()
    java.nio.file.Files.setPosixFilePermissions(runtime.toPath,
      java.nio.file.attribute.PosixFilePermissions.fromString("rwx------"))
    val log = new File(dir, "app.log")
    val source = "file://" + new File(QtOnDisplay.assets, "media/bars.webm").getAbsolutePath
    val pb = new ProcessBuilder((SpecApps.example ++ List("--demo=exit", "--end=" + how, "--src=" + source,
      "--assets=" + QtOnDisplay.assets, "--check=" + mark))*)
    pb.directory(dir)
    val env = pb.environment()
    env.clear()
    env.put("PATH", "/usr/bin:/bin")
    env.put("HOME", dir.getAbsolutePath)
    if (QtOnDisplay.quickRun) {
      env.put("DISPLAY", sys.env("DISPLAY"))
      env.put("QT_QPA_PLATFORM", "xcb")
      env.put("EVERYUI_QT_RENDERER", "quick")
    } else {
      env.put("QT_QPA_PLATFORM", "offscreen")
      env.put("EVERYUI_QT_RENDERER", "raster")
    }
    sys.env.get("QT_SCALE_FACTOR").foreach(env.put("QT_SCALE_FACTOR", _))
    env.put("DBUS_SESSION_BUS_ADDRESS", "unix:path=/nonexistent/everyui-qt-exit-spec-bus")
    List("XDG_CONFIG_HOME", "XDG_DATA_HOME", "XDG_CACHE_HOME").foreach(v => env.put(v, dir.getAbsolutePath))
    env.put("XDG_RUNTIME_DIR", runtime.getAbsolutePath)
    pb.redirectErrorStream(true)
    pb.redirectOutput(ProcessBuilder.Redirect.appendTo(log))
    val p = pb.start()
    try {
      val end = System.nanoTime() + 90L * 1000000000L
      while (p.isAlive && System.nanoTime() < end) Thread.sleep(100L)
      withClue("the app ended by " + how + " was still running after 90 s: ") { p.isAlive shouldBe false }
      val lines = new String(java.nio.file.Files.readAllBytes(log.toPath), "UTF-8").linesIterator.toList
      val crashed = Option(dir.listFiles()).toList.flatten.exists(_.getName.startsWith("hs_err"))
      (p.exitValue, lines, crashed, dir)
    } finally {
      if (p.isAlive) p.destroyForcibly()
      QtOnDisplay.stop(QtOnDisplay.holding("--check=" + mark))
      runtime.delete()
    }
  }

  private def clean(how: String, guarded: Option[Boolean], status: Int = 0): Unit = {
    val (code, lines, crashed, dir) = ended(how)
    withClue(lines.takeRight(30).mkString("the app's last words:\n", "\n", "\n")) {
      // (before its loop, the players are made and not yet playing)
      if (how != "early" && how != "throw") lines.exists(_.contains("exit players ready")) shouldBe true
      lines.exists(_.contains("exit ending " + how)) shouldBe true
      lines.filter(l => l.contains("SIGSEGV") || l.contains("Unhandled signal")) shouldBe Nil
      crashed shouldBe false
      code shouldBe status
      guarded.foreach(g => lines.exists(_.contains(guardSays)) shouldBe g)
    }
    // (kept where it failed, to read)
    def delete(f: File): Unit = {
      Option(f.listFiles()).toList.flatten.foreach(delete)
      f.delete()
    }
    delete(dir)
  }

  "An app with players" should {
    "end cleanly as it quits, Qt let go of with its players first" in {
      clean("quit", guarded = Some(false))
    }
    "end cleanly with System.exit on a thread of its own while its loop runs" in {
      // (the loop ended first and Qt let go of: on the JVM by its hook, on Scala Native by the layer's exit; either
      // guards the exit where the loop has not ended within three seconds)
      clean("exit", guarded = None)
    }
    "end cleanly with System.exit in a handler on the drawing thread, which never comes back to end Qt" in {
      clean("handler", guarded = Some(true))
    }
    "end cleanly with System.exit before its loop has run" in {
      // (on Scala Native the layer's exit lets Qt go there, on its thread; on the JVM its exit is guarded)
      clean("early", guarded = Some(!SpecApps.native))
    }
    "end cleanly as its setup throws, out of the program's main" in {
      // (on Scala Native main's return comes to the layer's exit, which lets Qt go on its thread, its loop not run; on the
      // JVM its exit is guarded. Either ends 1, as an uncaught exception ends a program)
      clean("throw", guarded = Some(!SpecApps.native), status = 1)
    }
  }
}

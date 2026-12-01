//> using scala 3.10.0
// Run: scala-cli run --server=false --classpath "$(cat desktop/out/classpath.txt)" qt/check/QtWindowsCheck.scala
// desktop/src/test/scala/everyui/window/WindowsHarness.scala desktop/src/test/scala/everyui/tray/PrivateBus.scala --
// <the linked everyui.qt.QtApp> (sbt desktop/desktopClasspath qt/nativeLink first), from the build's root; or, for the
// JVM edition, the command that launches it: java --enable-native-access=ALL-UNNAMED -Deveryui.qt.lib=<dir> -cp <the
// class path, sbt qtJvm/qtJvmClasspath> everyui.qt.QtApp (or a native image of it).
import everyui.window.WindowsHarness

import java.io.File

/** The Qt build's windows (`--demo=windows`), every one in one process, the same runs as the JavaFX desktop's WindowsSpec: on a bus of the
  * check's own (a fake panel's watcher, the tray read and its New window chosen), then on none (the lock file and the
  * socket), under Qt's offscreen platform; and a headless primary (a tray's) launched again, which shows nothing of
  * its own. Nothing reaches the person's bus, panel or display. Exits 1 on a failure. */
object QtWindowsCheck {
  def main(args: Array[String]): Unit = {
    val command = args.toList match {
      case binary :: Nil => List(new File(binary).getAbsolutePath)
      case launch => launch
    }
    var failed = 0
    for (headless <- List(false, true); bus <- List(true, false)) {
      println((if (headless) "a headless primary, " else "") +
        (if (bus) "on a session bus" else "with no bus: the lock file and the socket") + ":")
      val h = new WindowsHarness(command, new File(".").getAbsoluteFile, bus)
      def told(what: String, held: Boolean): Unit = {
        println((if (held) "  ok     " else "  FAILED ") + what)
        if (!held) failed += 1
      }
      try if (headless) h.headless(20.0)(told) else h.scenario(20.0)(told)
      finally {
        val log = h.logged
        val clean = h.stop()
        println((if (clean) "  ok     " else "  FAILED ") + "every process stopped")
        if (!clean) failed += 1
        if (failed > 0) log.linesIterator.take(60).foreach(l => println("    | " + l))
      }
    }
    for ((what, runs) <- List[(String, WindowsHarness => Double => ((String, Boolean) => Unit) => Unit)](
      ("windows closed, and the last ending the process", h => h.closing), ("the app kept going with none", h => h.kept))) {
      println(what + ":")
      val h = new WindowsHarness(command, new File(".").getAbsoluteFile, false)
      def told(what: String, held: Boolean): Unit = {
        println((if (held) "  ok     " else "  FAILED ") + what)
        if (!held) failed += 1
      }
      try runs(h)(20.0)(told)
      finally {
        val log = h.logged
        val clean = h.stop()
        println((if (clean) "  ok     " else "  FAILED ") + "every process stopped")
        if (!clean) failed += 1
        if (failed > 0) log.linesIterator.take(60).foreach(l => println("    | " + l))
      }
    }
    if (failed > 0) sys.exit(1)
  }
}

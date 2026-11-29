//> using scala 3.10.0
// Run: scala-cli run --server=false --classpath "$(cat desktop/out/classpath.txt)" qt/check/QtWindowsCheck.scala
// desktop/src/test/scala/everyui/window/WindowsHarness.scala desktop/src/test/scala/everyui/tray/PrivateBus.scala --
// <the linked everyui.qt.QtApp> (sbt desktop/desktopClasspath qt/nativeLink first), from the build's root.
import everyui.window.WindowsHarness

import java.io.File

/** The Qt build's windows (`--demo=windows`), the same run as the JavaFX desktop's WindowsSpec: on a bus of the
  * check's own (a fake panel's watcher, the tray read and its New window chosen), then on none (the lock file and the
  * socket), under Qt's offscreen platform. Nothing reaches the person's bus, panel or display. Exits 1 on a failure. */
object QtWindowsCheck {
  def main(args: Array[String]): Unit = {
    val binary = new File(args(0)).getAbsolutePath
    var failed = 0
    List(true, false).foreach { bus =>
      println((if (bus) "on a session bus" else "with no bus: the lock file and the socket") + ":")
      val h = new WindowsHarness(List(binary), new File(".").getAbsoluteFile, bus)
      try h.scenario(20.0) { (what, held) =>
        println((if (held) "  ok     " else "  FAILED ") + what)
        if (!held) failed += 1
      }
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

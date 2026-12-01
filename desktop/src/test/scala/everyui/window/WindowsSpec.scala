package everyui.window

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.File

/** The app's windows on the JavaFX desktop, every one in one process: the example's windows run as forked JVMs
  * (`WindowsHarness`), on a bus of the spec's own and on none (the lock file and the socket): launches again handed to
  * the primary, which opens their windows as its own, windows closed and the process ending with the last. */
class WindowsSpec extends AnyWordSpec with Matchers {
  // the test JVM loads the specs through a loader of its own, so its classpath is read off the loaders
  private def classpath: String = {
    var urls: List[String] = Nil
    var loader = getClass.getClassLoader
    while (loader != null) {
      loader match {
        case u: java.net.URLClassLoader => urls = urls ++ u.getURLs.toList.map(url => new File(url.toURI).getPath)
        case _ => ()
      }
      loader = loader.getParent
    }
    (urls :+ System.getProperty("java.class.path")).mkString(File.pathSeparator)
  }

  // each app a short JVM of its own: one collector thread and the quick compiler, as its few seconds need
  private def jvm: List[String] = List(System.getProperty("java.home") + "/bin/java", "-XX:+UseSerialGC",
    "-XX:TieredStopAtLevel=1", "-Dprism.order=sw",
    "-Djava.util.prefs.userRoot=/data/storage/everyui-scratch/tray/windows-prefs", "-cp", classpath,
    "everyui.desktop.DesktopApp")

  private def run(bus: Boolean, headless: Boolean = false, closing: Boolean = false, kept: Boolean = false,
                  maximized: Boolean = false): Unit = {
    val h = new WindowsHarness(jvm, new File(".").getAbsoluteFile, bus)
    var failed: List[String] = Nil
    val runs: Double => ((String, Boolean) => Unit) => Unit =
      if (headless) h.headless else if (closing) h.closing else if (kept) h.kept else if (maximized) h.maximized
      else h.scenario
    try runs(60.0) { (what, held) => if (!held) failed = failed :+ what }
    finally {
      val clean = h.stop()
      if (!clean) failed = failed :+ "every process stopped"
      if (failed.nonEmpty) info(h.logged.linesIterator.filter(_.contains("[windows]")).mkString("\n"))
    }
    failed shouldBe Nil
  }

  "A window's launch" should {
    "take only the app's own paths" in {
      List("/", "/w/3", "/a?b=1").forall(Windows.valid) shouldBe true
      List("", "w/3", "//evil.example/x", "https://evil.example", "/a\nb").exists(Windows.valid) shouldBe false
    }
    "name the primary on the bus from the app's id" in {
      val was = Windows.id
      Windows.id = "voidcraft"
      Windows.busName shouldBe "voidcraft.EveryUI"
      Windows.id = "com.example.9lives app"
      Windows.busName shouldBe "com.example._9lives_app.EveryUI"
      Windows.id = was
      Windows.idOf("Voidcraft Client") shouldBe "voidcraft-client"
      Windows.idOf("  ") shouldBe "everyui"
    }
  }

  "The example's windows" should {
    "elect a primary on the session bus, which alone shows the tray, and open every window in it" in run(bus = true)
    "elect one by the lock file and the socket where there is no bus, every window in it" in run(bus = false)
    "show nothing of a headless primary as a launch is handed to it, on the bus" in run(bus = true, headless = true)
    "and by the lock file" in run(bus = false, headless = true)
    "leave the others working as one closes, and end the process as the last does" in run(bus = false, closing = true)
    "go on with every window closed where the app keeps going" in run(bus = false, kept = true)
    "show its first window maximised with --maximized" in run(bus = false, maximized = true)
  }
}

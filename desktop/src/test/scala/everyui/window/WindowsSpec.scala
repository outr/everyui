package everyui.window

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.File

/** The app's windows on the JavaFX desktop: what a window is launched with, and the example's windows run as forked
  * JVMs (`WindowsHarness`), on a bus of the spec's own and on none (the lock file and the socket). */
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

  private def run(bus: Boolean, headless: Boolean = false): Unit = {
    val h = new WindowsHarness(jvm, new File(".").getAbsoluteFile, bus)
    var failed: List[String] = Nil
    try (if (headless) h.headless(60.0) else h.scenario(60.0)) { (what, held) => if (!held) failed = failed :+ what }
    finally {
      val clean = h.stop()
      if (!clean) failed = failed :+ "every process stopped"
      if (failed.nonEmpty) info(h.logged.linesIterator.filter(_.contains("[windows]")).mkString("\n"))
    }
    failed shouldBe Nil
  }

  "A window's launch" should {
    "carry the app's own arguments, less the launcher's, with its path, size and place" in {
      Windows.args = List("--demo=windows", "--size=800x600", "--path=/a", "--headless=1", "--new-window",
        "--theme=dark", "--walk=key:Tab", "--freeze=1.0")
      Windows.command(List("/bin/app"), "/w/2", Some((800, 600)), Some((132, 132))) shouldBe List("/bin/app",
        "--demo=windows", "--theme=dark", "--new-window", "--path=/w/2", "--size=800x600", "--position=132,132")
      Windows.command(List("java", "-cp", "x", "Main"), "", None, None) shouldBe List("java", "-cp", "x", "Main",
        "--demo=windows", "--theme=dark", "--new-window")
      Windows.args = Nil
    }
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
    "elect a primary on the session bus, which alone shows the tray, and hand it on as it ends" in run(bus = true)
    "elect one by the lock file and the socket where there is no bus" in run(bus = false)
    "show nothing of a headless primary as a launch is handed to it, on the bus" in run(bus = true, headless = true)
    "and by the lock file" in run(bus = false, headless = true)
  }
}

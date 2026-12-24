package everyui.qt

import everyui.component.{Container, VideoView}
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** A video that has ended goes on showing its last picture on Qt, as it does in a browser, on Android and on JavaFX: Qt
  * Multimedia empties its sink at the end, and the video's box went blank. The picture goes as the source does: none of
  * it is left under a source that has shown nothing yet, or under none. Under the renderer the run has. */
class QtVideoEndSpec extends AnyWordSpec with Matchers with OnQtThread {
  QtLayerSpec.started

  // bars.webm: 320 by 180, two seconds, no sound
  private lazy val bars: java.io.File = Iterator.iterate(new java.io.File("").getAbsoluteFile)(_.getParentFile)
    .takeWhile(_ != null).map(d => new java.io.File(d, "assets/media/bars.webm")).find(_.isFile)
    .getOrElse(sys.error("assets/media/bars.webm is not under the working directory"))

  private val ground = 0xff00ff

  // the part of the window that is not the ground under the video, which covers it all
  private def pictured(): Double = {
    val file = java.io.File.createTempFile("everyui-video-end", ".png")
    try {
      Abi.eui_screenshot(file.getAbsolutePath) shouldBe 0
      val px = Abi.eui_decode(java.nio.file.Files.readAllBytes(file.toPath), new Array[Int](2))
      px.count(p => (p & 0xffffff) != ground).toDouble / px.length
    } finally file.delete()
  }

  private def until(seconds: Double)(ok: => Boolean): Boolean = Progress.pumped(seconds, 50.0)(ok)

  // `f` given a video over the whole window (its own shape, so it fills it), played to its end once, and what it said
  private def ended(f: VideoView => Unit): Unit = {
    Abi.eui_window(0L, 400, 225, 1)
    val under = new Container
    under.size.width @= 400.0
    under.size.height @= 225.0
    under.backgroundColor @= everyui.Color.fromHex("#ff00ff")
    val video = new VideoView
    video.size.width @= 400.0
    video.size.height @= 225.0
    video.muted @= true
    var heard = List.empty[String]
    video.events(e => heard = heard :+ e)
    under.children += video
    everyui.ui.children += under
    try {
      withClue("the ground alone first: ") { until(5.0)(pictured() < 0.01) shouldBe true }
      video.source @= bars.toURI.toString
      withClue("playing: ") { until(15.0)(pictured() > 0.99) shouldBe true }
      withClue("to its end: ") { until(15.0)(heard.contains("ended") || heard.contains("error")) shouldBe true }
      heard should contain ("ended")
      heard should not contain "error"
      f(video)
    } finally {
      everyui.ui.children -= under
      under.dispose()
      Abi.eui_test_pump(100.0)
      Abi.eui_window(0L, 800, 600, 1)
    }
  }

  "A video on Qt" should {
    "go on showing its last picture once it has ended, and none as its source is taken away" in ended { video =>
      // (what empties the sink may come after the end is said)
      Abi.eui_test_pump(500.0)
      withClue("ended: ") { pictured() should be > 0.99 }
      video.source @= ""
      Abi.eui_test_pump(200.0)
      withClue("no source: ") { pictured() should be < 0.01 }
    }

    "show nothing of a video that has ended under another source" in ended { video =>
      Abi.eui_test_pump(500.0)
      withClue("ended: ") { pictured() should be > 0.99 }
      video.source @= "file:///nonexistent/everyui-no-such-video.webm"
      Abi.eui_test_pump(200.0)
      withClue("another source: ") { pictured() should be < 0.01 }
    }
  }
}

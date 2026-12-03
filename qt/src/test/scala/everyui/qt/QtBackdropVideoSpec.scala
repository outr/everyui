package everyui.qt

import everyui.component.{Backdrop, VideoView}
import everyui.render.Platform
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** A theme's background video plays on Qt (Voidcraft's desktop audit, item 1: `Platform.backdropVideo` was false, so a
  * `Backdrop` showed only its picture): through Qt Multimedia, which the build has here, muted, looping, covering its box
  * at its own proportions in the picture's place once it plays, and resting while the window is away, playing on as it
  * comes back. Under the renderer the run has (qt/quickTest runs it under the quick one). */
class QtBackdropVideoSpec extends AnyWordSpec with Matchers with OnQtThread {
  QtLayerSpec.started

  // bars.webm: 320 by 180, two seconds, no sound
  private lazy val bars: java.io.File = Iterator.iterate(new java.io.File("").getAbsoluteFile)(_.getParentFile)
    .takeWhile(_ != null).map(d => new java.io.File(d, "assets/media/bars.webm")).find(_.isFile)
    .getOrElse(sys.error("assets/media/bars.webm is not under the working directory"))

  private val magenta = "data:image/svg+xml;base64," + java.util.Base64.getEncoder.encodeToString(
    """<svg xmlns="http://www.w3.org/2000/svg" width="40" height="30"><rect width="40" height="30" fill="#ff00ff"/></svg>"""
      .getBytes("UTF-8"))

  // the window's pixels (RGB) and the screen's pixels to one of the window's
  private def window(): (Array[Int], Double) = {
    val file = java.io.File.createTempFile("everyui-backdrop", ".png")
    try {
      Abi.eui_screenshot(file.getAbsolutePath) shouldBe 0
      val size = new Array[Int](2)
      (Abi.eui_decode(java.nio.file.Files.readAllBytes(file.toPath), size).map(_ & 0xffffff), size(0) / 400.0)
    } finally file.delete()
  }
  private def magentaShare(): Double = {
    val (px, _) = window()
    px.count(_ == 0xff00ff).toDouble / px.length
  }

  /** The loop pumped until `ok` holds, for up to `seconds`; whether it did. */
  private def until(seconds: Double)(ok: => Boolean): Boolean = {
    val end = System.nanoTime() + (seconds * 1e9).toLong
    while (!ok && System.nanoTime() < end) Abi.eui_test_pump(50.0)
    ok
  }

  "A backdrop's video on Qt" should {
    "be played here, where the build has Qt Multimedia" in {
      Platform.backdropVideo() shouldBe true
    }

    "take the picture's place once it plays, muted, looping and covering the box, and rest while the window is away" in {
      Abi.eui_window(0L, 400, 300, 1)
      val backdrop = new Backdrop
      backdrop.size.width @= 400.0
      backdrop.size.height @= 300.0
      backdrop.source @= magenta
      everyui.ui.children += backdrop
      try {
        withClue("the picture first: ") { until(5.0)(magentaShare() > 0.95) shouldBe true }
        backdrop.videoSource @= bars.toURI.toString
        withClue("the video up: ") { until(15.0)(backdrop.videoShown()) shouldBe true }
        backdrop.videoFailed() shouldBe false
        val video = backdrop.children().collectFirst { case v: VideoView => v }.get
        video.muted() shouldBe true
        video.loop() shouldBe true
        // covering 400 by 300 at 16:9, centred: 533⅓ by 300, half of its overflow each side
        video.size.width() shouldBe (1600.0 / 3.0) +- 0.5
        video.size.height() shouldBe 300.0 +- 0.5
        video.position.left() shouldBe ((400.0 - 1600.0 / 3.0) / 2.0) +- 0.5
        withClue("the video drawn over the whole box in the picture's place: ") {
          until(3.0)(magentaShare() < 0.01) shouldBe true
        }
        // past its two seconds it plays on from its start, never ended
        var ended = false
        video.events(e => if (e == "ended" || e == "error") ended = true)
        val start = System.nanoTime()
        var wrapped = false
        var last = video.playhead()
        while (System.nanoTime() - start < 3.5e9) {
          Abi.eui_test_pump(50.0)
          if (video.playhead() + 0.5 < last) wrapped = true
          last = video.playhead()
        }
        withClue("looped: ") { wrapped shouldBe true }
        ended shouldBe false
        backdrop.videoShown() shouldBe true

        // the window away: paused where it stands, then on again as it comes back
        Platform.away()
        video.playing() shouldBe false
        Abi.eui_test_pump(300.0)
        val held = video.playhead()
        Abi.eui_test_pump(700.0)
        withClue("still while away: ") { video.playhead() shouldBe held +- 0.05 }
        Platform.resumed()
        video.playing() shouldBe true
        withClue("moving again: ") { until(3.0)(math.abs(video.playhead() - held) > 0.2) shouldBe true }
      } finally {
        everyui.ui.children -= backdrop
        backdrop.dispose()
        Abi.eui_test_pump(100.0)
        Abi.eui_window(0L, 800, 600, 1)
      }
    }
  }
}

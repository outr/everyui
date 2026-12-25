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
    Progress.pumped(seconds, 50.0)(ok)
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
        // (3.5 s of playing counted as the process was given the CPU, `Progress`: a starved machine plays slower)
        val playing = Progress.own(0.05)
        var wrapped = false
        var last = video.playhead()
        while (!playing.over(3.5)) {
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

    "leave its player's clock running neither while it rests nor once it is let go, playing or resting" in {
      // Qt Multimedia's FFmpeg player kept its position's timer (an unnamed QTimer, 20 times a second) running where it
      // was given another source while it played, as a backdrop let go was, and the player itself waited for its
      // widget's deferred deletion, which the specs' pumped loop never reaches: QtIdleSpec, run after this spec, heard it.
      // (Its clock alone: a view a spec before this one left showing looks twice a second whether it still is,
      // MediaSupport's watch, which this window's being away does not rest)
      def timers(ms: Double): List[String] = {
        Abi.eui_test_pump(300.0)
        Abi.eui_audit(1)
        Abi.eui_audit_report()
        Abi.eui_test_pump(ms)
        val events = Abi.eui_audit_report().split('\n').toList.filter(_.nonEmpty).drop(1)
        Abi.eui_audit(0)
        events.filter(_.endsWith(" timer QTimer"))
      }
      val made = scala.collection.mutable.ListBuffer.empty[Backdrop]
      def playing(): VideoView = {
        val backdrop = new Backdrop
        made += backdrop
        backdrop.size.width @= 400.0
        backdrop.size.height @= 300.0
        backdrop.source @= magenta
        backdrop.videoSource @= bars.toURI.toString
        everyui.ui.children += backdrop
        withClue("the video up: ") { until(15.0)(backdrop.videoShown()) shouldBe true }
        backdrop.children().collectFirst { case v: VideoView => v }.get
      }
      def letGo(): Unit = {
        made.foreach { backdrop =>
          everyui.ui.children -= backdrop
          backdrop.dispose()
        }
        made.clear()
      }
      Abi.eui_window(0L, 400, 300, 1)
      try {
        playing()
        withClue("playing, its clock is heard: ") { timers(500.0) should not be empty }
        letGo()
        withClue("let go as it played: ") { timers(1500.0) shouldBe Nil }

        val video = playing()
        Platform.away()
        try {
          video.playing() shouldBe false
          withClue("resting while the window is away: ") { timers(1500.0) shouldBe Nil }
          letGo()
          withClue("let go as it rested: ") { timers(1500.0) shouldBe Nil }
        } finally Platform.resumed()
        withClue("the window back, nothing to play: ") { timers(1000.0) shouldBe Nil }

        // paused as it comes round: the loop told by the player's thread while this one hears nothing, and the window
        // gone away before it is heard
        val round = playing()
        withClue("well into its two seconds: ") { until(10.0)(round.playhead() > 1.0) shouldBe true }
        Thread.sleep(1500)
        Platform.away()
        try withClue("resting, a loop heard after: ") { timers(1500.0) shouldBe Nil }
        finally Platform.resumed()
        withClue("moving again: ") { timers(500.0) should not be empty }
      } finally {
        letGo()
        Abi.eui_window(0L, 800, 600, 1)
      }
    }
  }
}

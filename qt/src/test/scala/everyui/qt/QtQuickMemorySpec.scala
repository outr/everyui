package everyui.qt

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.File

/** What the quick renderer costs in memory over raster's, on Voidcraft's window while an agent works (the example's
  * `--demo=agentwork`: a photo under translucent panels, spinners, rings and a ticking time, 1100 by 800, on an X
  * display of its own, QtOnDisplay), read twice, six seconds apart, with everything moving (DESIGN.md: "The quick
  * renderer's memory"). Under quick, what EveryUI holds: the textures and layers (the GPU's), about a window's worth;
  * and the pictures its items still hold on the CPU, each let go once it is in its texture (the photo was held twice,
  * scaled for its texture beside the node's own). On Scala Native, the process's private dirty memory (its heaps, the
  * GPU driver's, not the libraries' pages it shares): quick's over raster's, its scene graph's GL context on its render
  * thread and the driver's buffers for its batches, within its budget, and neither renderer's growing as it runs. (On
  * the JVM its heap, collected as it likes, says more of that than the renderer does: there, what EveryUI holds alone.) */
class QtQuickMemorySpec extends AnyWordSpec with Matchers {
  private val walk = List("wait:8", "memory", "audit", "wait:6", "memory", "audit", "quit").mkString(";")
  private val window = 1100.0 * 800.0 * 4 / 1024   // KB, at four bytes a pixel

  private def number(line: String, pattern: String): Double =
    pattern.r.findFirstMatchIn(line).map(_.group(1).toDouble).getOrElse(-1.0)

  // each renderer's run: its private dirty memory (kB) at each reading, and its audits
  private lazy val runs: Map[String, (List[Double], List[String])] = QtOnDisplay.renderers.map { renderer =>
    val dir = new File("target/everyui-qt-quick-memory/" + renderer).getAbsoluteFile
    val ran = QtOnDisplay.run(SpecApps.example, Seq("--demo=agentwork", "--size=1100x800",
      "--assets=" + QtOnDisplay.assets), walk, "1", dir, seconds = 120, renderer = renderer)
    withClue(ran.lines.takeRight(30).mkString("\n")) { ran.code shouldBe 0 }
    val measured = ran.lines.filter(_.contains("[measure]"))
    renderer -> (measured.filter(_.contains(" rss ")).map(number(_, "dirty ([0-9]+) kB")),
      measured.filterNot(_.contains(" rss ")))
  }.toMap

  "Voidcraft's window while an agent works" should {
    "hold about a window's worth of textures and layers under the quick renderer, and no picture twice" in {
      val (_, audits) = runs("quick")
      withClue(audits.mkString("\n")) {
        audits.size shouldBe 2
        val held = audits.map(a => number(a, "holding [0-9]+ textures of ([0-9]+) KB") + number(a, "layers of ([0-9]+) KB$"))
        val pictures = audits.map(number(_, "pictures of ([0-9]+) KB"))
        info(s"textures and layers ${held.mkString(" then ")} KB, pictures ${pictures.mkString(" then ")} KB")
        // the photo, the size of the window, and the words, the rings and the badge
        held.foreach(_ should (be > 0.0 and be < 1.5 * window))
        held(1) should be <= held.head + 256.0
        // what waits for a texture as a frame is made, and the shadows: none here once each is in its texture (3,438 KB
        // before, the photo scaled for its texture and held again)
        pictures.foreach(_ should (be >= 0.0 and be < 1024.0))
      }
    }

    "cost no more than its GL context over raster under the quick renderer, and grow under neither" in {
      assume(SpecApps.native, "the JVM's heap says more of its private memory than the renderer does")
      val (quick, _) = runs("quick")
      val (raster, _) = runs("raster")
      withClue(s"private dirty: raster ${raster.mkString(" then ")} kB, quick ${quick.mkString(" then ")} kB\n") {
        info(s"private dirty: raster ${raster.mkString(" then ")} kB, quick ${quick.mkString(" then ")} kB")
        quick.size shouldBe 2
        raster.size shouldBe 2
        (quick ++ raster).foreach(_ should be > 0.0)
        // quick over raster: 37 MB measured here (Mesa's llvmpipe on Xvfb), 58 MB with NVIDIA's driver under KWin;
        // and as it runs, each reading after the first no more than a little over it (glibc's free pages handed back)
        (quick.max - raster.max) should be < 1024.0 * 64.0
        quick(1) should be < quick.head + 1024.0 * 16.0
        raster(1) should be < raster.head + 1024.0 * 16.0
      }
    }
  }
}

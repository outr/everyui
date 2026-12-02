package everyui.qt

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.File

/** A long conversation's memory under each renderer (the example's `--demo=chatperf`, 300 entries of a coding agent's
  * transcript, 1100 by 800, on an X display of its own, QtOnDisplay): its process's RSS, and under the quick renderer the
  * textures it holds (the pictures of words, pictures and shadows it made, and its layers'), read as it opens at its
  * newest entry and once scrolled up through it. The transcript makes rows only for what is in view (VirtualList), and
  * an item's textures go with its node, so what quick holds is about what one window shows, however long the
  * conversation: a texture for each paragraph needs no glyph atlas. */
class QtTranscriptMemorySpec extends AnyWordSpec with Matchers {
  private val walk = List("until:chatperf complete:180", "wait:1", "memory", "audit", "wheel:-90:400", "wait:2",
    "memory", "audit", "quit").mkString(";")

  private def number(line: String, pattern: String): Double =
    pattern.r.findFirstMatchIn(line).map(_.group(1).toDouble).getOrElse(-1.0)

  // each renderer's run: its RSS (kB) as it opens and once scrolled, and its audits
  private lazy val runs: Map[String, (List[Double], List[String])] = QtOnDisplay.renderers.map { renderer =>
    val dir = new File("target/everyui-qt-transcript-memory/" + renderer).getAbsoluteFile
    val ran = QtOnDisplay.run(SpecApps.example, Seq("--demo=chatperf", "--n=300", "--size=1100x800",
      "--assets=" + QtOnDisplay.assets), walk, "1", dir, seconds = 300, renderer = renderer)
    withClue(ran.lines.takeRight(30).mkString("\n")) { ran.code shouldBe 0 }
    val measured = ran.lines.filter(_.contains("[measure]"))
    renderer -> (measured.filter(_.contains(" rss ")).map(number(_, "rss ([0-9]+) kB")),
      measured.filterNot(_.contains(" rss ")))
  }.toMap

  "A long conversation" should {
    "hold about a window's worth of textures under the quick renderer, opened and scrolled through" in {
      val (rss, audits) = runs("quick")
      val (rasterRss, _) = runs("raster")
      withClue(audits.mkString("\n")) {
        audits.size shouldBe 2
        val held = audits.map(a => number(a, "holding [0-9]+ textures of ([0-9]+) KB") + number(a, "layers of ([0-9]+) KB$"))
        info(s"RSS: raster ${rasterRss.mkString(" then ")} kB, quick ${rss.mkString(" then ")} kB; quick's textures " +
          s"and layers ${held.mkString(" then ")} KB")
        // the window, 1100 by 800, four bytes a pixel, is 3,438 KB: no more than twice that, and no more as it scrolls
        held.foreach(_ should (be > 0.0 and be < 2 * 1100.0 * 800.0 * 4 / 1024))
        held(1) should be < held.head * 1.5 + 1024.0
      }
    }
  }
}

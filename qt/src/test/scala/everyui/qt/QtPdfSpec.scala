package everyui.qt

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.File

/** A PdfView on Qt PDF (everyui-qt-media), under each renderer: the example's `demo=pdf` (the sample PDF,
  * `everyui.app.SamplePdf`, in a PdfView at (20, 20), 860 by 600, its bar 44 high) on an X display of the spec's own
  * (QtOnDisplay). Its page count; its first page's red square where the fit to the width puts it, by its pixels; a zoom
  * of a half, the first two pages' squares where it puts them; the third page gone to; a damaged file said to be one;
  * and every word selected, the selection's words and its colour over the pages. A walk waits on what the screen shows
  * (`shows:`), the demo having said what it logs as it opens, before the walk begins. */
class QtPdfSpec extends AnyWordSpec with Matchers {
  QtLayerSpec.started

  private val colours = everyui.app.SamplePdf.colours.map(Integer.parseInt(_, 16))
  private def close(c: Int, rgb: Int, by: Int): Boolean =
    List(16, 8, 0).forall(s => math.abs(((c >> s) & 0xff) - ((rgb >> s) & 0xff)) <= by)

  for (renderer <- QtOnDisplay.renderers) {
    s"A PdfView under the $renderer renderer" should {
      lazy val base = new File("target/everyui-qt-pdf-spec/" + renderer).getAbsoluteFile
      def run(name: String, args: Seq[String], steps: List[String]): (QtOnDisplay.Ran, File) = {
        val dir = new File(base, name)
        val shot = new File(dir, "shot.png")
        shot.delete()
        val ran = QtOnDisplay.run(SpecApps.example, Seq("--demo=pdf", "--size=900x640") ++ args,
          (steps ++ List("screen:" + shot, "quit")).mkString(";"), "1", dir, renderer = renderer)
        (ran, shot)
      }
      def clean(ran: QtOnDisplay.Ran): Unit = withClue(ran.lines.takeRight(40).mkString("\n")) {
        ran.code shouldBe 0
        ran.lines.exists(l => l.contains("[walk] shows ran out") || l.contains("[walk] until ran out")) shouldBe false
      }
      def count(shot: File, rgb: Int, by: Int): Int = QtOnDisplay.decode(shot)._1.count(c => close(c, rgb, by))

      // fitted to the width: 4.14 units to a point, the first page's square from (119, 163) to (781, 825)
      lazy val fitted = run("fitted", Nil, List("shows:450:300:" + everyui.app.SamplePdf.colours.head + ":40:90"))
      "say how many pages the PDF has" in {
        clean(fitted._1)
        fitted._1.lines.exists(_.contains("pdf pages 3")) shouldBe true
      }
      "draw the first page's square, fitted to the width" in {
        clean(fitted._1)
        count(fitted._2, colours.head, 40) should be > 600 * 400
      }
      // a zoom of a half: two-thirds of a unit to a point, the first page's square from (397, 93) to (504, 200) and the
      // second's from (397, 305) to (504, 412), the grey ground either side
      lazy val zoomed = run("zoomed", Seq("--zoom=0.5"), List("shows:450:150:" +
        everyui.app.SamplePdf.colours.head + ":40:90", "shows:450:360:" + everyui.app.SamplePdf.colours(1) + ":40:90"))
      "zoom, the pages smaller and side by side with the ground" in {
        clean(zoomed._1)
        val (px, w, _) = QtOnDisplay.decode(zoomed._2)
        def at(x: Int, y: Int): Int = px(y * w + x)
        close(at(300, 150), 0x525659, 8) shouldBe true
        count(zoomed._2, colours.head, 40) should (be > 90 * 90 and be < 120 * 120)
        count(zoomed._2, colours(1), 40) should (be > 90 * 90 and be < 120 * 120)
      }
      // the third page at the top: its square from (119, 155) down
      lazy val paged = run("paged", Seq("--page=2"), List("shows:450:300:" +
        everyui.app.SamplePdf.colours(2) + ":40:90"))
      "go to a page, and say it is the one at the top" in {
        clean(paged._1)
        count(paged._2, colours(2), 40) should be > 600 * 400
        count(paged._2, colours.head, 40) shouldBe 0
      }
      lazy val damaged = run("damaged", Seq("--file=damaged"), List("wait:3"))
      "say a damaged file cannot be shown, and draw no page" in {
        clean(damaged._1)
        damaged._1.lines.exists(_.contains("pdf problem This PDF is damaged and can't be shown.")) shouldBe true
        damaged._1.lines.exists(_.contains("pdf pages")) shouldBe false
        colours.map(c => count(damaged._2, c, 40)).sum shouldBe 0
      }
      lazy val selected = run("selected", Seq("--zoom=0.5", "--select=1"),
        List("shows:450:150:" + everyui.app.SamplePdf.colours.head + ":40:90", "wait:2"))
      "select every word, read by Qt PDF, and mark them" in {
        clean(selected._1)
        val said = selected._1.lines.filter(_.contains("pdf selection ")).lastOption.getOrElse("")
        said should include("EveryUI page 1|Select me 1|EveryUI page 2|Select me 2")
        // the selection's colour (#3d7eff at 35%) over white: the first two pages' words
        count(selected._2, 0xbbd2ff, 24) should be > 200
      }
    }
  }
}

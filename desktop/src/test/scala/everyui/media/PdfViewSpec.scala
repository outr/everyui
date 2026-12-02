package everyui.media

import everyui.app.SamplePdf
import everyui.render.Host
import everyui.{FxSpec, ui}
import javafx.scene.image.WritableImage

/** A PdfView on the JavaFX desktop (Apache PDFBox): the sample PDF (`SamplePdf`) in a view at (20, 20), 860 by 600, its
  * bar 44 high. Its page count; its first page's red square where the fit to the width puts it, by its pixels; a zoom
  * of a half, the first two pages' squares where it puts them and the ground between; the third page gone to; a
  * damaged file said to be one; and every word selected, read by PDFBox, the selection's words and its colour. */
class PdfViewSpec extends FxSpec {
  private val colours = SamplePdf.colours.map(Integer.parseInt(_, 16))
  private def close(c: Int, rgb: Int, by: Int): Boolean =
    List(16, 8, 0).forall(s => math.abs(((c >> s) & 0xff) - ((rgb >> s) & 0xff)) <= by)

  private def view(bytes: Array[Byte]): PdfView = fx {
    ui.children.clear()
    val v = new PdfView
    v.position.left @= 20.0
    v.position.top @= 20.0
    v.size.width @= 860.0
    v.size.height @= 600.0
    ui.children += v
    v.source @= Some(PdfSource.Bytes(bytes))
    v
  }

  private def pixels(): (Array[Int], Int) = fx {
    val w = Host.scene.getWidth.toInt
    val h = Host.scene.getHeight.toInt
    val image = Host.scene.snapshot(new WritableImage(w, h))
    val out = new Array[Int](w * h)
    image.getPixelReader.getPixels(0, 0, w, h, javafx.scene.image.PixelFormat.getIntArgbInstance, out, 0, w)
    (out, w)
  }
  private def at(x: Int, y: Int): Int = { val (p, w) = pixels(); p(y * w + x) }
  private def count(rgb: Int, by: Int): Int = pixels()._1.count(c => close(c, rgb, by))
  private def shows(x: Int, y: Int, rgb: Int): Boolean = waiting(30000L, 100L)(close(at(x, y), rgb, 40))

  "A PdfView on the desktop" should {
    "say how many pages the PDF has" in {
      val v = view(SamplePdf.bytes)
      eventually(v.pageCount() == 3) shouldBe true
      fx(v.page()) shouldBe 0
      fx(v.problem()) shouldBe None
    }
    "draw the first page's square, fitted to the width" in {
      view(SamplePdf.bytes)
      // 4.14 units to a point: the square from (119, 163) on
      shows(450, 300, colours.head) shouldBe true
      count(colours.head, 40) should be > 600 * 400
    }
    "zoom, the pages smaller and side by side with the ground" in {
      val v = view(SamplePdf.bytes)
      eventually(v.pageCount() == 3) shouldBe true
      fx(v.zoom @= 0.5)
      fx(v.fit()) shouldBe PdfFit.Zoom
      // two-thirds of a unit to a point: the squares from (397, 93) and (397, 305), 107 across
      shows(450, 150, colours.head) shouldBe true
      shows(450, 360, colours(1)) shouldBe true
      close(at(300, 150), 0x525659, 8) shouldBe true
      count(colours.head, 40) should (be > 90 * 90 and be < 120 * 120)
    }
    "go to a page, and say it is the one at the top" in {
      val v = view(SamplePdf.bytes)
      eventually(v.pageCount() == 3) shouldBe true
      fx(v.page @= 2)
      shows(450, 300, colours(2)) shouldBe true
      fx(v.page()) shouldBe 2
      count(colours.head, 40) shouldBe 0
      fx(v.previous())
      fx(v.page()) shouldBe 1
    }
    "say a damaged file cannot be shown, and draw no page" in {
      val v = view(SamplePdf.damaged)
      eventually(v.problem().nonEmpty) shouldBe true
      fx(v.problem().get) shouldBe a[PdfProblem.Damaged]
      fx(v.pageCount()) shouldBe 0
      colours.map(c => count(c, 40)).sum shouldBe 0
    }
    "select every word, read by PDFBox, and mark them" in {
      val v = view(SamplePdf.bytes)
      eventually(v.pageCount() == 3) shouldBe true
      fx(v.zoom @= 0.5)
      fx(v.selectAll())
      eventually(v.selection().nonEmpty) shouldBe true
      fx(v.selection()).replace("\n", "|") should include("EveryUI page 1|Select me 1|EveryUI page 2|Select me 2")
      waiting(10000L, 100L)(count(0xbbd2ff, 24) > 200) shouldBe true
    }
  }
}

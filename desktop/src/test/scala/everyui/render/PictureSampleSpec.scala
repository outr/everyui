package everyui.render

import everyui.MemoryPressure
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** Android's pictures decoded at a fraction of their size (PictureSample: BitmapFactory's inSampleSize), no smaller
  * than the view draws them and no larger than twice the screen or 16 megapixels; and Android's trim levels as EveryUI's
  * memory pressure (TrimPressure). Both plain Scala of the Android backend's, checked here. */
class PictureSampleSpec extends AnyWordSpec with Matchers {
  "PictureSample" should {
    "decode a picture no larger than the screen's cap needs as it is" in {
      PictureSample.of(1920, 1080, 0, 0, PictureSample.side(1080, 2400)) shouldBe 1
      PictureSample.of(0, 0, 0, 0, 4800) shouldBe 1
    }
    "halve a large photo until its longer side is within twice the screen's longer side" in {
      val side = PictureSample.side(1080, 2400)
      side shouldBe 4800
      PictureSample.of(12000, 8000, 0, 0, side) shouldBe 4
    }
    "keep a picture no smaller than the view it is drawn in" in {
      // a 4000 by 3000 photo in a 300 by 300 avatar: 1/8 is 500 by 375, 1/16 would be 250 by 187
      PictureSample.of(4000, 3000, 300, 300, 4800) shouldBe 8
      // a view larger than the picture: whole
      PictureSample.of(800, 600, 1600, 1200, 4800) shouldBe 1
    }
    "cap the pixels, so no picture reaches what Canvas refuses to draw" in {
      // a 20000 by 1000 panorama is within a 20000 side, not within 16 megapixels at 1/1
      PictureSample.of(20000, 1000, 0, 0, 20000) shouldBe 2
      val s = PictureSample.of(8000, 8000, 8000, 8000, 8000)
      (8000L / s) * (8000L / s) should be <= PictureSample.mostPixels
    }
    "never cap the side below 2048" in {
      PictureSample.side(320, 240) shouldBe 2048
    }
  }

  "TrimPressure" should {
    "take the levels for a running app, out of sight or in the background as moderate" in {
      List(TrimPressure.RunningModerate, TrimPressure.RunningLow, TrimPressure.Background)
        .map(TrimPressure.of) shouldBe List.fill(3)(Some(MemoryPressure.Moderate))
    }
    "take running critical, moderate and complete as critical" in {
      List(TrimPressure.RunningCritical, TrimPressure.Moderate, TrimPressure.Complete).map(TrimPressure.of) shouldBe
        List.fill(3)(Some(MemoryPressure.Critical))
    }
    "take nothing below as no pressure" in {
      TrimPressure.of(0) shouldBe None
      TrimPressure.of(TrimPressure.UiHidden) shouldBe None
    }
  }
}

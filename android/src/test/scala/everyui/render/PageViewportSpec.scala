package everyui.render

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

class PageViewportSpec extends AnyWordSpec with Matchers {
  "A page's viewport" should {
    "let it be drawn larger where it is laid out in its view's width" in {
      Seq("", "width=device-width", "width=device-width, initial-scale=1", "width = device-width; initial-scale = 1.0",
        "WIDTH=Device-Width,initial-scale=1,viewport-fit=cover", "width=device-width initial-scale=0.5",
        "width=device-width, initial-scale=1, maximum-scale=5, user-scalable=yes",
        "width=device-width, minimum-scale=1, user-scalable=1").foreach { content =>
        withClue(content + ": ") { PageViewport.fits(content) shouldBe true }
      }
    }

    "leave it as it is where the engine would draw it at another size" in {
      Seq("width=1024", "initial-scale=1", "width=device-width, initial-scale=2", "width=device-width, user-scalable=no",
        "width=device-width, initial-scale=1, maximum-scale=1", "width=device-width, user-scalable=0",
        "width=device-width, height=600").foreach { content =>
        withClue(content + ": ") { PageViewport.fits(content) shouldBe false }
      }
    }
  }

  "What a page answers of it" should {
    "be read from the script's JSON, and fit nothing where the page is gone" in {
      PageViewport.unquoted("\"width=device-width\"") shouldBe "width=device-width"
      PageViewport.fits(PageViewport.unquoted("\"\"")) shouldBe true
      PageViewport.fits(PageViewport.unquoted("\"width=device-width,\\n  initial-scale=1\"")) shouldBe true
      PageViewport.fits(PageViewport.unquoted("null")) shouldBe false
      PageViewport.fits(PageViewport.unquoted(null)) shouldBe false
    }
  }

  "An app drawn at a size" should {
    "have its pages drawn as large above 1, and as they were at 1 and under" in {
      PageViewport.larger(1.5) shouldBe 1.5
      PageViewport.larger(1.0) shouldBe 1.0
      PageViewport.larger(0.8) shouldBe 1.0
    }
  }
}

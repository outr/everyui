package everyui.image

import everyui.FxSpec
import everyui.component.ImageView
import everyui.file.{Files, HeldBytes}
import everyui.render.{Platform, RichFlow}

/** A picture shown from bytes held in memory (`Files.source` with `inMemory`): a short address, no file, drawn by an
  * `ImageView` and a run of words, an SVG by its type, and shown no more once released; a source without it is a file as
  * it was. */
class MemoryPictureSpec extends FxSpec {
  private val png = java.util.Base64.getDecoder.decode(
    "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==")
  private val svg = """<svg xmlns="http://www.w3.org/2000/svg" width="12" height="8"><rect width="12" height="8"/></svg>"""

  // the natural size `address` loads at
  private def size(address: String): (Double, Double) = {
    var got: Option[(Double, Double)] = None
    fx(Platform.loadImage(address, (w, h) => got = Some((w, h))))
    eventually(got.nonEmpty) shouldBe true
    got.get
  }

  "A picture held in memory" should {
    "load from a short address with no file, until it is released" in {
      val address = fx(Files.source(png, "image/png", inMemory = true))
      address should startWith(HeldBytes.scheme)
      address.length should be < 30
      Image.scheme(address) shouldBe true
      Files.sizeOf(address) shouldBe Some(png.length.toLong)
      Files.typeOf(address) shouldBe Some("image/png")
      size(address) shouldBe (1.0, 1.0)
      fx(RichFlow.picture(address).getWidth) shouldBe 1.0
      fx(Files.release(address))
      HeldBytes(address) shouldBe None
      size(address) shouldBe (0.0, 0.0)
      fx(RichFlow.picture(address).isError) shouldBe true
    }
    "have an address of its own each time" in {
      val (a, b) = fx((Files.source(png, "image/png", inMemory = true), Files.source(png, "image/png", inMemory = true)))
      a should not be b
      fx(Files.release(a))
      size(b) shouldBe (1.0, 1.0)
      fx(Files.release(b))
    }
    "be an SVG by its type" in {
      val address = fx(Files.source(svg.getBytes("UTF-8"), "image/svg+xml", inMemory = true))
      size(address) shouldBe (12.0, 8.0)
      fx(Files.release(address))
    }
    "be a picture's alone, any other type shown from a file as it was" in {
      fx(Files.source(Array[Byte](1), "text/html", inMemory = true)) shouldBe ""
      val file = fx(Files.source(png, "image/png"))
      file should startWith("file:")
      fx(Files.release(file))
    }
    "be shown by a view from its bytes, let go with the view" in {
      val view = fx {
        val v = new ImageView
        v.showBytes(png, "image/png", inMemory = true)
        v
      }
      eventually(view.image().source.nonEmpty) shouldBe true
      val address = fx(view.image().source)
      HeldBytes(address).nonEmpty shouldBe true
      fx(view.dispose())
      HeldBytes(address) shouldBe None
    }
  }
}

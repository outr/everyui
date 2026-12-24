package everyui.qt

import everyui.file.{Files, HeldBytes}
import everyui.render.{FileAccess, Platform}
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** A picture shown from bytes held in memory on Qt (`Files.source` with `inMemory`): decoded by the layer from the bytes,
  * again where its cache let the picture go, and gone from it once released; and a bitmap pasted, which comes that way
  * and is never a file. On both editions. */
class QtMemoryPictureSpec extends AnyWordSpec with Matchers with OnQtThread {
  QtLayerSpec.started

  private val encoded =
    "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg=="
  private val png = java.util.Base64.getDecoder.decode(encoded)
  private val svg = """<svg xmlns="http://www.w3.org/2000/svg" width="12" height="8"><rect width="12" height="8"/></svg>"""

  // the natural size `address` loads at
  private def size(address: String): (Double, Double) = {
    var got: Option[(Double, Double)] = None
    Platform.loadImage(address, (w, h) => got = Some((w, h)))
    Progress.pumped(10.0)(got.nonEmpty) shouldBe true
    got.get
  }
  // whether the layer has a picture by that name
  private def kept(address: String): Boolean = Abi.eui_image_size(address, new Array[Double](2)) == 0

  "A picture held in memory" should {
    "load from its address, again once the layer let it go, and no more once released" in {
      val address = Files.source(png, "image/png", inMemory = true)
      address should startWith(HeldBytes.scheme)
      size(address) shouldBe (1.0, 1.0)
      kept(address) shouldBe true
      Abi.eui_image_add(address, Array.emptyByteArray)
      kept(address) shouldBe false
      size(address) shouldBe (1.0, 1.0)
      Files.release(address)
      kept(address) shouldBe false
      size(address) shouldBe (0.0, 0.0)
    }
    "leave nothing in the layer where it is released while it is decoded" in {
      val address = Files.source(png, "image/png", inMemory = true)
      var got: Option[(Double, Double)] = None
      Platform.loadImage(address, (w, h) => got = Some((w, h)))
      Files.release(address)
      Progress.pumped(10.0)(got.nonEmpty) shouldBe true
      got shouldBe Some((0.0, 0.0))
      kept(address) shouldBe false
    }
    "be an SVG, let go as the others are" in {
      val address = Files.source(svg.getBytes("UTF-8"), "image/svg+xml", inMemory = true)
      size(address) shouldBe (12.0, 8.0)
      Files.release(address)
      kept(address) shouldBe false
    }
  }

  "A bitmap pasted" should {
    "come with its bytes, no name, and a preview in memory, never a file" in {
      val pasted = FileAccess.picked("data:image/png;base64," + encoded).get
      (pasted.name, pasted.mime, pasted.size) shouldBe ("", "image/png", png.length.toLong)
      var read = Array.emptyByteArray
      pasted.bytes.map(b => read = b).start()
      Progress.pumped(10.0)(read.nonEmpty) shouldBe true
      read.toList shouldBe png.toList
      pasted.preview.exists(_.startsWith(HeldBytes.scheme)) shouldBe true
      size(pasted.preview.get) shouldBe (1.0, 1.0)
      Files.release(pasted.preview.get)
      HeldBytes(pasted.preview.get) shouldBe None
    }
  }
}

package everyui.render

import everyui.image.TestGif
import everyui.image.TestGif.Frame
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** A GIF read and drawn a frame at a time (`GifFile`, `GifCanvas`): its frames, how often it plays and how long each
  * shows, what is clear, interlaced, cleared and taken back, codes packed as a real writer packs them, and broken files. */
class GifFileSpec extends AnyWordSpec with Matchers {
  private def colour(n: Int): Int = 0xff000000 | TestGif.colours(n)

  /** What is on the canvas after each frame. */
  private def drawn(file: GifFile): Vector[Vector[Int]] = {
    val canvas = new GifCanvas(file, new Array[Int](file.width * file.height))
    file.frames.indices.toVector.map { i =>
      canvas.draw(i, file.pixels(file.frames(i)))
      canvas.pixels.toVector
    }
  }

  "A GIF" should {
    "say how many times it plays and how long each frame shows" in {
      GifFile(TestGif.plain(4, Seq(0, 1), again = None)).get.runs shouldBe 1
      GifFile(TestGif.plain(4, Seq(0, 1), again = Some(0))).get.runs shouldBe 0
      GifFile(TestGif.plain(4, Seq(0, 1), again = Some(2))).get.runs shouldBe 3
      GifFile(TestGif.plain(4, Seq(0, 1), hundredths = 2)).get.frames.map(_.delay) shouldBe Vector(20.0, 20.0)
      GifFile(TestGif.plain(4, Seq(0, 1), hundredths = 1)).get.frames.map(_.delay) shouldBe Vector(100.0, 100.0)
      GifFile(TestGif.plain(4, Seq(0, 1), hundredths = 0)).get.frames.map(_.delay) shouldBe Vector(100.0, 100.0)
    }

    "draw each frame over the one before, past what is clear in it" in {
      val file = GifFile(TestGif(2, 2, Seq(Frame(0, 0, 2, 2, Seq(0, 0, 0, 0)), Frame(1, 0, 1, 2, Seq(1, 2), clear = 2)),
        2, Some(0))).get
      drawn(file) shouldBe Vector(Vector.fill(4)(colour(0)), Vector(colour(0), colour(1), colour(0), colour(0)))
    }

    "clear a frame, or take it back, before the next where it says so" in {
      val base = Frame(0, 0, 2, 2, Seq(0, 0, 0, 0))
      val last = Frame(0, 1, 1, 1, Seq(3))
      def over(disposal: Int): Vector[Int] =
        drawn(GifFile(TestGif(2, 2, Seq(base, Frame(1, 0, 1, 1, Seq(1), disposal), last), 2, Some(0))).get).last
      over(1) shouldBe Vector(colour(0), colour(1), colour(3), colour(0))
      over(2) shouldBe Vector(colour(0), 0, colour(3), colour(0))
      over(3) shouldBe Vector(colour(0), colour(0), colour(3), colour(0))
    }

    "put interlaced rows in their places" in {
      val pixels = (0 until 11).flatMap(y => Seq.fill(3)(y % 4))
      val file = GifFile(TestGif(3, 11, Seq(Frame(0, 0, 3, 11, pixels, interlaced = true)), 2, None)).get
      drawn(file).head shouldBe pixels.map(colour).toVector
    }

    "keep what of a frame runs past the picture out of it" in {
      val file = GifFile(TestGif(2, 2, Seq(Frame(1, 1, 3, 3, Seq.fill(9)(1), disposal = 2), Frame(0, 0, 1, 1, Seq(0))), 2,
        Some(0))).get
      drawn(file) shouldBe Vector(Vector(0, 0, 0, colour(1)), Vector(colour(0), 0, 0, 0))
    }

    "be read as the JDK's own writer packs it, past a full table of codes" in {
      val (w, h) = (211, 173)
      val image = new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_BYTE_INDEXED)
      val random = new scala.util.Random(7)
      // (the colours of the image's own table, so none is changed as it is written)
      val table = image.getColorModel.asInstanceOf[java.awt.image.IndexColorModel]
      for (y <- 0 until h; x <- 0 until w) image.getRaster.setSample(x, y, 0, random.nextInt(if (y < 90) 5 else 200))
      val out = new java.io.ByteArrayOutputStream
      javax.imageio.ImageIO.write(image, "gif", out) shouldBe true
      val file = GifFile(out.toByteArray).get
      val expected = (for (y <- 0 until h; x <- 0 until w) yield table.getRGB(image.getRaster.getSample(x, y, 0))).toVector
      drawn(file).head shouldBe expected
    }

    "be none where it is no GIF, and never throw, wherever it is cut or whatever is changed in it" in {
      GifFile("a file of words".getBytes("US-ASCII")) shouldBe None
      GifFile(Array.emptyByteArray) shouldBe None
      val whole = TestGif(6, 6, Seq(Frame(0, 0, 6, 6, Seq.fill(36)(0)), Frame(2, 2, 3, 3, Seq.fill(9)(1), 3)), 2, Some(1))
      (0 to whole.length).foreach(n => GifFile(whole.take(n)).foreach(drawn))
      val random = new scala.util.Random(11)
      (0 until 400).foreach { _ =>
        val broken = whole.clone()
        // (past the size of the picture, which would only make it a large one)
        (0 until 3).foreach(_ => broken(10 + random.nextInt(broken.length - 10)) = random.nextInt(256).toByte)
        GifFile(broken).foreach(drawn)
      }
    }
  }
}

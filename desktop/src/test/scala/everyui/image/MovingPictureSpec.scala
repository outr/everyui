package everyui.image

import everyui.component.ImageView
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** Whether a picture's bytes hold more than one frame (`MovingPicture`), on files put together a block at a time, whole
  * and cut short anywhere; and which addresses are followed as ones that may move (`ImageView.mayMove`). */
class MovingPictureSpec extends AnyWordSpec with Matchers {
  private def bytes(values: Int*): Array[Byte] = values.map(_.toByte).toArray
  private def words(s: String): Array[Byte] = s.getBytes("US-ASCII")
  private def large(n: Int): Array[Byte] = bytes(n >> 24, n >> 16, n >> 8, n)

  private def webp(kind: String, flags: Int): Array[Byte] =
    words("RIFF") ++ bytes(22, 0, 0, 0) ++ words("WEBP" + kind) ++ bytes(10, 0, 0, 0, flags, 0, 0, 0, 0, 0, 0, 0, 0, 0)

  private def chunk(kind: String, data: Array[Byte]): Array[Byte] = large(data.length) ++ words(kind) ++ data ++ large(0)
  private def png(chunks: Array[Byte]*): Array[Byte] =
    bytes(0x89) ++ words("PNG\r\n") ++ bytes(0x1a, 0x0a) ++ chunk("IHDR", new Array[Byte](13)) ++ chunks.flatten
  private def frames(n: Int): Array[Byte] = chunk("acTL", large(n) ++ large(0))
  private val data = chunk("IDAT", new Array[Byte](20))

  "A GIF" should {
    "move with a second image in it" in {
      MovingPicture.moves(TestGif.plain(12, Seq(0, 1))) shouldBe true
      MovingPicture.moves(TestGif.plain(12, Seq(0, 1, 2), again = None)) shouldBe true
      MovingPicture.moves(TestGif.plain(12, Seq(0))) shouldBe false
    }
  }

  "A WebP" should {
    "move where its header says it is animated" in {
      MovingPicture.moves(webp("VP8X", 0x02)) shouldBe true
      MovingPicture.moves(webp("VP8X", 0x10)) shouldBe false
      MovingPicture.moves(webp("VP8 ", 0x02)) shouldBe false
    }
  }

  "A PNG" should {
    "move with more than one frame said before its picture" in {
      MovingPicture.moves(png(frames(2), data)) shouldBe true
      MovingPicture.moves(png(frames(1), data)) shouldBe false
      MovingPicture.moves(png(data)) shouldBe false
      MovingPicture.moves(png(data, frames(2))) shouldBe false
      // a chunk that says it is longer than the file, or of less than no length
      MovingPicture.moves(png(large(Int.MaxValue) ++ words("tEXt"), frames(2))) shouldBe false
      MovingPicture.moves(png(large(-20) ++ words("tEXt"), frames(2))) shouldBe false
    }
  }

  "Bytes cut short anywhere" should {
    "be read without a throw, and move only once a second frame has been seen" in {
      List(TestGif.plain(12, Seq(0, 1)), webp("VP8X", 0x02), png(frames(2), data)).foreach { whole =>
        val said = (0 to whole.length).map(n => MovingPicture.moves(whole.take(n)))
        said.head shouldBe false
        said.last shouldBe true
        // once seen, more of the file changes nothing
        said.dropWhile(!_).forall(identity) shouldBe true
      }
      MovingPicture.moves(words("not a picture at all")) shouldBe false
    }
  }

  "An address" should {
    "be followed as one that may move, but where its name or its type says it never does" in {
      List("https://a/b.gif", "https://a/b.webp?w=2", "https://a/b", "everyui-bytes:3", "data:image/gif;base64,R0",
        "https://a/b?name=c.jpg").foreach(a => ImageView.mayMove(a) shouldBe true)
      List("", "https://a/b.JPG?w=2", "/images/b.jpeg", "b.svg#x", "data:image/jpeg;base64,/9j/",
        "data:image/svg+xml,<svg/>").foreach(a => ImageView.mayMove(a) shouldBe false)
    }
  }
}

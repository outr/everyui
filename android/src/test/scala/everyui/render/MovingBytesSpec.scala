package everyui.render

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** What Android is given of a moving picture (`MovingBytes`), on a GIF and a WebP put together a block at a time. */
class MovingBytesSpec extends AnyWordSpec with Matchers {
  private def bytes(values: Int*): Array[Byte] = values.map(_.toByte).toArray
  private def words(s: String): Array[Byte] = s.getBytes("US-ASCII")

  // a GIF of 1 by 1 frames shown for `delays` hundredths of a second, with a colour table of two for the whole and,
  // where `own`, one for each frame
  private def gif(delays: Seq[Int], own: Boolean = false): Array[Byte] = {
    val colours = bytes(0, 0, 0, 255, 255, 255)
    val start = words("GIF89a") ++ bytes(1, 0, 1, 0, 0x80, 0, 0) ++ colours ++
      bytes(0x21, 0xff, 11) ++ words("NETSCAPE2.0") ++ bytes(3, 1, 0, 0, 0)
    val frames = delays.map(d => bytes(0x21, 0xf9, 4, 0, d & 0xff, d >> 8, 0, 0) ++
      bytes(0x2c, 0, 0, 0, 0, 1, 0, 1, 0, if (own) 0x80 else 0) ++ (if (own) colours else bytes()) ++
      bytes(2, 2, 0x44, 1, 0))
    start ++ frames.flatten ++ bytes(0x3b)
  }

  private def chunk(name: String, payload: Array[Byte]): Array[Byte] = words(name) ++
    bytes(payload.length & 0xff, payload.length >> 8, 0, 0) ++ payload ++
    (if (payload.length % 2 == 1) bytes(0) else bytes())

  // a WebP of frames shown for `delays` ms, each frame's own data `extra` bytes long
  private def webp(delays: Seq[Int], animated: Boolean = true, extra: Int = 3): Array[Byte] = {
    val chunks = chunk("VP8X", bytes(if (animated) 0x02 else 0x10, 0, 0, 0, 0, 0, 0, 0, 0, 0)) ++
      delays.flatMap(d => chunk("ANMF", new Array[Byte](12) ++
        bytes(d & 0xff, (d >> 8) & 0xff, d >> 16, 0) ++ Array.fill[Byte](extra)(7)))
    words("RIFF") ++ bytes(chunks.length + 4, 0, 0, 0) ++ words("WEBP") ++ chunks
  }

  "The first bytes" should {
    "say that a GIF or an animated WebP may move, and nothing else" in {
      def may(b: Array[Byte]): Boolean = MovingBytes.mayMove(b.take(MovingBytes.headBytes))
      may(gif(Seq(5, 5))) shouldBe true
      may(webp(Seq(50, 50))) shouldBe true
      may(webp(Nil, animated = false)) shouldBe false
      may(words("RIFF") ++ bytes(9, 0, 0, 0) ++ words("WEBPVP8 ") ++ bytes(2, 2, 2, 2, 2, 2)) shouldBe false
      may(bytes(0x89) ++ words("PNG and whatever follows it")) shouldBe false
      may(bytes()) shouldBe false
      may(words("GI")) shouldBe false
    }
  }

  "A frame's delay" should {
    "be made 100 ms where it is under 20, in a GIF" in {
      MovingBytes.paced(gif(Seq(0, 1, 2, 5, 300))) shouldBe gif(Seq(10, 10, 2, 5, 300))
      MovingBytes.paced(gif(Seq(0, 7, 1), own = true)) shouldBe gif(Seq(10, 7, 10), own = true)
    }

    "be made 100 ms where it is under 20, in a WebP" in {
      MovingBytes.paced(webp(Seq(0, 19, 20, 70000))) shouldBe webp(Seq(100, 100, 20, 70000))
      MovingBytes.paced(webp(Seq(0, 40, 0), extra = 4)) shouldBe webp(Seq(100, 40, 100), extra = 4)
    }

    "leave the very same bytes where none is short, and never change those it was given" in {
      val fine = gif(Seq(4, 4))
      (MovingBytes.paced(fine) eq fine) shouldBe true
      val short = gif(Seq(0, 0))
      MovingBytes.paced(short)
      short shouldBe gif(Seq(0, 0))
    }

    "be read no further than the bytes go, wherever they are cut" in {
      Seq(gif(Seq(0, 0), own = true), webp(Seq(0, 0))).foreach { all =>
        (0 to all.length).foreach(n => MovingBytes.paced(all.take(n)).length shouldBe n)
      }
    }
  }
}

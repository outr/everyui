package everyui.render

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.ByteArrayInputStream

/** A `Files.source` shown in a web view on Android is served as a stream of its file (WebSandbox.respond), never one
  * string of its bytes: a video seeks in it by a `Range` header (`ByteRange`), answered with only those bytes of the
  * file (`BoundedStream`). */
class ByteRangeSpec extends AnyWordSpec with Matchers {
  "ByteRange.of" should {
    "read a range from a first byte to a last, kept within the length" in {
      ByteRange.of("bytes=0-99", 1000L) shouldBe Some((0L, 99L))
      ByteRange.of(" bytes=500-", 1000L) shouldBe Some((500L, 999L))
      ByteRange.of("Bytes=900-5000", 1000L) shouldBe Some((900L, 999L))
    }
    "read the last n bytes" in {
      ByteRange.of("bytes=-100", 1000L) shouldBe Some((900L, 999L))
      ByteRange.of("bytes=-5000", 1000L) shouldBe Some((0L, 999L))
      ByteRange.of("bytes=-0", 1000L) shouldBe None
    }
    "give a range past the end as it is, for the answer to refuse" in {
      ByteRange.of("bytes=1000-", 1000L) shouldBe Some((1000L, 999L))
    }
    "take anything else for no range at all" in {
      ByteRange.of("bytes=0-9,20-29", 1000L) shouldBe None
      ByteRange.of("items=0-9", 1000L) shouldBe None
      ByteRange.of("bytes=a-b", 1000L) shouldBe None
      ByteRange.of("bytes=", 1000L) shouldBe None
      ByteRange.of("bytes=-", 1000L) shouldBe None
    }
  }

  "BoundedStream" should {
    "hand out no more than its bytes, however it is read, and close what it reads" in {
      var closed = false
      val in = new ByteArrayInputStream(Array.tabulate[Byte](100)(_.toByte)) {
        override def close(): Unit = {
          closed = true
          super.close()
        }
      }
      in.skip(10L)
      val bounded = new BoundedStream(in, 25L)
      bounded.read() shouldBe 10
      val into = new Array[Byte](100)
      bounded.read(into, 0, 100) shouldBe 24
      into.take(24).toList shouldBe (11 until 35).map(_.toByte).toList
      bounded.read() shouldBe -1
      bounded.read(into, 0, 10) shouldBe -1
      bounded.read(into, 0, 0) shouldBe 0
      bounded.close()
      closed shouldBe true
    }
  }
}

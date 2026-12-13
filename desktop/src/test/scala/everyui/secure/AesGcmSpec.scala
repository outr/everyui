package everyui.secure

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** EveryUI's own AES-256-GCM (`AesGcm`, Scala Native's: the Qt backend's SecureKeys) against the known answers: FIPS-197's
  * AES-256 block (appendix C.3), and the GCM specification's AES-256 test cases 13 to 16 (McGrew and Viega, as NIST's
  * SP 800-38D validation repeats them): no plaintext, one zero block, four blocks, and a partial block with
  * authenticated data. Then what it refuses: a changed byte anywhere, a cut, another key, other data. Plain Scala, run
  * on the JVM (the desktop's specs) and on Scala Native (Qt's). */
class AesGcmSpec extends AnyWordSpec with Matchers {
  private def bytes(hex: String): Array[Byte] = Array.tabulate(hex.length / 2)(i =>
    Integer.parseInt(hex.substring(2 * i, 2 * i + 2), 16).toByte)
  private def hex(b: Array[Byte]): String = b.map(x => "%02x".format(x & 0xff)).mkString

  private val zeros32 = new Array[Byte](32)
  private val k15 = bytes("feffe9928665731c6d6a8f9467308308feffe9928665731c6d6a8f9467308308")
  private val iv15 = bytes("cafebabefacedbaddecaf888")
  private val p15 = bytes("d9313225f88406e5a55909c5aff5269a86a7a9531534f7da2e4c303d8a318a72" +
    "1c3c0c95956809532fcf0e2449a6b525b16aedf5aa0de657ba637b391aafd255")
  private val c15 = "522dc1f099567d07f47f37a32a84427d643a8cdcbfe5c0c97598a2bd2555d1aa" +
    "8cb08e48590dbb3da7b08b1056828838c5f61e6393ba7a0abcc9f662898015ad"
  private val a16 = bytes("feedfacedeadbeeffeedfacedeadbeefabaddad2")

  // the ciphertext and the tag of what `seal` answers (after the nonce)
  private def ct(box: Array[Byte]): String = hex(box.slice(12, box.length - 16))
  private def tag(box: Array[Byte]): String = hex(box.slice(box.length - 16, box.length))

  "AES-256" should {
    "encipher FIPS-197's block (C.3)" in {
      hex(AesGcm.block(bytes("000102030405060708090a0b0c0d0e0f101112131415161718191a1b1c1d1e1f"),
        bytes("00112233445566778899aabbccddeeff"))) shouldBe "8ea2b7ca516745bfeafc49904b496089"
    }
  }

  "AES-256-GCM" should {
    "answer test case 13: no plaintext" in {
      val box = AesGcm.seal(zeros32, new Array[Byte](12), Array.emptyByteArray)
      box.length shouldBe 28
      tag(box) shouldBe "530f8afbc74536b9a963b4f1c4cb738b"
      AesGcm.open(zeros32, box).length shouldBe 0
    }
    "answer test case 14: one zero block" in {
      val box = AesGcm.seal(zeros32, new Array[Byte](12), new Array[Byte](16))
      ct(box) shouldBe "cea7403d4d606b6e074ec5d3baf39d18"
      tag(box) shouldBe "d0d1c8a799996bf0265b98b5d48ab919"
      AesGcm.open(zeros32, box).toSeq shouldBe new Array[Byte](16).toSeq
    }
    "answer test case 15: four blocks" in {
      val box = AesGcm.seal(k15, iv15, p15)
      hex(box.take(12)) shouldBe hex(iv15)
      ct(box) shouldBe c15
      tag(box) shouldBe "b094dac5d93471bdec1a502270e3cc6c"
      AesGcm.open(k15, box).toSeq shouldBe p15.toSeq
    }
    "answer test case 16: a partial block, with authenticated data" in {
      val p = p15.take(60)
      val box = AesGcm.seal(k15, iv15, p, a16)
      ct(box) shouldBe c15.substring(0, 120)
      tag(box) shouldBe "76fc6ece0f4e1768cddf8853bb2d551b"
      AesGcm.open(k15, box, a16).toSeq shouldBe p.toSeq
    }
    "refuse a changed byte anywhere: the nonce, the ciphertext, the tag" in {
      val box = AesGcm.seal(k15, iv15, p15)
      Seq(0, 11, 12, 40, box.length - 17, box.length - 16, box.length - 1).foreach { i =>
        val changed = box.clone()
        changed(i) = (changed(i) ^ 1).toByte
        a[SecureKeyException] should be thrownBy AesGcm.open(k15, changed)
      }
    }
    "refuse bytes cut short, and bytes shorter than a nonce and a tag" in {
      val box = AesGcm.seal(k15, iv15, p15)
      a[SecureKeyException] should be thrownBy AesGcm.open(k15, box.take(box.length - 1))
      a[SecureKeyException] should be thrownBy AesGcm.open(k15, box.take(27))
    }
    "refuse another key, and other authenticated data" in {
      val box = AesGcm.seal(k15, iv15, p15.take(60), a16)
      a[SecureKeyException] should be thrownBy AesGcm.open(zeros32, box, a16)
      a[SecureKeyException] should be thrownBy AesGcm.open(k15, box)
    }
    "round-trip every length round the block's edges, and 2 MB" in {
      val random = new java.util.Random(42L)
      (Seq(1, 15, 16, 17, 31, 32, 33, 255, 4096) :+ (2 * 1024 * 1024)).foreach { n =>
        val p = new Array[Byte](n)
        random.nextBytes(p)
        val nonce = new Array[Byte](12)
        random.nextBytes(nonce)
        AesGcm.open(k15, AesGcm.seal(k15, nonce, p)).toSeq shouldBe p.toSeq
      }
    }
  }
}

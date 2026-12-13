package everyui.secure

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** EveryUI's own AES-256-GCM (`AesGcm`, Scala Native's) and the JDK's (`JceGcm`, the JVM desktop's) give the same bytes
  * for the same key, nonce and plaintext, and each opens the other's, at lengths round the block's edges: the same
  * sealed bytes whichever backend made them. The JVM's alone. */
class AesGcmJceSpec extends AnyWordSpec with Matchers {
  "EveryUI's AES-GCM" should {
    "seal as the JDK's does, and each open the other's" in {
      val random = new java.util.Random(9L)
      Seq(0, 1, 15, 16, 17, 100, 1000, 65536 + 3).foreach { n =>
        val key = new Array[Byte](32)
        val nonce = new Array[Byte](12)
        val p = new Array[Byte](n)
        random.nextBytes(key)
        random.nextBytes(nonce)
        random.nextBytes(p)
        val ours = AesGcm.seal(key, nonce, p)
        val jdk = JceGcm.seal(key, nonce, p)
        ours.toSeq shouldBe jdk.toSeq
        JceGcm.open(key, ours).toSeq shouldBe p.toSeq
        AesGcm.open(key, jdk).toSeq shouldBe p.toSeq
      }
    }
  }
}

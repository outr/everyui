package everyui.audio

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import scala.collection.mutable.ListBuffer

/** What a capture says of its echo, and goes on hearing, as the platform tells it: the microphone opened with its echo
  * cancelled or not, and that changed while it records (on Qt, a canceller gone, and the microphone's own sound at its
  * own rate in its place). */
class CaptureEchoSpec extends AnyWordSpec with Matchers {
  "A capture" should {
    "say whether its echo is cancelled as the platform does, and keep its chunks through a change of rate" in {
      val chunks = ListBuffer.empty[AudioChunk]
      val capture = new Capture(16000, 160, chunk => chunks += chunk, _ => ())
      val told = ListBuffer.empty[Boolean]
      capture.cancelsEcho.attach(b => told += b)
      capture.cancelsEcho() shouldBe false
      capture.opened(16000, true)
      capture.cancelsEcho() shouldBe true
      capture.heard(Array.fill(1600)(0.5f))
      chunks.size shouldBe 10
      // the microphone's own, at 48 kHz
      capture.opened(48000, false)
      capture.cancelsEcho() shouldBe false
      capture.deviceRate shouldBe Some(48000)
      capture.heard(Array.fill(9600)(0.5f))
      // (9600 at 48 kHz are 20 more; the last may be a sample short, still gathering)
      chunks.size should (be >= 29 and be <= 30)
      capture.stop()
      capture.opened(16000, true)
      told.toList shouldBe List(true, false)
    }
    "not cancel an echo over Java Sound" in {
      Microphone.cancelsEcho shouldBe false
    }
  }
}

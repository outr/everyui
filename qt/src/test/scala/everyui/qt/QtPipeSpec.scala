package everyui.qt

import java.io.IOException
import java.util.concurrent.TimeUnit
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** A write to a program that has ended fails, and what wrote goes on: on Scala Native, where nothing but the Qt layer
  * hears SIGPIPE (`eui_init`), it ended the whole process (QtWebViewSpec's, writing to a TLS client that had found no
  * server yet and gone). */
class QtPipeSpec extends AnyWordSpec with Matchers {
  QtLayerSpec.started

  "A write to a program that has ended" should {
    "fail, and end nothing" in {
      val gone = new ProcessBuilder("true").start()
      gone.waitFor(30, TimeUnit.SECONDS) shouldBe true
      // (a first write may be kept by the stream; the reader is gone by the first that reaches the pipe)
      intercept[IOException] {
        val out = gone.getOutputStream
        (1 to 8).foreach { _ =>
          out.write(new Array[Byte](16384))
          out.flush()
        }
      }
    }

    "leave the programs it starts to end by it, as they would" in {
      // (`yes` ends as `head` goes: by the signal, 141, in the shell's word for it)
      val p = new ProcessBuilder("bash", "-c", "yes | head -1 > /dev/null; exit ${PIPESTATUS[0]}").start()
      p.waitFor(30, TimeUnit.SECONDS) shouldBe true
      p.exitValue() shouldBe 141
    }
  }
}

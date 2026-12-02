package everyui.qt

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.File
import java.util.concurrent.TimeUnit

/** The X displays the specs start for apps run as programs (QtOnDisplay.xvfb): several started at once, as the two
  * editions' runs and other clones' do, each on a display of its own, its server listening there. Where the display
  * was chosen before its server started, two at once took the same: one server stopped at the other's lock while its
  * run went on to use the other's display, and lost it as the other run ended. */
class QtDisplaySpec extends AnyWordSpec with Matchers {
  "Displays started at once" should {
    "each be a display of its own, its server alive and listening there" in {
      val count = 6
      val started = new java.util.concurrent.ConcurrentLinkedQueue[(String, Process)]()
      val failed = new java.util.concurrent.ConcurrentLinkedQueue[Throwable]()
      val go = new java.util.concurrent.CountDownLatch(1)
      val threads = (0 until count).map { _ =>
        val t = new Thread(() => {
          go.await()
          try started.add(QtOnDisplay.xvfb())
          catch { case e: Throwable => failed.add(e) }
          ()
        })
        t.start()
        t
      }
      go.countDown()
      threads.foreach(_.join(30000L))
      val all = started.toArray(new Array[(String, Process)](0)).toList
      try {
        failed.toArray.toList shouldBe Nil
        all.map(_._1).distinct.size shouldBe count
        all.foreach { case (display, server) =>
          withClue(display + ": ") {
            server.isAlive shouldBe true
            new File("/tmp/.X11-unix/X" + display.drop(1)).exists shouldBe true
          }
        }
      } finally all.foreach { case (_, server) =>
        server.destroy()
        if (!server.waitFor(10L, TimeUnit.SECONDS)) server.destroyForcibly()
      }
    }
  }
}

package everyui.qt

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.File
import java.util.concurrent.TimeUnit

/** The X displays the specs start for apps run as programs (QtOnDisplay.xvfb): several started at once, as the two
  * editions' runs and other clones' do, each on a display of its own, its server listening there. Where the display
  * was chosen before its server started, two at once took the same: one server stopped at the other's lock while its
  * run went on to use the other's display, and lost it as the other run ended. And an app whose display goes away
  * ends saying so: the code Qt ends its loop with (`exit:3`, as xcb's error is), where it ended 0 as if it had quit. */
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

  "An app whose loop Qt ends" should {
    "end the process with what Qt ended it with, not 0 as an app that quits" in {
      // as Qt ends it where its X server goes away (`qGuiApp->exit` with xcb's error): the process ended 0 before, and
      // a run whose display was lost half way through its walk read as one that had run to its end
      val ran = QtOnDisplay.run(SpecApps.example, Seq("--size=400x300", "--assets=" + QtOnDisplay.assets),
        "log:up;exit:3", "1", new File("target/everyui-qt-display-spec").getAbsoluteFile, seconds = 50)
      withClue(ran.lines.takeRight(12).mkString("\n")) {
        ran.code shouldBe 3
        ran.lines.exists(_.contains("the window system ended the app (3)")) shouldBe true
      }
    }
  }

  "An app whose display goes away" should {
    "end, and say it failed, not 0 as an app that quits" in {
      // the window up and the walk begun, its display's server stopped while the walk waits: Qt ends its loop with xcb's
      // error, or Xlib (a GL context's) exits with one of its own; either way not 0
      val ran = QtOnDisplay.run(SpecApps.example, Seq("--size=400x300", "--assets=" + QtOnDisplay.assets),
        "log:up;wait:60;quit", "1", new File("target/everyui-qt-display-spec").getAbsoluteFile, seconds = 50,
        lose = "[walk] log:up")
      withClue(ran.lines.takeRight(12).mkString("\n")) {
        ran.code should not be 0
        ran.code should not be -1   // ended by itself, not stopped at the end of its time
        ran.lines.exists(_.contains("[walk] quit")) shouldBe false
      }
    }
  }
}

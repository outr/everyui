package everyui.qt

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.File
import java.util.concurrent.TimeUnit

/** The X displays the specs start for apps run as programs (QtOnDisplay.xvfb): several started at once, as the two
  * editions' runs and other clones' do, each on a display of its own, its server listening there. Where the display
  * was chosen before its server started, two at once took the same: one server stopped at the other's lock while its
  * run went on to use the other's display, and lost it as the other run ended. An app whose loop Qt ends ends with that
  * code (`exit:3`), where it ended 0 as if it had quit. And an app whose window system goes away ends at once with
  * DisplayGoneStatus, with no crash, on both renderers: where its X server went away, Xlib's fatal IO error called C's
  * exit from inside libX11, on whichever thread's call failed first, and C++ let Qt's statics go with the application up
  * (a SIGSEGV in QThreadStorage's cleanup or the GL driver's teardown, an hs_err on the JVM), which the old check (any
  * code but 0) passed. */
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

  "An app whose window system goes away" should {
    QtOnDisplay.renderers.foreach { renderer =>
      s"end at once with the window system's status, saying so, with no crash, its X server stopped ($renderer)" in {
        // the window up and the walk begun, its display's server stopped while the walk waits: Qt's xcb platform ends its
        // loop with xcb's error, or Xlib (Qt Quick's render thread swapping, a window's GL let go) fails a call first
        gone(lost("x-" + renderer, renderer, "log:up;wait:60;quit", stop = true, wayland = false), said = true)
      }
      s"end the same where Xlib's own call fails first, on a thread of its own ($renderer)" in {
        // Xlib's fatal IO error, which called C's exit from inside libX11 (a crash in Qt's statics' teardown, an hs_err
        // on the JVM): the connection shut under a round trip on another thread, as the render thread meets it
        gone(lost("xlib-" + renderer, renderer, "log:up;lose;wait:60;quit", stop = false, wayland = false), said = true)
      }
      s"end with the same status where its Wayland compositor is stopped, with no crash ($renderer)" in {
        // Qt's Wayland platform ends the process itself (`_exit(-1)`, its own line in Qt's log): no teardown runs
        gone(lost("wayland-" + renderer, renderer, "log:up;wait:60;quit", stop = true, wayland = true), said = false)
      }
      s"end the same where Qt was asked to reconnect, with no crash ($renderer)" in {
        // QT_WAYLAND_RECONNECT=1, as Plasma's session sets it: Qt's attempt to reconnect, where no compositor came back at
        // once, crashed now and then (QWaylandWindow::initializeWlSurface under QWaylandDisplay::reconnect) and ended
        // with 1 otherwise; the layer has Qt not reconnect (everyui_display.cpp: euiBeforeApp)
        gone(lost("reconnect-" + renderer, renderer, "log:up;wait:60;quit", stop = true, wayland = true,
          env = Map("QT_WAYLAND_RECONNECT" -> "1")), said = false)
      }
    }
  }

  /** The example on a display of its own, drawn by `renderer`, walked by `walk`, its window system stopped where
    * `stop` once the walk has logged `up`, and what hs_err files it left (the JVM's, in its working directory: the
    * spec's own). */
  private def lost(name: String, renderer: String, walk: String, stop: Boolean, wayland: Boolean,
                   env: Map[String, String] = Map.empty): (QtOnDisplay.Ran, List[String]) = {
    val began = System.currentTimeMillis()
    val dir = new File("target/everyui-qt-display-spec/" + name).getAbsoluteFile
    val ran = QtOnDisplay.run(SpecApps.example, Seq("--size=400x300", "--assets=" + QtOnDisplay.assets), walk, "1", dir,
      seconds = 50, renderer = renderer, env = _ => env, lose = if (stop) "[walk] log:up" else "", wayland = wayland)
    val left = List(new File(".").getAbsoluteFile, dir).flatMap(d => Option(d.listFiles()).toList.flatten)
      .filter(f => f.getName.startsWith("hs_err_pid") && f.lastModified() >= began - 1000L).map(_.getPath)
    (ran, left)
  }

  /** Ended by itself with DisplayGoneStatus (everyui_display.h: 255, Qt's Wayland platform's own), its walk never
    * reaching its quit, and with no crash: a signal's end is never 255 (Scala Native's handler ends with the signal's
    * number, "Unhandled signal"; the JVM 134 after its hs_err, which is looked for too). The layer's line where `said`. */
  private def gone(run: (QtOnDisplay.Ran, List[String]), said: Boolean): Unit = {
    val (ran, left) = run
    withClue(ran.lines.takeRight(12).mkString("\n") + "\n") {
      ran.code shouldBe 255
      if (said) ran.lines.exists(_.contains("[everyui] the window system went away")) shouldBe true
      ran.lines.exists(_.contains("[walk] quit")) shouldBe false
      ran.lines.exists(l => l.contains("Unhandled signal") || l.contains("SIGSEGV") ||
        l.contains("A fatal error has been detected")) shouldBe false
      left shouldBe Nil
    }
  }
}

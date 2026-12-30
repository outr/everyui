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
  * code but 0) passed. On Wayland, asked to reconnect (as Plasma asks), an app keeps running where its compositor is
  * started again on the same socket, and ends as where none is (Qt's reconnect, trusting what it reached, crashed). */
class QtDisplaySpec extends AnyWordSpec with Matchers {
  "Displays started at once" should {
    "each be a display of its own, its server alive and listening there, and leave no watcher once stopped" in {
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
      // what each server's start left beside it (WatchedStart): its watcher, the server's child
      val watchers = all.map((_, server) => Progress.tree(Seq(server.pid())).filterNot(_ == server.pid()))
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
      // on Scala Native a program is handed every descriptor open as it starts: each watcher held the others' pipes open,
      // and the six waited on each other for days after their servers and this process had gone
      withClue("watchers " + watchers.mkString(", ") + ": ") {
        watchers.forall(_.nonEmpty) shouldBe true
        Progress.patiently(20.0)(!watchers.flatten.exists(p => new File("/proc/" + p).isDirectory)) shouldBe true
      }
    }
  }

  "An app whose loop Qt ends" should {
    "end the process with what Qt ended it with, not 0 as an app that quits" in {
      // as Qt ends it where its X server goes away (`qGuiApp->exit` with xcb's error): the process ended 0 before, and
      // a run whose display was lost half way through its walk read as one that had run to its end
      val ran = QtOnDisplay.run(SpecApps.example, Seq("--size=400x300", "--assets=" + QtOnDisplay.assets),
        "log:up;exit:3", "1", SpecTarget("everyui-qt-display-spec").getAbsoluteFile, seconds = 50)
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
      s"end the same, saying so, where Qt is asked to reconnect and no compositor comes back ($renderer)" in {
        // QT_WAYLAND_RECONNECT=1, as Plasma's session sets it: Qt reconnects at once and, with nothing there, ended with
        // 1; the layer looks for a compositor first (everyui_display.cpp: ReconnectGuard), and none there ends with 255
        gone(lost("reconnect-" + renderer, renderer, "log:up;wait:60;quit", stop = true, wayland = true,
          reconnect = true), said = true)
      }
      s"end the same, with no crash, where the compositor takes the reconnection and goes ($renderer)" in {
        // the compositor's socket taken by one that shuts every connection, as a compositor going away as Qt reconnects:
        // Qt made its windows' surfaces with no wl_compositor and died (a SIGSEGV under initializeWlSurface, with Qt alone
        // as well); the layer sees no compositor there and ends the process first
        assume(new File("/usr/bin/socat").isFile, "socat stands in for the compositor going away")
        gone(lost("stand-in-" + renderer, renderer, "log:up;wait:60;quit", stop = true, wayland = true,
          reconnect = true, loss = "stand-in"), said = true)
      }
      s"keep running and draw again where its compositor is started again on the same socket ($renderer)" in {
        // as Plasma's KWin crashing or restarting: kwin_wayland_wrapper holds the socket and starts KWin again, and Qt,
        // asked to reconnect, makes its windows again on the new one. What KWin shows of the window, captured by KWin
        // itself before the restart and twice after it, a second apart: there each time, and moving (the example's
        // animation), so the app draws on the new compositor
        var shots = List.empty[Option[Array[Byte]]]
        // there once the window has been captured, for the app to go on to its end: ended by a clock of its own, it had
        // quit before a KWin slow to start on a busy machine had its window again
        val seen = new File(SpecTarget("everyui-qt-display-spec").getAbsoluteFile, "seen-" + renderer)
        seen.delete()
        val (ran, left) = lost("restart-" + renderer, renderer, "log:up;await:" + seen.getPath + ":90;log:alive;quit",
          stop = false, wayland = true, reconnect = true, loss = "restart", compositor = (log, bus, restart) => {
            def said(line: String): Boolean = log.isFile &&
              new String(java.nio.file.Files.readAllBytes(log.toPath), "UTF-8").contains(line)
            def until(line: String): Unit = Progress.patiently(30.0)(said(line))
            // (a second apart in the work the app and KWin were given, not of the clock: `Progress`)
            def second(): Unit = Progress.sleep(Seq(Progress.self), 1.0)
            until("[walk] log:up")
            second()
            shots = List(QtOnDisplay.capture(bus))
            restart()
            until("the Wayland compositor went and another is there")
            var again = Option.empty[Array[Byte]]
            Progress.patiently(30.0) {
              again = QtOnDisplay.capture(bus)
              again.isDefined
            }
            second()
            shots = shots ::: List(again, QtOnDisplay.capture(bus))
            seen.getParentFile.mkdirs()
            seen.createNewFile()
          })
        withClue(ran.lines.takeRight(20).mkString("\n") + "\n") {
          ran.code shouldBe 0
          ran.lines.exists(_.contains("[everyui] the Wayland compositor went and another is there")) shouldBe true
          ran.lines.exists(_.contains("[walk] log:alive")) shouldBe true
          withClue("KWin's captures of the window, before the restart and twice after: ") {
            shots.map(_.isDefined) shouldBe List(true, true, true)
            shots.flatten.foreach(s => s.distinct.length should be > 1)   // (the window drawn, not one plain colour)
            java.util.Arrays.equals(shots(1).get, shots(2).get) shouldBe false   // (still drawing)
          }
          left shouldBe Nil
        }
      }
    }
  }

  "An app with a web page in it" should {
    QtOnDisplay.renderers.foreach { renderer =>
      s"come through its compositor away for longer than a restart takes, its page drawn again ($renderer)" in {
        // KWin 27 s away (NVIDIA's driver holding the dead one's screens, 2026-12-30): the layer waited ten and ended
        // the app. Here 12 s; the demo's guest paints magenta over a third of the window, as KWin shows it before and after
        val dir = SpecTarget("everyui-qt-display-spec").getAbsoluteFile
        val seen = new File(dir, "seen-slow-" + renderer)
        seen.delete()
        var shots = List.empty[Double]
        // the part of what KWin shows of the window that is the guest's magenta (red and blue full, no green, either way round)
        def magenta(bus: String): Double = QtOnDisplay.capture(bus).map { s =>
          val all = s.length / 4
          (0 until all).count(i => (s(i * 4) & 0xff) > 225 && (s(i * 4 + 1) & 0xff) < 40 && (s(i * 4 + 2) & 0xff) > 225)
            .toDouble / all
        }.getOrElse(0.0)
        def drawn(bus: String): Double = {
          var part = 0.0
          Progress.patiently(60.0) {
            part = magenta(bus)
            part > 0.05
          }
          part
        }
        val (x, y) = AirspaceDemo.press("Show")
        val (ran, left) = lost("slow-" + renderer, renderer, "until:airspace up;point:" + x + ":" + y +
          ";until:airspace guest ready:90;log:up;await:" + seen.getPath + ":180;log:alive;quit", stop = false,
          wayland = true, reconnect = true, loss = "slow", demo = Seq("--demo=airspace", "--size=900x640"),
          compositor = (log, bus, away) => {
            def said(line: String): Boolean = log.isFile &&
              new String(java.nio.file.Files.readAllBytes(log.toPath), "UTF-8").contains(line)
            Progress.patiently(120.0)(said("[walk] log:up"))
            val before = drawn(bus)
            away()
            Progress.patiently(60.0)(said("the Wayland compositor went and another is there"))
            shots = List(before, drawn(bus))
            seen.getParentFile.mkdirs()
            seen.createNewFile()
          })
        withClue(ran.lines.takeRight(20).mkString("\n") + "\n") {
          ran.code shouldBe 0
          ran.lines.exists(_.contains("[walk] log:alive")) shouldBe true
          withClue("the guest's part of the window as KWin shows it, before and after: " + shots + " ") {
            shots.length shouldBe 2
            shots.foreach(_ should be > 0.05)
            shots(1) shouldBe shots.head +- 0.02
          }
          left shouldBe Nil
        }
      }
    }
  }

  /** The example on a display of its own, drawn by `renderer`, walked by `walk`, its window system lost where `stop`
    * once the walk has logged `up` (on Wayland by `loss`: QtOnDisplay.run), asked to reconnect where `reconnect`, and
    * what hs_err files it left (the JVM's, in its working directory: the spec's own). */
  private def lost(name: String, renderer: String, walk: String, stop: Boolean, wayland: Boolean,
                   reconnect: Boolean = false, loss: String = "stop", demo: Seq[String] = Seq("--size=400x300"),
                   compositor: (File, String, () => Unit) => Unit = (_, _, _) => ()): (QtOnDisplay.Ran, List[String]) = {
    val began = System.currentTimeMillis()
    val dir = SpecTarget("everyui-qt-display-spec/" + name).getAbsoluteFile
    val env = if (reconnect) Map("QT_WAYLAND_RECONNECT" -> "1") else Map.empty[String, String]
    val ran = QtOnDisplay.run(SpecApps.example, demo :+ ("--assets=" + QtOnDisplay.assets), walk, "1", dir,
      seconds = if (loss == "slow") 300 else 120, renderer = renderer, env = _ => env, lose = if (stop) "[walk] log:up" else "", wayland = wayland,
      loss = loss, compositor = compositor, ending = 30, endsFrom = "[walk] log:up")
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

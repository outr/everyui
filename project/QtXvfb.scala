import sbt.*

import java.util.concurrent.TimeUnit

/** An X display of a run's own (Xvfb), for the quick renderer's runs of the Qt specs (`quickTest`): Qt Quick draws with
  * GL, which Qt's offscreen platform has none of, so they draw through Qt's xcb on a display no person sees, GL by
  * Mesa's llvmpipe, and their input is the layer's own hooks. The display is named to the run twice (DISPLAY, and
  * EVERYUI_QT_SPEC_DISPLAY), which the specs' environment checks are the same before it lets them leave offscreen
  * (QtOnDisplay.quickRun), so no run reaches a display it did not start. */
object QtXvfb {
  /** `f` given the environment of a quick run on a display started for it, which is stopped after it. */
  def around[T](f: Map[String, String] => T): T = {
    val (display, server) = start()
    try f(Map("DISPLAY" -> display, "EVERYUI_QT_SPEC_DISPLAY" -> display, "QT_QPA_PLATFORM" -> "xcb",
      "EVERYUI_QT_RENDERER" -> "quick"))
    finally {
      server.destroy()
      if (!server.waitFor(10L, TimeUnit.SECONDS)) server.destroyForcibly()
    }
  }

  private def start(): (String, Process) = {
    val tried = (240 until 340).iterator.filter(n => !new File("/tmp/.X11-unix/X" + n).exists && !new File("/tmp/.X" + n + "-lock").exists)
    while (tried.hasNext) {
      val n = tried.next()
      val server = new ProcessBuilder("Xvfb", ":" + n, "-screen", "0", "2600x1700x24", "-nolisten", "tcp", "-noreset")
        .redirectErrorStream(true).redirectOutput(new File("/dev/null")).start()
      val socket = new File("/tmp/.X11-unix/X" + n)
      val until = System.nanoTime() + 10000000000L
      while (!socket.exists && server.isAlive && System.nanoTime() < until) Thread.sleep(20)
      if (socket.exists && server.isAlive) return (":" + n, server)
      server.destroyForcibly()
    }
    throw new IllegalStateException("QtXvfb: no X display free for Xvfb")
  }
}

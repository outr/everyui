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

  // a display Xvfb picks itself (`-displayfd`): the first whose lock it can make, which no other server then can, said
  // once it listens; chosen here by the first display with no socket and no lock, two runs at once could take the same
  // (QtOnDisplay.xvfb)
  private def start(): (String, Process) = {
    val server = new ProcessBuilder("Xvfb", "-displayfd", "1", "-screen", "0", "2600x1700x24", "-nolisten", "tcp",
      "-noreset").redirectError(new File("/dev/null")).start()
    val said = new java.io.BufferedReader(new java.io.InputStreamReader(server.getInputStream, "UTF-8")).readLine()
    if (said == null || said.trim.isEmpty || !said.trim.forall(_.isDigit)) {
      server.destroyForcibly()
      throw new IllegalStateException("QtXvfb: Xvfb started on no display")
    }
    (":" + said.trim, server)
  }
}

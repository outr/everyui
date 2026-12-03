import sbt.*

import java.util.concurrent.TimeUnit

/** An X display of a run's own (Xvfb), for the quick renderer's runs of the Qt specs (`test`, `testFull` and
  * `quickTest`; quick is the default renderer from 0.1.80): Qt Quick draws with GL, which Qt's offscreen platform has
  * none of, so they draw through Qt's xcb on a display no person sees, GL by Mesa's llvmpipe, and their input is the
  * layer's own hooks. The display is named to the run twice (DISPLAY, and EVERYUI_QT_SPEC_DISPLAY), which the specs'
  * environment checks are the same before it lets them leave offscreen (QtOnDisplay.quickRun), so no run reaches a
  * display it did not start. */
object QtXvfb {
  /** The environment of a quick run on `display`. */
  def quick(display: String): Map[String, String] = Map("DISPLAY" -> display, "EVERYUI_QT_SPEC_DISPLAY" -> display,
    "QT_QPA_PLATFORM" -> "xcb", "EVERYUI_QT_RENDERER" -> "quick")

  /** The environment of a raster run (`rasterTest`, `scaledTest`): Qt's offscreen platform, and raster asked for by
    * name, as quick is the default. */
  val raster: Map[String, String] = Map("QT_QPA_PLATFORM" -> "offscreen", "EVERYUI_QT_RENDERER" -> "raster")

  /** `f` given the environment of a quick run on a display started for it, which is stopped after it. */
  def around[T](f: Map[String, String] => T): T = {
    val (display, server) = start()
    try f(quick(display))
    finally stop(server)
  }

  private val held = scala.collection.mutable.Map.empty[String, (String, Process)]

  /** The environment of a quick run on the display of `owner` (a project's specs: `test`, `testFull`, `testOnly`), one
    * of its own started the first time it is asked for in this sbt and kept for its later runs (the specs' runs are
    * started by sbt's own test tasks, which nothing here wraps), stopped as sbt ends. Each owner has its own, so the
    * specs of two projects run at once never share a display; one that has ended is started again. */
  def shared(owner: String): Map[String, String] = held.synchronized {
    val (display, _) = held.get(owner).filter(_._2.isAlive).getOrElse {
      val made = start()
      if (held.isEmpty) java.lang.Runtime.getRuntime.addShutdownHook(new Thread(() => held.synchronized {
        held.values.foreach(h => stop(h._2))
      }, "everyui-qt-spec-xvfb"))
      held(owner) = made
      made
    }
    quick(display)
  }

  private def stop(server: Process): Unit = {
    server.destroy()
    if (!server.waitFor(10L, TimeUnit.SECONDS)) server.destroyForcibly()
  }

  /** Xvfb's command, `args` its own, so the server ends with the process that starts it however that ends: the shell
    * hands the pipe that is its standard input to a watcher of its own and becomes the server (`exec`: the process
    * started is the server, which `destroy` stops as before), and the watcher, once the pipe closes, stops the server
    * where it is still there. The kernel closes the pipe as its starter dies (an sbt killed by SIGKILL, whose shutdown
    * hook never runs, which left its server running for good), and the JDK as the server ends. No timer: the watcher
    * sleeps in its read. */
  def command(args: String*): Seq[String] = Seq("sh", "-c",
    "exec 3<&0; (read -r _ <&3; [ \"$(cat /proc/$$/comm 2>/dev/null)\" = Xvfb ] && kill $$) >/dev/null 2>&1 & " +
      "exec Xvfb \"$@\" </dev/null 3<&-", "xvfb") ++ args

  // a display Xvfb picks itself (`-displayfd`): the first whose lock it can make, which no other server then can, said
  // once it listens; chosen here by the first display with no socket and no lock, two runs at once could take the same
  // (QtOnDisplay.xvfb)
  private def start(): (String, Process) = {
    val server = new ProcessBuilder(command("-displayfd", "1", "-screen", "0", "2600x1700x24", "-nolisten", "tcp",
      "-noreset")*).redirectError(new File("/dev/null")).start()
    val said = new java.io.BufferedReader(new java.io.InputStreamReader(server.getInputStream, "UTF-8")).readLine()
    if (said == null || said.trim.isEmpty || !said.trim.forall(_.isDigit)) {
      server.destroyForcibly()
      throw new IllegalStateException("QtXvfb: Xvfb started on no display")
    }
    (":" + said.trim, server)
  }
}

package everyui.qt

import everyui.render.Platform

/** The app driven through the Qt layer's own hooks (`--walk=`), for a headless check: keys and words go to the app's
  * window alone, never to the system's input. Steps, `;` between them, each after the last has run and the app's
  * frames have settled:
  *
  * {{{
  *   wait:1.5      wait that many seconds
  *   key:Tab       a key pressed and released, by the web's name (Enter, ArrowDown, Escape, " ")
  *   type:words    words typed into the field that has the focus, as its own key events
  *   point:x:y     a press of the primary button at the window's point `x`, `y` and its release (a click)
  *   drag:x:y:x2:y2  the primary button pressed at `x`, `y`, moved held to `x2`, `y2` in steps, and let go there
  *                 (`:8` after, Shift held: the selection carried on); dclick:x:y a double click there, tclick:x:y a third
  *   chord:c:1     a key pressed and released with modifiers held (1 Control, 2 Meta, 4 Alt, 8 Shift): Ctrl+C
  *   selected      the words selected with the pointer logged, and what is on the clipboard
  *   shot:a.png    the window saved as a PNG
  *   screen:a.png  what the screen shows of the window saved, as its repaints left it (shot draws it all again)
  *   wheel:40:300  a touchpad's scroll of 40 px at the window's middle (or at `:x:y` after), once a frame, 300 times
  *   frames:on     the frames recorded from here; frames:log logs their intervals and the app's work in them
  *   tree          every component's place and size logged
  *   memory        the process's RSS and PSS logged (/proc/self/smaps_rollup), and its CPU time so far
  *   log:words     a line in the log, to find the place by
  *   quit          the app ends
  * }}} */
object QtWalk {
  /** The frames recorded: their intervals' median and 99th percentile, how many ran over 25 ms, and the app's work in
    * each (its median and 95th percentile), in milliseconds. */
  def frames(): String = {
    val cap = 4 * 4096
    val out = new Array[Double](cap)
    val n = math.min(Abi.eui_frames_read(out), cap / 4)
    val starts = (0 until n).map(i => out(i * 4))
    val work = (0 until n).map(i => out(i * 4 + 1)).sorted
    val gaps = starts.sliding(2).collect { case Seq(a, b) => b - a }.toVector.sorted
    def at(v: Seq[Double], q: Double): String = if (v.isEmpty) "-" else "%.2f".format(v(math.min(v.size - 1, (q * v.size).toInt)))
    "frames " + n + " interval median " + at(gaps, 0.5) + " p99 " + at(gaps, 0.99) + " over25 " + gaps.count(_ > 25.0) +
      " work median " + at(work, 0.5) + " p95 " + at(work, 0.95)
  }

  /** The process's RSS and PSS (kB) and its CPU time so far (ms), from /proc. */
  def memory(): String = {
    def read(p: String) = try new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(p)), "UTF-8")
      catch { case _: Throwable => "" }
    def kb(name: String) = read("/proc/self/smaps_rollup").linesIterator.find(_.startsWith(name + ":"))
      .flatMap(_.split("\\s+").lift(1)).getOrElse("?")
    val stat = read("/proc/self/stat").split(')').last.trim.split(" ")
    val ticks = stat.lift(11).flatMap(_.toLongOption).getOrElse(0L) + stat.lift(12).flatMap(_.toLongOption).getOrElse(0L)
    val entries = new Array[Int](1)
    val cached = Abi.eui_image_cache(entries, 0.0)
    "rss " + kb("Rss") + " kB pss " + kb("Pss") + " kB cpu " + (ticks * 10L) + " ms nodes " + Abi.eui_get_f64(0L, Ids.Live).toInt +
      " pictures " + entries(0) + " " + cached.toLong + " kB"
  }

  /** Each component's place and size, logged as a tree (`[tree]` lines), for comparing a screen across backends. */
  def tree(c: everyui.component.Component, indent: String): Unit = {
    Platform.log("[tree] " + indent + c.kind + " x=" + c.position.left() + " y=" + c.position.top() + " w=" +
      c.size.width() + " h=" + c.size.height())
    c.childComponents.foreach(k => tree(k, indent + "  "))
  }

  def start(steps: String): Unit = {
    val list = steps.split(';').toList.map(_.trim).filter(_.nonEmpty)
    // the first once the window is drawn
    if (Host.firstPaint >= 0.0) next(list) else Host.onWindow(Ids.FirstPaint, (_, _, _) => Platform.after(0.5, () => next(list)))
  }

  private def next(steps: List[String]): Unit = steps match {
    case Nil => ()
    case step :: rest =>
      val colon = step.indexOf(':')
      val (verb, what) = if (colon < 0) (step, "") else (step.substring(0, colon), step.substring(colon + 1))
      var pause = 0.25
      verb match {
        case "wait" => pause = what.toDoubleOption.getOrElse(1.0)
        case "key" =>
          Abi.eui_test_key(what, 1)
          Abi.eui_test_key(what, 0)
        case "type" => Abi.eui_test_type(0L, what)
        case "chord" =>
          val parts = what.split(':')
          Abi.eui_test_chord(parts(0), parts.lift(1).flatMap(_.toIntOption).getOrElse(0))
        case "drag" =>
          val at = what.split(':').map(_.toDouble)
          val held = if (at.length > 4) at(4).toInt else 0
          Abi.eui_test_mouse(1, at(0), at(1), held)
          (1 to 8).foreach(i => Abi.eui_test_mouse(2, at(0) + (at(2) - at(0)) * i / 8.0, at(1) + (at(3) - at(1)) * i / 8.0, held))
          Abi.eui_test_mouse(3, at(2), at(3), held)
        case "dclick" | "tclick" =>
          val at = what.split(':').map(_.toDouble)
          Abi.eui_test_mouse(1, at(0), at(1), 0)
          Abi.eui_test_mouse(3, at(0), at(1), 0)
          Abi.eui_test_mouse(4, at(0), at(1), 0)
          Abi.eui_test_mouse(3, at(0), at(1), 0)
          if (verb == "tclick") {
            Abi.eui_test_mouse(1, at(0), at(1), 0)
            Abi.eui_test_mouse(3, at(0), at(1), 0)
          }
        case "selected" =>
          Platform.log("[walk] selected: " + Platform.selectedText().replace("\n", "\\n"))
          everyui.render.ClipboardAccess.read(c => Platform.log("[walk] clipboard: " + c.getOrElse("").replace("\n", "\\n")))
        case "point" =>
          val at = what.split(':').map(_.toDouble)
          Abi.eui_test_point(at(0), at(1))
        case "shot" =>
          val saved = Abi.eui_screenshot(what)
          Platform.log("[walk] " + (if (saved == 0) "shot " + what else "shot failed: " + what))
        case "screen" =>
          val saved = Abi.eui_test_screen(what)
          Platform.log("[walk] " + (if (saved == 0) "screen " + what else "screen failed: " + what))
        case "log" => Platform.log("[walk] " + what)
        case "wheel" =>
          val n = what.split(':').map(_.toDouble)
          val (dy, times) = (n(0), n(1))
          val (x, y) = if (n.length >= 4) (n(2), n(3)) else (Host.width / 2.0, Host.height / 2.0)
          def step(left: Int): Unit = if (left > 0) {
            Abi.eui_test_wheel(x, y, dy)
            Host.nextFrame(() => step(left - 1))
          }
          step(times.toInt)
          pause = times / 60.0 + 0.5
        case "frames" if what == "on" => Abi.eui_frames_record(1)
        case "frames" => Platform.log("[measure] " + QtWalk.frames())
        case "budget" => Abi.eui_image_cache(new Array[Int](1), what.toDouble * 1024.0)
        case "tree" => QtWalk.tree(everyui.ui, "")
        case "memory" => Platform.log("[measure] " + QtWalk.memory())
        case "quit" => Platform.quit()
        case other => Platform.log("[walk] no such step: " + other)
      }
      Platform.log("[walk] " + step)
      if (verb != "quit") Platform.after(pause, () => next(rest))
  }
}

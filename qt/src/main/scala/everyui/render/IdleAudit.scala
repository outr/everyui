package everyui.render

import everyui.qt.{Abi, Host, Os}
import everyui.task.Frames

import scala.collection.mutable

/** What keeps a Qt app busy while nothing on its screen moves: a diagnostic, off unless the launch asks for it with
  * `--idleAudit=1` (or EVERYUI_IDLE_AUDIT=1 in its environment), and costing nothing while off. Android's has the same
  * name and purpose.
  *
  * On, it logs (`[idle]`) every `--idleEvery` seconds (5 unless said):
  *
  *  - `loop`: the layer's own count, a second (`eui_audit_report`): frames ticked, the program's timers fired, renders
  *    through an effect (an offscreen copy: a box seen through, turned, blurred, clipped round), calls posted from
  *    other threads, and the motions running and paused; then every event the loop delivered by what it was for, the
  *    most first: a paint by the node painted (its kind, number, size, words or label, `(moving)`, `(effect)`, the
  *    labelled box it is in) with the pixels it covered, a timer by the class it fired for (QUnifiedTimer: an
  *    animation's clock; QWidgetLineControl: a caret), a posted call, an update request;
  *  - `frames`: the app's frames run, whether the loop is running and for how many frames without idling, the holds
  *    out (`Frames.hold`), the frames owed (`Frames.request`, `wake`), whether the loop wants the next for itself, and
  *    what wanted it (`ui`, the showing screen);
  *  - `wakes`: once the loop has run a second without idling, where each wake, request and hold came from;
  *  - `after`: where each `Platform.after` and `later` was asked from, a timer that asks again for itself showing as a
  *    steady count;
  *  - `heard`: how many nodes have handlers (pointers, events, numbered events, selections) and timers waiting, which
  *    should not grow while the app idles;
  *  - `heap`: the collector's heap (Scala Native's: as far as it has grown, which it does as collections take too
  *    long or leave it more than half full; the JVM's: in use), and the collections in the window and their time;
  *  - `threads`: how many the process has, and the busiest, by the CPU and the switches each had in the window, by the
  *    system's name for it: Scala Native names none, so EveryUI names its own (`everyui-work`, `everyui-lock`,
  *    `everyui-window`, `everyui-signin`), rapid its pool and timer (`rapid-<n>`, `rapid-scheduler`) and spice its curl
  *    driver (`spice-curl`); Qt's are `Thread (pooled)` (its raster painting spread over its pool, so they wake as
  *    the window paints) and the platform's event queue, and a thread with the program's own name is nobody's. */
object IdleAudit {
  /** Whether the audit runs. */
  @volatile var on: Boolean = false

  private var every = 5.0
  private val wakes = mutable.Map.empty[String, Int]
  private val afters = mutable.Map.empty[String, Int]
  private var stepped = 0
  private var heap = (0L, 0L, 0L)
  private var threads: Map[String, (Long, Long)] = Map.empty

  /** Start it, where the launch or the environment asked for it. */
  def start(): Unit = if (!on && (Platform.launchArg("idleAudit") == "1" || sys.env.get("EVERYUI_IDLE_AUDIT").contains("1"))) {
    on = true
    every = Platform.launchArg("idleEvery").toDoubleOption.filter(_ > 0.0).getOrElse(5.0)
    Abi.eui_audit(1)
    Frames.watched = true
    Frames.watcher = kind => if (Frames.streak > 60) tally(wakes, kind + " " + caller())
    stepped = Frames.stepped
    heap = Os.heap()
    threads = threadTimes()
    Platform.log("[idle] audit on: a report every " + every.toString + " s")
    Host.after(every * 1000.0, () => report())
  }

  /** A timer asked for (`Host.after`): where from, while the audit runs. */
  def after(ms: Double): Unit = if (on) {
    val at = caller()
    afters.synchronized(tally(afters, at + (if (ms > 0.0) " in " + (ms / 1000.0).toString + " s" else "")))
  }

  private def tally(m: mutable.Map[String, Int], key: String): Unit = m(key) = m.getOrElse(key, 0) + 1

  private def top(m: mutable.Map[String, Int], n: Int): String =
    m.toList.sortBy(-_._2).take(n).map { case (k, c) => k + " x" + c.toString }.mkString("; ")

  private def report(): Unit = {
    val loop = Abi.eui_audit_report().split('\n').filter(_.nonEmpty)
    loop.headOption.foreach(l => Platform.log("[idle] loop: " + l))
    loop.drop(1).foreach(l => Platform.log("[idle]   " + l))
    val ran = Frames.stepped - stepped
    stepped = Frames.stepped
    val wanting = everyui.app.screen.ScreenManager.running.map { m =>
      val screen = m.active().filter(_.needsFrames).map(s => ", screen " + s.getClass.getName).getOrElse("")
      " (ui " + everyui.ui.needsFrames.toString + screen + ")"
    }.getOrElse("")
    Platform.log("[idle] frames: " + ran.toString + " ran, " + (if (Frames.running) "running for " +
      Frames.streak.toString else "idle") + ", holds " + Frames.held.toString + ", owed " + Frames.owed.toString +
      ", wants " + Frames.wants.toString + wanting + ", lost " + Frames.lost.toString + ", failed " +
      Frames.failed.toString)
    if (wakes.nonEmpty) Platform.log("[idle] wakes: " + top(wakes, 6))
    afters.synchronized {
      if (afters.nonEmpty) Platform.log("[idle] after: " + top(afters, 8))
      afters.clear()
    }
    wakes.clear()
    Platform.log("[idle] heard: " + Host.census)
    val now = Os.heap()
    Platform.log("[idle] heap: " + (now._1 / 1048576L).toString + " MB, " + (now._2 - heap._2).toString +
      " collections taking " + ((now._3 - heap._3) / 1000000L).toString + " ms")
    heap = now
    val times = threadTimes()
    val used = times.toList.map { case (name, (cpu, switches)) =>
      val (c0, s0) = threads.getOrElse(name, (0L, 0L))
      (name, cpu - c0, switches - s0)
    }.filter(t => t._2 > 0L || t._3 > 0L).sortBy(t => (-t._2, -t._3)).take(8)
    threads = times
    Platform.log("[idle] threads: " + times.size.toString + "; " + used.map { case (name, cpu, switches) =>
      name + " " + (cpu * 10L).toString + " ms " + (switches.toDouble / every).round.toString + " switches/s"
    }.mkString(", "))
    Host.after(every * 1000.0, () => report())
  }

  /** The first frames of the stack that are the app's or the shared layer's, not the audit's, the loop's or the
    * libraries' plumbing. */
  private def caller(): String = new Throwable().getStackTrace.iterator.map(_.toString)
    .filterNot(s => s.startsWith("everyui.render.IdleAudit") || s.startsWith("everyui.task.Frames") ||
      s.startsWith("everyui.render.Platform") || s.startsWith("everyui.qt.Host") || s.startsWith("reactify.") ||
      s.startsWith("scala.") || s.startsWith("java.") || s.startsWith("<none>"))
    .take(3).mkString(" < ")

  /** Each of the process's threads by its name and number, with the CPU it has used (in clock ticks) and the context
    * switches it has made so far. */
  private def threadTimes(): Map[String, (Long, Long)] =
    Option(new java.io.File("/proc/self/task").listFiles).map(_.toList).getOrElse(Nil).flatMap { task =>
      try {
        def read(name: String) = new String(java.nio.file.Files.readAllBytes(new java.io.File(task, name).toPath), "UTF-8")
        val stat = read("stat")
        val name = stat.substring(stat.indexOf('(') + 1, stat.lastIndexOf(')'))
        val fields = stat.substring(stat.lastIndexOf(')') + 2).split(' ')
        val switches = read("status").split('\n').filter(_.contains("ctxt_switches"))
          .map(_.split("\\s+").last.toLong).sum
        Some((name + "#" + task.getName) -> (fields(11).toLong + fields(12).toLong, switches))
      } catch { case _: Throwable => None }
    }.toMap
}

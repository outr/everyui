package everyui.render

import android.os.{Looper, SystemClock}
import everyui.debug.{Debug, DebugCategory, DebugHeap, DebugStack, DebugThread}

/** What Android tells `everyui.debug.Debug` of itself: where a call came from (the stack; in a release build the
  * names are the shrinker's, retraced with the build's mapping); the heap (in use, the most it may grow to) and
  * ART's collections (`art.gc.gc-count`, `art.gc.gc-time`); each thread of the process by the system's name for it,
  * with its CPU and switches (/proc: main, RenderThread, OkHttp's); and the main thread's loop: every message it ran,
  * by who sent it (the Choreographer's frames, a Handler's Runnable, an animator), with how many ran and how long they
  * took, the costliest first, and what each running motion is for now (its lineage as it stands) and whether its view
  * is in the window, drawn and under the app's root. A motion's animators started and stopped as its view comes into
  * sight and goes out of it are said as they are (`motion runs`, `motion rests`). The categories come from the launch
  * (`--es debug perf,memory`, and the idle audit's `--es idleAudit 1`, as `idle`), read by `Debug` itself. This was the
  * idle audit, which is now `Debug`'s `idle` categories. */
object DebugProbe {
  private val main = new Tally
  // the message the main thread is running, and when it began
  private var running: String = ""
  private var began = 0L

  /** Nothing beyond the launch's extras, which `Debug` reads. */
  def asked(): String = ""

  /** Where the call came from: the app's frames, or EveryUI's components'. */
  def caller(): String = DebugStack.pick(new Throwable().getStackTrace.toList.map(_.toString))

  def heap(): DebugHeap = {
    val r = Runtime.getRuntime
    DebugHeap((r.totalMemory - r.freeMemory).toDouble, r.maxMemory.toDouble, Platform.memoryNote(), r.totalMemory.toDouble,
      -1.0)
  }

  /** ART's collections so far, and their ms; -1 where it tells none. */
  def collections(): Double = stat("art.gc.gc-count")
  def collectedMs(): Double = stat("art.gc.gc-time")

  private def stat(name: String): Double =
    try android.os.Debug.getRuntimeStat(name).toDouble catch { case _: Throwable => -1.0 }

  /** Each thread of the process by its name and id, with the CPU it has used so far (user and system time, ticks
    * of 10 ms) and its context switches. */
  private lazy val self: String = new java.io.File("/proc/self").getCanonicalFile.getName

  /** How many threads the process has, the entries of /proc/self/task counted without reading each (the summary's
    * count, every report). */
  def threadCount(): Int = Option(new java.io.File("/proc/self/task").list).map(_.length).getOrElse(-1)

  def threads(): List[DebugThread] =
    Option(new java.io.File("/proc/self/task").listFiles).map(_.toList).getOrElse(Nil).flatMap { task =>
      try {
        val stat = new String(Host.fileBytes(new java.io.File(task, "stat")))
        val name = stat.substring(stat.indexOf('(') + 1, stat.lastIndexOf(')'))
        val fields = stat.substring(stat.lastIndexOf(')') + 2).split(' ')
        val switches = try new String(Host.fileBytes(new java.io.File(task, "status"))).split('\n')
          .filter(_.contains("ctxt_switches")).map(_.split("\\s+").last.toLong).sum.toDouble
          catch { case _: Throwable => -1.0 }
        // after the name: state is the first, utime the twelfth, stime the thirteenth
        // the process's first thread, which draws, by the name the program gave it (Qt's, the package's)
        val named = if (task.getName == self) "main (" + name + ")" else name
        Some(DebugThread(named, task.getName, (fields(11).toLong + fields(12).toLong).toDouble * 10.0, switches))
      } catch { case _: Throwable => None }
    }
  def threadNote(): String = "no /proc to read the threads from"

  /** The main thread's messages counted, or no longer. */
  def loop(on: Boolean): Unit = {
    Looper.getMainLooper.setMessageLogging(if (on) (line: String) => dispatched(line) else null)
    main.clear()
  }

  def loopReport(): List[String] = {
    val lines = (if (main.nonEmpty) List("main thread: " + main.top(10)) else Nil) ++
      (if (Motion.live.isEmpty) Nil else List("moving: " +
        scala.jdk.CollectionConverters.SetHasAsScala(Motion.live).asScala.toList.take(6).map(_.state).mkString("; ")))
    main.clear()
    lines
  }

  def handlers(): String = ""

  /** A node's motion started or stopped as its view came into sight or went out of it. */
  def motion(started: Boolean, owner: () => String): Unit = if (Debug.events)
    Debug.say(DebugCategory.Events, if (started) "motion runs" else "motion rests", owner(),
      List("running" -> Motion.running.toString))

  private def dispatched(line: String): Unit =
    if (line.startsWith(">>>>> Dispatching to ")) {
      running = line.substring(21).replaceAll("\\{[0-9a-f]+\\}|@[0-9a-f]+|/0x[0-9a-f]+|: -?\\d+$", "")
      began = SystemClock.elapsedRealtimeNanos()
    }
    else if (line.startsWith("<<<<< Finished to ") && running.nonEmpty) {
      main.add(running, SystemClock.elapsedRealtimeNanos() - began)
      running = ""
    }
}

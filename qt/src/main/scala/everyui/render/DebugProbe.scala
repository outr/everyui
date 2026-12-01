package everyui.render

import everyui.debug.{DebugHeap, DebugStack, DebugThread}
import everyui.qt.{Abi, Host, Os}

/** What the Qt backend tells `everyui.debug.Debug` of itself, on both editions: the categories asked for in the
  * environment (`EVERYUI_DEBUG`, the system property `everyui.debug`, and the idle audit's `EVERYUI_IDLE_AUDIT=1`, as
  * `idle`); where a call came from (the stack); the collector's heap (committed, what the last collection
  * left and, on the JVM, in use: `Os`) and its collections; each
  * thread by the system's name for it, with its CPU and switches (/proc: Scala Native names none, so EveryUI names its
  * own, `everyui-work`, `everyui-lock`, `everyui-window`, `everyui-signin`, rapid its pool and timer, `rapid-<n>`,
  * `rapid-scheduler`, and spice its curl driver, `spice-curl`; Qt's are `Thread (pooled)`, its raster painting spread
  * over its pool, which wakes as the window paints, and the platform's event queue; a thread with the program's own
  * name is nobody's); how many nodes have handlers (`Host.census`); and the layer's own count of its loop
  * (`eui_audit`, `eui_audit_report`): frames ticked, the program's timers fired, renders through an effect (an
  * offscreen copy: a box seen through, turned, blurred, clipped round) with the pixels they drew again and their time,
  * the motions' steps and their clock's ticks and period, the pixels the window repainted (and, where it is composed
  * through the RHI, the box round each frame's that went to the GPU), calls posted from other threads, and the
  * motions running and paused; then every event the loop delivered by what it was for, the most first:
  * a paint by the node painted (its kind, number, size, words or label, `(moving)`, `(effect)`, the labelled box it is
  * in) with the pixels it covered, a timer by the class it fired for (`QTimer motions`: the layer's clock its motions
  * step by; QWidgetLineControl: a caret), a posted call, an update request. This was the idle audit (`--idleAudit=1`),
  * which is now `Debug`'s `idle` categories. */
object DebugProbe {
  /** The categories the environment asks for. */
  def asked(): String = List(sys.env.getOrElse("EVERYUI_DEBUG", ""), sys.props.getOrElse("everyui.debug", ""),
    if (sys.env.get("EVERYUI_IDLE_AUDIT").contains("1")) "idle" else "").filter(_.nonEmpty).mkString(",")

  /** Where the call came from: the app's frames, or EveryUI's components'. */
  def caller(): String = DebugStack.pick(new Throwable().getStackTrace.toList.map(_.toString))

  def heap(): DebugHeap = DebugHeap(Os.used().toDouble, Os.heapCap().toDouble, Os.collector() + ", " + Platform.memoryNote(),
    Os.committed().toDouble, Os.afterGc().toDouble)

  /** The collections so far, and their ms (`Os.collections`); -1 where the collector counts none. */
  def collections(): Double = {
    val n = Os.collections()
    if (n < 0L) -1.0 else n.toDouble
  }
  def collectedMs(): Double = {
    val ns = Os.collectedNs()
    if (ns < 0L) -1.0 else ns.toDouble / 1.0e6
  }

  /** The JVM edition's Java threads by their whole names, and the rest as the system names them. */
  /** How many threads the process has, the entries of /proc/self/task counted without reading each (the summary's
    * count, every report: reading every thread's stat and status for it made 750 KB of garbage a report). */
  def threadCount(): Int = Option(new java.io.File("/proc/self/task").list).map(_.length).getOrElse(-1)

  def threads(): List[DebugThread] = {
    val jvm = Os.javaThreads()
    val cut = jvm.map(t => if (t.name.length <= 15) t.name else t.name.take(7) + ".." + t.name.takeRight(6)).toSet
    jvm ++ procThreads().filterNot(t => cut.contains(t.name))
  }
  def threadNote(): String = "no /proc to read the threads from"

  /** The layer's count of its loop on or off. */
  def loop(on: Boolean): Unit = Abi.eui_audit(if (on) 1 else 0)

  /** The layer's count since the last: its first line, then the events, the most first. */
  def loopReport(): List[String] = Abi.eui_audit_report().split('\n').toList.filter(_.nonEmpty)

  def handlers(): String = Host.census

  /** Each of the process's threads by its name and number, with the CPU it has used (in ms, from clock ticks of
    * 10 ms) and the context switches it has made so far. */
  private lazy val self: String = new java.io.File("/proc/self").getCanonicalFile.getName

  private[render] def procThreads(): List[DebugThread] =
    Option(new java.io.File("/proc/self/task").listFiles).map(_.toList).getOrElse(Nil).flatMap { task =>
      try {
        def read(name: String) = new String(java.nio.file.Files.readAllBytes(new java.io.File(task, name).toPath), "UTF-8")
        val stat = read("stat")
        val name = stat.substring(stat.indexOf('(') + 1, stat.lastIndexOf(')'))
        val fields = stat.substring(stat.lastIndexOf(')') + 2).split(' ')
        val switches = read("status").split('\n').filter(_.contains("ctxt_switches"))
          .map(_.split("\\s+").last.toLong).sum
        // the process's first thread, which draws, by the name the program gave it (Qt's, the package's)
        val named = if (task.getName == self) "main (" + name + ")" else name
        Some(DebugThread(named, task.getName, (fields(11).toLong + fields(12).toLong).toDouble * 10.0, switches.toDouble))
      } catch { case _: Throwable => None }
    }
}

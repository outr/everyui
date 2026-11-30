package everyui.debug

import everyui.perf.FrameLog.tenths

/** `Debug`'s threads (`DebugCategory.Threads`): each window says how many the process has, each pool by its name
  * (`rapid-*` for `rapid-0` to `rapid-7`) with how many it has and what it is for, those come and gone since the
  * window before, and the busiest by the CPU and switches each had in the window (`DebugProbe.threads`). EveryUI names
  * its own (`everyui-work`, ...), rapid its pool and timer (`rapid-<n>`, `rapid-scheduler`) and spice its curl driver
  * (`spice-curl`); a platform with no threads of an app's to tell (the web, a Roku, an Apple TV) says so once. */
object DebugThreads {
  private var before: Map[String, DebugThread] = Map.empty
  private var told = false

  // what each thread is for, by how its name begins: EveryUI's, its libraries', and the platforms'
  private val purposes: List[(String, String)] = List(
    "everyui-work" -> "EveryUI's work off the drawing thread (Platform.offThread)",
    "everyui-lock" -> "EveryUI's one-instance lock",
    "everyui-window-reaper" -> "EveryUI's windows closed",
    "everyui-window" -> "EveryUI's other windows' messages",
    "everyui-signin" -> "EveryUI's sign-in, waiting on the browser",
    "everyui-timers" -> "EveryUI's timers (Platform.after)",
    "everyui-images" -> "EveryUI's pictures decoded",
    "everyui-downloads" -> "EveryUI's downloads",
    "everyui-page-downloads" -> "EveryUI's web pages' downloads",
    "everyui-ranges" -> "EveryUI's media served by range",
    "everyui-pcm-out" -> "EveryUI's audio out",
    "everyui-voice" -> "EveryUI's voice",
    "everyui-embed-server" -> "EveryUI's embeds served",
    "everyui-" -> "EveryUI's",
    "rapid-scheduler" -> "rapid's timer",
    "rapid-" -> "rapid's task pool",
    "spice-curl" -> "spice's curl driver (HTTP, sockets)",
    "OkHttp" -> "OkHttp's (Android's HTTP)",
    "JavaFX Application Thread" -> "JavaFX's drawing thread",
    "QuantumRenderer" -> "JavaFX's renderer",
    "InvokeLaterDispatcher" -> "JavaFX's posted calls",
    "Thread (pooled)" -> "Qt's raster painting pool",
    "QXcbEventQueue" -> "Qt's X events",
    "QDBusConnection" -> "Qt's D-Bus",
    "RenderThread" -> "Android's renderer",
    "HeapTaskDaemon" -> "Android's collector",
    "FinalizerDaemon" -> "the runtime's finalizers",
    "Finalizer" -> "the runtime's finalizers",
    "Reference Handler" -> "the runtime's references",
    "Common-Cleaner" -> "the runtime's cleaner",
    "Signal" -> "the runtime's signals",
    "ForkJoinPool" -> "a ForkJoinPool (Scala's global pool, an app's)",
    "HttpClient" -> "the JDK's HTTP client",
    "pool-" -> "an unnamed executor's",
    "main" -> "the program's main thread")

  /** What a thread named `name` is for, "" where EveryUI cannot say. */
  def purpose(name: String): String = purposes.find(p => name.startsWith(p._1)).map(_._2).getOrElse("")

  /** A thread's pool, by its name less its number: `rapid-3` is of `rapid-*`. */
  def pool(name: String): String = {
    var end = name.length
    while (end > 0 && name.charAt(end - 1) >= '0' && name.charAt(end - 1) <= '9') end -= 1
    if (end == name.length) name else name.substring(0, end) + "*"
  }

  private[debug] def start(): Unit = {
    before = byId(everyui.render.DebugProbe.threads())
    told = false
  }

  private def byId(all: List[DebugThread]): Map[String, DebugThread] = all.map(t => (t.name + "#" + t.id) -> t).toMap

  /** How many threads the process has now, or -1 where it has none to tell. */
  private[debug] def countNow(): Int = {
    val all = everyui.render.DebugProbe.threads()
    if (all.isEmpty) -1 else all.size
  }

  /** The window's threads, `seconds` long. */
  private[debug] def report(seconds: Double): Unit = {
    val all = everyui.render.DebugProbe.threads()
    if (all.isEmpty) {
      if (!told) Debug.say(DebugCategory.Threads, "threads", "", List("note" -> everyui.render.DebugProbe.threadNote()))
      told = true
    }
    else {
      val now = byId(all)
      var pools: Map[String, Int] = Map.empty
      all.foreach(t => pools = pools.updated(pool(t.name), pools.getOrElse(pool(t.name), 0) + 1))
      val said = pools.toList.sortBy(p => -p._2).map { p =>
        val what = purpose(p._1)
        p._1 + " x" + p._2.toString + (if (what.nonEmpty) " (" + what + ")" else "")
      }.mkString(", ")
      val came = now.keySet.diff(before.keySet).toList.map(k => now(k).name).sorted
      val went = before.keySet.diff(now.keySet).toList.map(k => before(k).name).sorted
      val busiest = now.toList.map { e =>
        val was = before.getOrElse(e._1, DebugThread(e._2.name, e._2.id, 0.0, 0.0))
        (e._2.name, e._2.cpuMs - was.cpuMs, if (e._2.switches >= 0.0) e._2.switches - was.switches else -1.0)
      }.filter(t => t._2 > 0.0 || t._3 > 0.0).sortBy(t => -t._2).take(8).map { t =>
        t._1 + " " + tenths(t._2) + "ms" + (if (t._3 >= 0.0) " " + tenths(t._3 / seconds) + " switches/s" else "")
      }.mkString(", ")
      Debug.say(DebugCategory.Threads, "threads", "", List("count" -> all.size.toString, "pools" -> said) ++
        (if (came.nonEmpty) List("started" -> came.mkString(", ")) else Nil) ++
        (if (went.nonEmpty) List("ended" -> went.mkString(", ")) else Nil) ++
        (if (busiest.nonEmpty) List("busiest" -> busiest) else Nil))
      before = now
    }
  }
}

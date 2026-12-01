package everyui.render

import everyui.debug.{DebugHeap, DebugStack, DebugThread}

/** What the JavaFX desktop tells `everyui.debug.Debug` of itself: the categories asked for in the environment
  * (`EVERYUI_DEBUG`, the system property `everyui.debug`, and the idle audit's `EVERYUI_IDLE_AUDIT=1`, as `idle`);
  * where a call came from (the stack); the JVM's heap (in use, committed, after the last collection, `-Xmx`) and its collections,
  * every collector's; and the
  * process's threads: the JVM's by their names with their CPU, and where the system has /proc (Linux) the native ones
  * beside them (a GL driver's, GLib's) with their CPU and switches. JavaFX says nothing of its loop beyond what
  * `Debug` counts itself (the calls posted, the timers asked, the frames). */
object DebugProbe {
  def asked(): String = List(sys.env.getOrElse("EVERYUI_DEBUG", ""), sys.props.getOrElse("everyui.debug", ""),
    if (sys.env.get("EVERYUI_IDLE_AUDIT").contains("1")) "idle" else "").filter(_.nonEmpty).mkString(",")

  /** Where the call came from: the app's frames, or EveryUI's components'. */
  def caller(): String = DebugStack.pick(new Throwable().getStackTrace.toList.map(_.toString))

  def heap(): DebugHeap = {
    val r = Runtime.getRuntime
    DebugHeap((r.totalMemory - r.freeMemory).toDouble, r.maxMemory.toDouble, "", r.totalMemory.toDouble, afterGc())
  }

  /** What the last collection left in use, in bytes: the heap's pools after it, as the collector that ran last says
    * them (`GcInfo.getMemoryUsageAfterGc`; a young collection's is the old generation as it was, garbage in it and all,
    * until one collects that); -1 before the first collection and where the JVM says none. */
  private def afterGc(): Double = try {
    import scala.jdk.CollectionConverters.*
    val heapPools = java.lang.management.ManagementFactory.getMemoryPoolMXBeans.asScala
      .filter(_.getType == java.lang.management.MemoryType.HEAP).map(_.getName).toSet
    val last = java.lang.management.ManagementFactory.getGarbageCollectorMXBeans.asScala.toList.flatMap {
      case b: com.sun.management.GarbageCollectorMXBean => Option(b.getLastGcInfo).toList
      case _ => Nil
    }
    if (last.isEmpty) -1.0
    else last.maxBy(_.getEndTime).getMemoryUsageAfterGc.asScala.collect {
      case (pool, usage) if heapPools.contains(pool) => usage.getUsed
    }.sum.toDouble
  } catch { case _: Throwable => -1.0 }

  /** The collections so far that stopped the program (a concurrent cycle's bean, G1's and ZGC's, is passed over: it runs
    * beside it), and their ms; -1 where the JVM tells none. */
  def collections(): Double = beans(_.getCollectionCount)
  def collectedMs(): Double = beans(_.getCollectionTime)

  private def beans(of: java.lang.management.GarbageCollectorMXBean => Long): Double = try {
    var sum = 0.0
    java.lang.management.ManagementFactory.getGarbageCollectorMXBeans.forEach { b =>
      if (!b.getName.contains("Concurrent") && !b.getName.contains("Cycles")) sum += math.max(0L, of(b)).toDouble
    }
    sum
  } catch { case _: Throwable => -1.0 }

  /** How many threads the process has: /proc/self/task's entries counted without reading each where there is /proc
    * (the summary's count, every report), else the JVM's. */
  def threadCount(): Int = Option(new java.io.File("/proc/self/task").list).map(_.length)
    .getOrElse(java.lang.management.ManagementFactory.getThreadMXBean.getThreadCount)

  /** The JVM's threads by their whole names, with the native ones (a driver's, GLib's) Linux has beside them. */
  def threads(): List[DebugThread] = {
    val jvm = jvmThreads()
    jvm ++ DebugProbe.native(procThreads(), jvm)
  }

  /** Of `proc`, the threads that are none of `jvm`'s: Linux knows a Java thread by its name cut to 15 bytes, a long one
    * as its first seven characters, "..", and its last six. */
  private[everyui] def native(proc: List[DebugThread], jvm: List[DebugThread]): List[DebugThread] = {
    val cut = jvm.map(t => if (t.name.length <= 15) t.name else t.name.take(7) + ".." + t.name.takeRight(6)).toSet
    proc.filterNot(t => cut.contains(t.name))
  }

  def threadNote(): String = "the JVM tells no threads"

  def loop(on: Boolean): Unit = ()
  def loopReport(): List[String] = Nil
  def handlers(): String = ""

  // Linux's: each thread's name, CPU in ticks of 10 ms, and switches
  private def procThreads(): List[DebugThread] =
    Option(new java.io.File("/proc/self/task").listFiles).map(_.toList).getOrElse(Nil).flatMap { task =>
      try {
        def read(name: String) = new String(java.nio.file.Files.readAllBytes(new java.io.File(task, name).toPath), "UTF-8")
        val stat = read("stat")
        val name = stat.substring(stat.indexOf('(') + 1, stat.lastIndexOf(')'))
        val fields = stat.substring(stat.lastIndexOf(')') + 2).split(' ')
        val switches = read("status").split('\n').filter(_.contains("ctxt_switches"))
          .map(_.split("\\s+").last.toLong).sum
        Some(DebugThread(name, task.getName, (fields(11).toLong + fields(12).toLong).toDouble * 10.0, switches.toDouble))
      } catch { case _: Throwable => None }
    }

  // the JVM's own: each live thread's name and its CPU, where the JVM measures it
  private def jvmThreads(): List[DebugThread] = try {
    val bean = java.lang.management.ManagementFactory.getThreadMXBean
    bean.getThreadInfo(bean.getAllThreadIds).toList.filter(_ != null).map { t =>
      val ns = try bean.getThreadCpuTime(t.getThreadId) catch { case _: Throwable => -1L }
      DebugThread(t.getThreadName, t.getThreadId.toString, if (ns >= 0L) ns.toDouble / 1.0e6 else -1.0, -1.0)
    }
  } catch { case _: Throwable => Nil }
}

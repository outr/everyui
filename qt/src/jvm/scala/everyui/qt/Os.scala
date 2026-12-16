package everyui.qt

import java.io.RandomAccessFile

/** What the Qt backend asks of the system beside the Qt layer, on the JVM: the process's number, a file locked while
  * `f` runs (another window waits for it), the command that starts this program again, and a class of an optional
  * module made by its name (the web guests, the players). Scala Native's edition (qt/src/native) has the same over
  * POSIX. */
object Os {
  def pid(): Long = ProcessHandle.current().pid()

  /** `f` with the lock on the file at `path` held. */
  def exclusive(path: String)(f: => Unit): Unit = {
    val file = try Some(new RandomAccessFile(path, "rw")) catch { case _: Exception => None }
    try {
      val lock = file.map(_.getChannel.lock())
      try f finally lock.foreach(_.release())
    }
    finally file.foreach(_.close())
  }

  /** This program as it was started, less the app's own arguments: `java` with the JVM's options, its class path and
    * the main class, or a native image's binary, as the kernel has its command line (/proc/self/cmdline: the backend is
    * Linux's, and the JDK's ProcessHandle.Info cuts a long one short). */
  def self(): List[String] = {
    val words = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("/proc/self/cmdline")), "UTF-8")
      .split('\u0000').toList
    val own = everyui.window.Windows.args.toList
    if (words.endsWith(own)) words.dropRight(own.length) else words.take(words.length - own.length)
  }

  /** The bytes of the heap in use: alive, and garbage not yet collected. */
  def used(): Long = Runtime.getRuntime.totalMemory - Runtime.getRuntime.freeMemory

  /** The heap the JVM has taken from the system (it gives some back as collections find it unused). */
  def committed(): Long = Runtime.getRuntime.totalMemory

  /** What the last collection left in use, in bytes: the heap's pools after it, as the JVM's collector that ran last
    * says them (`GcInfo.getMemoryUsageAfterGc`; a young collection's is the old generation as it was, garbage in it
    * and all, until one collects that); -1 before the first collection and where the JVM says none (a native image). */
  def afterGc(): Long = try {
    import scala.jdk.CollectionConverters.*
    val heapPools = java.lang.management.ManagementFactory.getMemoryPoolMXBeans.asScala
      .filter(_.getType == java.lang.management.MemoryType.HEAP).map(_.getName).toSet
    val last = java.lang.management.ManagementFactory.getGarbageCollectorMXBeans.asScala.toList.flatMap {
      case b: com.sun.management.GarbageCollectorMXBean => Option(b.getLastGcInfo).toList
      case _ => Nil
    }
    if (last.isEmpty) -1L
    else last.maxBy(_.getEndTime).getMemoryUsageAfterGc.asScala.collect {
      case (pool, usage) if heapPools.contains(pool) => usage.getUsed
    }.sum
  } catch { case _: Throwable => -1L }

  /** The collections so far that stopped the program and the nanoseconds they took (the JDK counts them in
    * milliseconds; a concurrent cycle's bean, G1's and ZGC's, is passed over: it runs beside the program). */
  def collections(): Long = beans(_.getCollectionCount)
  def collectedNs(): Long = beans(_.getCollectionTime) * 1000000L

  /** The collections done to their end: on the JVM each is as it is counted (`collections`). */
  def collectionsDone(): Long = collections()

  private def beans(of: java.lang.management.GarbageCollectorMXBean => Long): Long = {
    var sum = 0L
    java.lang.management.ManagementFactory.getGarbageCollectorMXBeans.forEach { b =>
      if (!b.getName.contains("Concurrent") && !b.getName.contains("Cycles")) sum += math.max(0L, of(b))
    }
    sum
  }

  /** The JVM's collectors, by their beans' names. */
  def collector(): String = {
    val names = scala.collection.mutable.ListBuffer.empty[String]
    java.lang.management.ManagementFactory.getGarbageCollectorMXBeans.forEach(b => names += b.getName)
    names.mkString(" + ")
  }

  /** The most the heap may grow to, in bytes (-Xmx). */
  def heapCap(): Long = Runtime.getRuntime.maxMemory

  /** The JVM's threads by their whole names, with their CPU in ms (/proc names a Java thread by 15 bytes of its
    * name). */
  def javaThreads(): List[everyui.debug.DebugThread] = try {
    val bean = java.lang.management.ManagementFactory.getThreadMXBean
    bean.getThreadInfo(bean.getAllThreadIds).toList.filter(_ != null).map { t =>
      val ns = try bean.getThreadCpuTime(t.getThreadId) catch { case _: Throwable => -1L }
      val ms = if (ns >= 0L) ns.toDouble / 1.0e6 else -1.0
      everyui.debug.DebugThread(t.getThreadName, t.getThreadId.toString, ms, -1.0)
    }
  } catch { case _: Throwable => Nil }

  /** The CPU time the calling thread has had so far, in nanoseconds (the kernel's count of its running, which a
    * thread kept off a core by the machine's other work does not add to, as the clock does), or -1 where the JVM says
    * none. */
  def threadCpuNs(): Long = try threads.getCurrentThreadCpuTime catch { case _: Throwable => -1L }

  private lazy val threads = java.lang.management.ManagementFactory.getThreadMXBean

  /** The calling thread named for the system: the JVM names its threads itself. */
  def nameThread(name: String): Unit = ()

  /** The JVM's tenured heap (the old generation, where what lives on ends up) watched with a collection usage
    * threshold: `tell` told, on the JVM's notification thread, each time a collection leaves it past 85% of the most it
    * may hold, critical past 95%. Whether it is watched: not where no heap pool takes such a threshold (a native image,
    * some collectors). Scala Native's edition watches nothing. Once. */
  def watchHeap(tell: everyui.MemoryPressure => Unit): Boolean = synchronized {
    if (heapWatched) false
    else {
      heapWatched = true
      try {
        import java.lang.management.{ManagementFactory, MemoryNotificationInfo, MemoryType}
        import scala.jdk.CollectionConverters.*
        val pools = ManagementFactory.getMemoryPoolMXBeans.asScala.toList.filter(p => p.getType == MemoryType.HEAP &&
          p.isCollectionUsageThresholdSupported && p.getUsage != null && p.getUsage.getMax > 0L)
        val tenured = pools.find(p => p.getName.toLowerCase.contains("old") || p.getName.toLowerCase.contains("tenured"))
          .orElse(if (pools.isEmpty) None else Some(pools.maxBy(_.getUsage.getMax)))
        tenured.exists { pool =>
          val max = pool.getUsage.getMax
          pool.setCollectionUsageThreshold(math.max(1L, (max.toDouble * 0.85).toLong))
          ManagementFactory.getMemoryMXBean.asInstanceOf[javax.management.NotificationEmitter].addNotificationListener(
            new javax.management.NotificationListener {
              override def handleNotification(n: javax.management.Notification, handback: AnyRef): Unit =
                if (n.getType == MemoryNotificationInfo.MEMORY_COLLECTION_THRESHOLD_EXCEEDED) n.getUserData match {
                  case data: javax.management.openmbean.CompositeData =>
                    val info = MemoryNotificationInfo.from(data)
                    if (info.getPoolName == pool.getName) {
                      val most = if (info.getUsage.getMax > 0L) info.getUsage.getMax else max
                      tell(if (info.getUsage.getUsed.toDouble >= most.toDouble * 0.95) everyui.MemoryPressure.Critical
                        else everyui.MemoryPressure.Moderate)
                    }
                  case _ => ()
                }
            }, null, null)
          true
        }
      } catch { case _: Throwable => false }
    }
  }
  private var heapWatched = false

  /** The class `name` made, where the build has it: an `Instantiable` of an optional module's. */
  def made[T](name: String): Option[T] =
    try Some(Class.forName(name).getDeclaredConstructor().newInstance().asInstanceOf[T])
    catch { case _: ClassNotFoundException => None }
}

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

  /** What the collector says of its heap: the bytes in use, the collections so far and the time they took, in
    * nanoseconds (the JDK counts it in milliseconds). */
  def heap(): (Long, Long, Long) = {
    val runtime = Runtime.getRuntime
    val beans = java.lang.management.ManagementFactory.getGarbageCollectorMXBeans
    var count = 0L
    var time = 0L
    beans.forEach(b => { count += math.max(0L, b.getCollectionCount); time += math.max(0L, b.getCollectionTime) })
    (runtime.totalMemory - runtime.freeMemory, count, time * 1000000L)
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

  /** The calling thread named for the system: the JVM names its threads itself. */
  def nameThread(name: String): Unit = ()

  /** The class `name` made, where the build has it: an `Instantiable` of an optional module's. */
  def made[T](name: String): Option[T] =
    try Some(Class.forName(name).getDeclaredConstructor().newInstance().asInstanceOf[T])
    catch { case _: ClassNotFoundException => None }
}

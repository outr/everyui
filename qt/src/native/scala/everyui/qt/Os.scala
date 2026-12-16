package everyui.qt

import scala.scalanative.reflect.Reflect
import scala.scalanative.unsafe.*

/** What the Qt backend asks of the system beside the Qt layer, on Scala Native: the process's number, a file locked
  * while `f` runs (another window waits for it), the command that starts this program again, and a class of an
  * optional module made by its name (the web guests, the players). The JVM's edition (qt/src/jvm) has the same over the
  * JDK. */
object Os {
  def pid(): Long = scala.scalanative.posix.unistd.getpid().toLong

  /** `f` with the lock on the file at `path` held. */
  def exclusive(path: String)(f: => Unit): Unit = {
    val fd = Zone.acquire { implicit z => Posix.open(toCString(path), 64 | 2 | 524288, 384) }   // O_CREAT | O_RDWR | O_CLOEXEC, 0600
    try {
      if (fd >= 0) Posix.flock(fd, 2)   // LOCK_EX
      f
    }
    finally if (fd >= 0) Posix.close(fd)
  }

  /** This binary, to start another window with. */
  def self(): List[String] = List(
    try java.nio.file.Files.readSymbolicLink(java.nio.file.Paths.get("/proc/self/exe")).toString
    catch { case _: Exception => "/proc/self/exe" })

  /** The class `name` made, where the build has it: an `Instantiable` of an optional module's. */
  def made[T](name: String): Option[T] =
    Reflect.lookupInstantiatableClass(name).map(_.newInstance().asInstanceOf[T])

  /** Memory pressure watched: nothing here, where the collector's heap has no threshold to say it by (its most is the
    * machine's memory unless the launch caps it), so `tell` is never told. The JVM's edition watches the tenured heap. */
  def watchHeap(tell: everyui.MemoryPressure => Unit): Boolean = false

  /** The heap the collector has taken from the system so far (it grows as collections take too long or leave it more
    * than half full, and never gives back), in bytes. */
  def committed(): Long = scala.scalanative.runtime.GC.getUsedHeapSize().toLong

  /** The bytes in use now, alive or not yet collected: -1, as Immix, Commix and Boehm say no such figure; with no
    * collector (`GC.none`) every byte allocated, none ever freed. */
  def used(): Long =
    if (scala.scalanative.meta.LinktimeInfo.garbageCollector == "none") scala.scalanative.runtime.GC.getUsedHeapSize().toLong
    else -1L

  /** What the last collection left in use, in bytes, from Commix's own counts (everyui-qt-gc's `everyui_gc.c`, which
    * EveryUIQtPlugin compiles against the linked nativelib): the blocks its sweep did not free less the free lines of
    * those it recycled, so to the collector's 256-byte line, a little over the bytes alive. -1 before the first
    * collection, and under Immix, Boehm and none, whose counts do not keep it (Immix takes from them as the program
    * allocates). */
  def afterGc(): Long = GcProbe.everyui_gc_after_bytes()

  /** The collections so far and the nanoseconds they took, as the collector counts them: Immix's from the threads
    * stopped to the world let go, Commix's to its sweep done (which runs beside the program after the stop); -1 with no
    * collector, `GC.none`. A collection is counted as its marking ends, with every thread stopped (Scala Native's
    * `scalanative_GC_completedMarkCycle`), so a frame it stopped sees it at once: Commix adds to its own total only when
    * its sweep is done, a frame or more later. Plain reads, cheap enough for every frame. */
  def collections(): Long = {
    val gc = scala.scalanative.meta.LinktimeInfo.garbageCollector
    if (gc == "immix" || gc == "commix") Hooks.completedMarkCycle.toLong
    else scala.scalanative.runtime.GC.getStatsCollectionTotal().toLong
  }
  def collectedNs(): Long = scala.scalanative.runtime.GC.getStatsCollectionDurationTotal().toLong

  /** The collections done to their end, Commix's sweep and all (`collections` counts each as its marking ends), -1
    * with no collector: once it is as many as `collections`, no sweep is running for what the last collection left. */
  def collectionsDone(): Long = scala.scalanative.runtime.GC.getStatsCollectionTotal().toLong

  /** The collector the binary was linked with (`immix`, `commix` with the threads it marks and sweeps on, `none`). */
  def collector(): String = {
    val gc = scala.scalanative.meta.LinktimeInfo.garbageCollector
    if (gc == "commix") gc + " on " + sys.env.getOrElse("GC_NPROCS", "its own count of") + " threads" else gc
  }

  /** The most the collector's heap may grow to, in bytes (GC_MAXIMUM_HEAP_SIZE, or the machine's memory). */
  def heapCap(): Long = scala.scalanative.runtime.GC.getMaxHeapSize().toLong

  /** No threads of Java's own here: every one is the system's, by the name it is given (`nameThread`). */
  def javaThreads(): List[everyui.debug.DebugThread] = Nil

  /** The CPU time the calling thread has had so far, in nanoseconds (the kernel's count of its running,
    * CLOCK_THREAD_CPUTIME_ID, which a thread kept off a core by the machine's other work does not add to, as the clock
    * does), or -1 where the system says none. */
  def threadCpuNs(): Long = {
    val ts = stackalloc[CLongLong](2)
    if (Posix.clock_gettime(3, ts) != 0) -1L else ts(0) * 1000000000L + ts(1)   // CLOCK_THREAD_CPUTIME_ID
  }

  /** The calling thread named `name` for the system (its first 15 bytes), so `top -H` and /proc tell it apart: Scala
    * Native gives a thread no name of its own, every one the program's. */
  def nameThread(name: String): Unit =
    Zone.acquire { implicit z => Posix.pthread_setname_np(Posix.pthread_self(), toCString(name.take(15))) }

  @extern private object GcProbe {
    def everyui_gc_after_bytes(): CLongLong = extern
  }

  @extern private object Hooks {
    @name("scalanative_GC_completedMarkCycle") var completedMarkCycle: CUnsignedLongLong = extern
  }

  @extern private object Posix {
    def pthread_self(): CUnsignedLong = extern
    def pthread_setname_np(thread: CUnsignedLong, name: CString): CInt = extern
    def open(path: CString, flags: CInt, mode: CInt): CInt = extern
    @blocking def flock(fd: CInt, operation: CInt): CInt = extern
    def close(fd: CInt): CInt = extern
    def clock_gettime(clock: CInt, ts: Ptr[CLongLong]): CInt = extern
  }
}

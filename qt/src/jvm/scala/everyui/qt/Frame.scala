package everyui.qt

import java.lang.foreign.{Arena, MemorySegment, ValueLayout}
import java.nio.charset.StandardCharsets

/** Room for one call's words and out-values on the JVM: on the thread that draws, a slice of one scratch segment,
  * marked as the call begins and given back as it ends (a call made from a callback inside another ends first, so they
  * unwind in order), with anything larger than the scratch in an arena of the call's own; on any other thread, an
  * arena of the call's own. */
final class Frame private (mark: Long, private var arena: Arena) {
  /** `bytes` of room, 8-aligned, for the call. */
  def allocate(bytes: Long): MemorySegment = {
    val n = math.max(1L, bytes)
    if (mark >= 0L) {
      val at = (Frame.top + 7L) & ~7L
      if (at + n <= Frame.Size) {
        Frame.top = at + n
        return Frame.scratch.asSlice(at, n)
      }
    }
    if (arena == null) arena = Arena.ofConfined()
    arena.allocate(n, 8L)
  }

  /** `s` as NUL-terminated UTF-8 ("" for null). */
  def str(s: String): MemorySegment = {
    val b = if (s == null) Frame.NoBytes else s.getBytes(StandardCharsets.UTF_8)
    val m = allocate(b.length + 1L)
    MemorySegment.copy(b, 0, m, ValueLayout.JAVA_BYTE, 0L, b.length)
    m.set(ValueLayout.JAVA_BYTE, b.length.toLong, 0.toByte)
    m
  }

  /** The first `n` of `b`. */
  def bytes(b: Array[Byte], n: Int): MemorySegment = {
    val m = allocate(n.toLong)
    MemorySegment.copy(b, 0, m, ValueLayout.JAVA_BYTE, 0L, n)
    m
  }

  /** The first `n` of `s`. */
  def shorts(s: Array[Short], n: Int): MemorySegment = {
    val m = allocate(2L * n)
    MemorySegment.copy(s, 0, m, ValueLayout.JAVA_SHORT, 0L, n)
    m
  }

  def close(): Unit = {
    if (mark >= 0L) Frame.top = mark
    if (arena != null) arena.close()
  }
}

object Frame {
  private val Size = 1L << 20
  private val NoBytes = new Array[Byte](0)
  private val scratch: MemorySegment = Arena.global().allocate(Size, 16L)
  private var top = 0L
  /** The thread that draws, whose alone the scratch is: the one that called eui_init. */
  @volatile private[everyui] var gui: Thread = null

  /** A frame for a call on this thread, to close as the call ends. */
  def open(): Frame = if (Thread.currentThread() eq gui) new Frame(top, null) else new Frame(-1L, null)

  /** `f` given a frame, closed as it ends. */
  inline def apply[T](inline f: Frame => T): T = {
    val frame = open()
    try f(frame) finally frame.close()
  }

  /** The NUL-terminated UTF-8 at `p`; null where it is none. */
  def string(p: MemorySegment): String = if (p.address() == 0L) null else p.reinterpret(Long.MaxValue).getString(0L)
}

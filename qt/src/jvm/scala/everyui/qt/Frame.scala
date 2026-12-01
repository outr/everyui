package everyui.qt

import java.lang.foreign.{Arena, MemorySegment, ValueLayout}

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

  /** `s` as NUL-terminated UTF-8 ("" for null), encoded straight into the call's room as `getBytes` would (an unpaired
    * surrogate as "?"), with nothing made on the way: a styled run's six words at every token of a streamed reply. */
  def str(s: String): MemorySegment = {
    val text = if (s == null) "" else s
    var n = 0L
    var i = 0
    while (i < text.length) {
      val c = text.charAt(i)
      val pair = Frame.paired(text, i)
      n += (if (c < 0x80) 1 else if (c < 0x800) 2 else if (pair) 4 else if (Character.isSurrogate(c)) 1 else 3)
      i += (if (pair) 2 else 1)
    }
    val m = allocate(n + 1L)
    var k = 0L
    i = 0
    while (i < text.length) {
      val c = text.charAt(i)
      if (c < 0x80) k = Frame.put(m, k, c)
      else if (c < 0x800) {
        k = Frame.put(m, k, 0xC0 | (c >> 6))
        k = Frame.put(m, k, 0x80 | (c & 0x3F))
      }
      else if (Frame.paired(text, i)) {
        val p = Character.toCodePoint(c, text.charAt(i + 1))
        k = Frame.put(m, k, 0xF0 | (p >> 18))
        k = Frame.put(m, k, 0x80 | ((p >> 12) & 0x3F))
        k = Frame.put(m, k, 0x80 | ((p >> 6) & 0x3F))
        k = Frame.put(m, k, 0x80 | (p & 0x3F))
        i += 1
      }
      else if (Character.isSurrogate(c)) k = Frame.put(m, k, '?')
      else {
        k = Frame.put(m, k, 0xE0 | (c >> 12))
        k = Frame.put(m, k, 0x80 | ((c >> 6) & 0x3F))
        k = Frame.put(m, k, 0x80 | (c & 0x3F))
      }
      i += 1
    }
    Frame.put(m, k, 0)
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
  private val scratch: MemorySegment = Arena.global().allocate(Size, 16L)
  private var top = 0L
  /** The thread that draws, whose alone the scratch is: the one that called eui_init. */
  @volatile private[everyui] var gui: Thread = null

  // byte `b` put at `k` in `m`: where the next goes
  private def put(m: MemorySegment, k: Long, b: Int): Long = {
    m.set(ValueLayout.JAVA_BYTE, k, b.toByte)
    k + 1L
  }
  // whether `s` holds a surrogate pair at `i`
  private def paired(s: String, i: Int): Boolean =
    Character.isHighSurrogate(s.charAt(i)) && i + 1 < s.length && Character.isLowSurrogate(s.charAt(i + 1))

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

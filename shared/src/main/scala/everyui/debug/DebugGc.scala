package everyui.debug

import everyui.render.DebugProbe

/** The collector's collections as `Debug` sees them, from the count and the time the platform keeps of them
  * (`DebugProbe.collections`, `DebugProbe.collectedMs`: Scala Native's Immix and Commix, the JVM's collectors,
  * Android's ART; none on the web, a Roku or an Apple TV), looked at as each frame begins and ends (perf) and as the
  * memory report is said. A collection stops every thread that runs the program's code, so one found within a frame
  * held it. A look that finds one more collection knows its time, and one that finds several their mean, so `longest`
  * is the longest collection where the looks came that often (every frame) and the longest mean otherwise; Commix
  * adds a collection's time once its sweep is done, beside the program, so its time may come a look after its count. */
private[debug] object DebugGc {
  private var count = -1.0
  private var ms = -1.0
  /** What the last look found: the collections since the look before, and the ms collecting added since. */
  var found: Double = 0.0
  var foundMs: Double = 0.0
  /** The report's window: the collections in it, their ms and the longest. */
  var collections: Double = 0.0
  var collectedMs: Double = 0.0
  var longest: Double = 0.0

  /** Whether the platform counts its collections. */
  def known: Boolean = count >= 0.0

  /** Since the program started, as the last look found them: the collections, and their ms (-1 where not counted). */
  def total: Double = count
  def totalMs: Double = ms

  /** Counting from now, a window begun. */
  def start(): Unit = {
    look()
    window()
  }

  /** The collections since the last look. */
  def look(): Unit = {
    val n = DebugProbe.collections()
    val t = DebugProbe.collectedMs()
    found = if (n >= 0.0 && count >= 0.0 && n > count) n - count else 0.0
    foundMs = if (t >= 0.0 && ms >= 0.0 && t > ms) t - ms else 0.0
    collections += found
    collectedMs += foundMs
    if (foundMs > 0.0) longest = math.max(longest, foundMs / math.max(1.0, found))
    count = n
    ms = t
  }

  /** The report's window closed: its counts begin again. */
  def window(): Unit = {
    collections = 0.0
    collectedMs = 0.0
    longest = 0.0
  }

  /** What the last look found, as a line says it: `1 in 2836.4ms`, or `1` where its time is still to come. */
  def foundText: String =
    math.round(found).toString + (if (foundMs > 0.0) " in " + everyui.perf.FrameLog.tenths(foundMs) + "ms" else "")
}

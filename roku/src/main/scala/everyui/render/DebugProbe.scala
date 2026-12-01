package everyui.render

import everyui.debug.{DebugHeap, DebugThread}

/** What a Roku tells `everyui.debug.Debug` of itself: no stack to read, no threads of the channel's to tell
  * (BrightScript runs on the render thread and in Task nodes, which the channel cannot list), and of its memory the
  * share of the channel's limit in use (`roAppMemoryMonitor`, -1 where the firmware has none) and its level. The
  * categories come from the launch parameter `debug` (and `idleAudit=1`), read by `Debug` itself. */
object DebugProbe {
  def asked(): String = ""
  def caller(): String = ""
  def heap(): DebugHeap = {
    val pct = Platform.memoryUsedPct()
    val level = Platform.memoryLevel()
    DebugHeap(-1.0, -1.0, (if (pct >= 0) pct.toString + "% of the channel's limit" else "") +
      (if (level.nonEmpty) (if (pct >= 0) ", " else "") + "level " + level else ""), -1.0, -1.0)
  }
  /** No collections told: -1. */
  def collections(): Double = -1.0
  def collectedMs(): Double = -1.0
  def threads(): List[DebugThread] = Nil
  def threadCount(): Int = -1
  def threadNote(): String = "a Roku runs the channel on its render thread and Task nodes, which it cannot list"
  def loop(on: Boolean): Unit = ()
  def loopReport(): List[String] = Nil
  def handlers(): String = ""
}

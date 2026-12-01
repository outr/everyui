package everyui.render

import everyui.debug.{DebugHeap, DebugThread}

/** What an Apple TV tells `everyui.debug.Debug` of itself: nothing beyond what `Debug` counts in the shared layer (no
  * stack, threads or heap read through the Swift runtime yet). The categories come from the launch argument `debug`
  * (and `idleAudit=1`), read by `Debug` itself. */
object DebugProbe {
  def asked(): String = ""
  def caller(): String = ""
  def heap(): DebugHeap = DebugHeap(-1.0, -1.0, "", -1.0, -1.0)
  /** No collections told: -1. */
  def collections(): Double = -1.0
  def collectedMs(): Double = -1.0
  def threads(): List[DebugThread] = Nil
  def threadCount(): Int = -1
  def threadNote(): String = "the Swift runtime tells no threads"
  def loop(on: Boolean): Unit = ()
  def loopReport(): List[String] = Nil
  def handlers(): String = ""
}

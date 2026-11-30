package everyui.debug

/** What the platform says of its heap (`DebugProbe.heap`): the bytes in use and the most it may grow to, and anything
  * else it says (`note`); -1 where it says nothing of one. On Scala Native `used` is the heap as far as it has grown
  * (Immix and Commix tell no live size); on the web it is the script heap of `performance.memory` where the engine has
  * it. Its collections are `DebugProbe.collections` and `DebugProbe.collectedMs`. */
case class DebugHeap(used: Double, cap: Double, note: String)

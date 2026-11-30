package everyui.debug

/** What the platform says of its heap (`DebugProbe.heap`): the bytes in use and the most it may grow to, the
  * collections so far and the ms they took, and anything else it says (`note`); -1 where it says nothing of one. On
  * Scala Native `used` is the heap as far as it has grown (Immix tells no live size); on the web it is the script
  * heap of `performance.memory` where the engine has it, with no collections. */
case class DebugHeap(used: Double, cap: Double, collections: Double, collectionMs: Double, note: String)

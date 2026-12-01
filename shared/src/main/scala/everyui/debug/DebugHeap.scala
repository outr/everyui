package everyui.debug

/** What the platform says of its heap (`DebugProbe.heap`), in bytes, -1 where it says nothing of one:
  *  - `used`: in use now, alive and garbage not yet collected (the JVM's, ART's, the web's `performance.memory` where
  *    the engine has it). Scala Native's Immix, Commix and Boehm say no such figure (-1); with no collector it is every
  *    byte allocated.
  *  - `cap`: the most it may grow to (`-Xmx`, `GC_MAXIMUM_HEAP_SIZE`, the web's limit).
  *  - `note`: anything else the platform says, in words.
  *  - `committed`: the heap taken from the system so far (the JVM's and ART's total, Scala Native's heap as far as it
  *    has grown, which it never gives back, the web's total script heap). It is not what is alive: a heap grows as
  *    collections take long or leave it more than half full.
  *  - `afterGc`: what the last collection left in use, the figure that says what an app holds (a leak climbs in it from
  *    collection to collection). The JVM's: its heap's pools after the collector that ran last (a young collection's
  *    counts the old generation as it was). Scala Native's Commix: the blocks its sweep did not free, less the free lines
  *    of those it recycled, so to its 256-byte line, a little over the bytes alive. Not available (-1) under Immix,
  *    Boehm or none, whose counts do not keep it (Immix takes from them as the program allocates), on ART, the web, a
  *    Roku or an Apple TV, and anywhere before the first collection.
  * Its collections are `DebugProbe.collections` and `DebugProbe.collectedMs`. */
case class DebugHeap(used: Double, cap: Double, note: String, committed: Double, afterGc: Double)

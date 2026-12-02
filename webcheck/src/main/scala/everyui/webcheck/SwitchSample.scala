package everyui.webcheck

/** One switch as SwitchCheck measured it: the main thread's tasks from the press until 1.5 s after it, all together
  * and the longest, by the clock and as the thread's own time (ms); EveryUI's counters (reads after a write, reads,
  * writes, sizes measured, words fitted); the hit tests over it and their time; and what was written before the reads
  * after a write. */
case class SwitchSample(wall: Double, cpu: Double, longestWall: Double, longestCpu: Double, forced: Int, reads: Int,
                        writes: Int, measured: Int, fits: Int, hits: Int, hitMs: Double, forcedOf: String)

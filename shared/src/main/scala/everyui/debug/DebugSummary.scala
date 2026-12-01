package everyui.debug

import everyui.perf.FrameLog.{megabytes, tenths}

/** `Debug`'s summary (`DebugCategory.Summary`): a line every `Debug.every` seconds of the frames a second the loop ran,
  * the wakeups a second (the frame loop woken, timers asked, calls posted, where events is on to count them), the
  * heap in use and its cap (where the platform says none in use, Scala Native, the heap committed), the components
  * alive, and the threads:
  * {{{
  *   [debug summary] summary | fps=0.0 frames=0 wakeups=0.4/s heap=41.2/2048.0 MB components=412 threads=19
  * }}} */
object DebugSummary {
  private var frames = 0

  private[debug] def start(): Unit = frames = 0

  /** A frame of the loop ran. */
  private[everyui] def framed(): Unit = frames += 1

  /** The window's line, `seconds` long. */
  private[debug] def report(seconds: Double): Unit = {
    val heap = everyui.render.DebugProbe.heap()
    val threads = DebugThreads.countNow()
    Debug.say(DebugCategory.Summary, "summary", "", List("fps" -> tenths(frames.toDouble / seconds),
      "frames" -> frames.toString) ++
      (if (Debug.events) List("wakeups" -> (tenths(DebugEvents.wakeupsNow.toDouble / seconds) + "/s")) else Nil) ++
      List("heap" -> heapNow(heap),
        "components" -> everyui.component.Component.liveNow.toString) ++
      (if (threads >= 0) List("threads" -> threads.toString) else Nil))
  }

  /** The heap in use of its cap, or where the platform says no figure in use (Scala Native) the heap committed, said
    * so; else the platform's words. */
  private def heapNow(heap: DebugHeap): String = {
    val of = "/" + (if (heap.cap > 0.0) megabytes(heap.cap) else "?") + " MB"
    if (heap.used >= 0.0) megabytes(heap.used) + of
    else if (heap.committed >= 0.0) megabytes(heap.committed) + of + " committed"
    else if (heap.note.nonEmpty) heap.note
    else "?"
  }

  /** The window's counts begun again. */
  private[debug] def window(): Unit = frames = 0
}

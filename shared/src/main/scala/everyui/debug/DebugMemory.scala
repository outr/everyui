package everyui.debug

import everyui.component.Component
import everyui.image.ImageBudget
import everyui.perf.FrameLog.{megabytes, tenths}

/** `Debug`'s memory (`DebugCategory.Memory`). Each window says the heap (`DebugProbe.heap`: in use, committed, what the
  * last collection left, the most it may grow to, the collections in the window, their time and the longest, and those
  * since the start (`DebugGc`), and the platform's own words),
  * how many nodes have handlers where the platform counts them (Qt's), and the components: alive
  * (`Component.liveNow`), made and disposed of in the window, the kinds alive the most (counted from when memory was
  * turned on, `Component.countKinds`), and the pictures drawn and kept out of sight. As they come it says each
  * component taken out of its container and, by the end of that turn, neither disposed of nor put back (a leak
  * suspect: what it was bound to holds it, and all it holds), with the containers it was taken out of; and each large
  * allocation, `Debug.largeBytes` or more (a picture decoded, a request's or a socket frame's body, an app's own
  * through `Debug.large`), with what holds it. */
object DebugMemory {
  private var made = 0
  private var disposed = 0
  private var suspects = 0
  // whether kinds were counted for this, and are no longer when it stops (an app's own count is left as it is)
  private var kindsOwn = false

  private[debug] def start(): Unit = {
    made = 0
    disposed = 0
    kindsOwn = !Component.countingKinds
    Component.countKinds()
  }

  private[debug] def stop(): Unit = if (kindsOwn) {
    kindsOwn = false
    Component.uncountKinds()
  }

  /** A component made, and one disposed of: counted on the thread that draws. */
  private[everyui] def madeOne(): Unit = made += 1
  private[everyui] def disposedOne(): Unit = disposed += 1

  /** `c` was taken out of the container `from` names (`Debug.owner`) and by its turn's end was neither disposed of
    * nor put back. */
  private[everyui] def undisposed(c: Component, from: String): Unit = {
    suspects += 1
    Debug.say(DebugCategory.Memory, "undisposed", from + " > " + c.getClass.getSimpleName + " (taken out)",
      List("kind" -> c.kind, "fix" -> "dispose() it, or mark it Component.heldAside where it is kept to be put back"))
  }

  /** A picture decoded at `width` by `height` for `view`, 4 bytes a pixel: said where that is large, once the turn is
    * done. */
  private[everyui] def decoded(view: Component, width: Double, height: Double, source: String): Unit = {
    val bytes = math.max(0.0, width) * math.max(0.0, height) * 4.0
    // named once its turn is done, by when a picture decoded as its view is made is in its place
    if (bytes >= Debug.largeBytes) {
      val why = "decoded " + math.round(width).toString + "x" + math.round(height).toString + " from " +
        (if (source.length > 120) source.substring(0, 120) + "…" else source)
      Debug.post(() => large("picture", bytes, Debug.owner(view), why))
    }
  }

  private[debug] def large(kind: String, bytes: Double, owner: String, reason: String): Unit =
    Debug.say(DebugCategory.Memory, "large " + kind, owner, List("bytes" -> Debug.bytes(bytes), "why" -> reason))

  /** The heap now, a line's fields: `used` (in use now, `?` where the platform does not say), `committed` and `afterGc`
    * (what the last collection left) where it says them, `cap`, and where it counts its collections those of the
    * window (`gc`, `longest`) and since the start (`gcTotal`), which a window with none (`gc=0`) still shows. */
  private[debug] def heapFields(): List[(String, String)] = {
    val heap = everyui.render.DebugProbe.heap()
    DebugGc.look()
    List("used" -> (if (heap.used >= 0.0) megabytes(heap.used) + " MB" else "?")) ++
      (if (heap.committed >= 0.0) List("committed" -> (megabytes(heap.committed) + " MB")) else Nil) ++
      (if (heap.afterGc >= 0.0) List("afterGc" -> (megabytes(heap.afterGc) + " MB")) else Nil) ++
      List("cap" -> (if (heap.cap > 0.0) megabytes(heap.cap) + " MB" else "?")) ++
      (if (DebugGc.known) List("gc" -> (math.round(DebugGc.collections).toString + " in " + tenths(DebugGc.collectedMs) +
        "ms"), "longest" -> (tenths(DebugGc.longest) + "ms"), "gcTotal" -> (math.round(DebugGc.total).toString + " in " +
        tenths(math.max(0.0, DebugGc.totalMs)) + "ms")) else Nil) ++
      (if (heap.note.nonEmpty) List("platform" -> heap.note) else Nil)
  }

  /** The window's memory, `seconds` long. */
  private[debug] def report(seconds: Double): Unit = {
    Debug.say(DebugCategory.Memory, "heap", "", heapFields())
    val handlers = everyui.render.DebugProbe.handlers()
    if (handlers.nonEmpty) Debug.say(DebugCategory.Memory, "handlers", "", List("nodes" -> handlers))
    val kinds = Component.liveByKind().toList.sortBy(e => -e._2).take(10).map(e => e._1 + " " + e._2.toString)
      .mkString(", ")
    Debug.say(DebugCategory.Memory, "components", "", List("live" -> Component.liveNow.toString,
      "made" -> made.toString, "disposed" -> disposed.toString, "suspects" -> suspects.toString, "kinds" -> kinds,
      "pictures" -> (megabytes(ImageBudget.heldBytes) + " MB in " + ImageBudget.held.toString),
      "keptOutOfSight" -> (megabytes(ImageBudget.keptBytes) + " MB in " + ImageBudget.keptCount.toString)))
    made = 0
    disposed = 0
  }
}

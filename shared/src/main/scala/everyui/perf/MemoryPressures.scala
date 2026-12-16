package everyui.perf

import everyui.MemoryPressure
import everyui.render.Platform

/** What happens as the platform says memory is short (`Platform.onMemoryPressure`, which is `listen` on every
  * platform): EveryUI's own caches let go first (each backend's decoded pictures, those `ImageBudget` keeps out of
  * sight, the art `VectorIcon` read, and whatever else is said with `cache`), then the app told, on the thread that
  * draws. Each backend says it with `press` as its platform tells it: Android's onTrimMemory and onLowMemory, a desktop
  * JVM's tenured heap past a threshold after a collection (JavaFX and Qt on the JVM), a browser's heap near its limit
  * where it says (Chromium's `performance.memory`), tvOS's memory warning and a Roku's memory warning and device level;
  * never elsewhere (Qt on Scala Native, a browser that does not say).
  *
  * A pressure no stronger than one told less than `quietMs` before is not told again: Android tells each of the app's
  * components, and a heap stays past its threshold collection after collection.
  *
  * {{{
  *   Platform.onMemoryPressure(level => if (level == MemoryPressure.Critical) thumbnails.clear())
  *   MemoryPressures.press(MemoryPressure.Moderate)   // as a spec, or an app's own reckoning, says it
  * }}} */
object MemoryPressures {
  private var listeners: List[MemoryPressure => Unit] = Nil
  private var caches: List[MemoryPressure => Unit] = Nil
  private var lastLevel: Option[MemoryPressure] = None
  private var lastAt: Double = 0.0
  private var told: Int = 0

  /** How long, in ms, a pressure no stronger than the last is not told again. */
  var quietMs: Double = 5000.0

  /** `f` told each pressure from now on, after EveryUI's caches are let go; returns what stops it. */
  def listen(f: MemoryPressure => Unit): () => Unit = {
    listeners = listeners :+ f
    () => listeners = listeners.filterNot(_ eq f)
  }

  /** `drop` called at each pressure before anything listening is told: a cache of what can be had again (a backend's
    * decoded pictures, an app's own) let go. Returns what stops it. */
  def cache(drop: MemoryPressure => Unit): () => Unit = {
    caches = caches :+ drop
    () => caches = caches.filterNot(_ eq drop)
  }

  /** How many pressures have been told, and the last. */
  def pressed: Int = told
  def last: Option[MemoryPressure] = lastLevel

  /** `level` said by the platform (or an app, or a spec), on the thread that draws: the caches let go and what listens
    * told, each on its own (one that throws is reported through `everyui.error.Errors` and the rest go on), unless one
    * as strong or stronger was told less than `quietMs` before. */
  def press(level: MemoryPressure): Unit = {
    val now = Platform.ticks()
    val again = lastLevel.exists(l => rank(l) >= rank(level)) && now - lastAt < quietMs
    if (!again) {
      lastLevel = Some(level)
      lastAt = now
      told += 1
      Platform.log("memory: " + name(level) + " pressure, EveryUI's caches let go")
      caches.foreach(drop => attempt("letting a cache go", () => drop(level)))
      attempt("letting pictures out of sight go", () => everyui.image.ImageBudget.trim())
      attempt("letting icons' art go", () => everyui.draw.VectorIcon.forget())
      listeners.foreach(f => attempt("memory pressure", () => f(level)))
    }
  }

  /** The level's name, as the log says it. */
  def name(level: MemoryPressure): String = if (level == MemoryPressure.Critical) "critical" else "moderate"

  private def rank(level: MemoryPressure): Int = if (level == MemoryPressure.Critical) 2 else 1

  private def attempt(where: String, f: () => Unit): Unit =
    try f() catch { case t: Throwable => everyui.error.Errors.report(where, t) }

  /** As at launch, but for the backend's caches: a spec's. */
  private[everyui] def forget(): Unit = {
    listeners = Nil
    lastLevel = None
    lastAt = 0.0
    told = 0
    quietMs = 5000.0
  }
}

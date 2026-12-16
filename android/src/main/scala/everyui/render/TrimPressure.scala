package everyui.render

import everyui.MemoryPressure

/** Android's trim levels (`ComponentCallbacks2.TRIM_MEMORY_*`, by their values) as EveryUI's memory pressure. Plain
  * Scala, checked on the desktop (TrimPressureSpec). */
object TrimPressure {
  val RunningModerate: Int = 5
  val RunningLow: Int = 10
  val RunningCritical: Int = 15
  val UiHidden: Int = 20
  val Background: Int = 40
  val Moderate: Int = 60
  val Complete: Int = 80

  /** The pressure trim `level` is: RUNNING_MODERATE, RUNNING_LOW and BACKGROUND moderate (the device is getting
    * short); RUNNING_CRITICAL, MODERATE and COMPLETE critical (the app is near the head of the list of those to be
    * ended); none below, and none for UI_HIDDEN, which says only that the app went out of sight: letting its pictures go
    * then would have them load again, and flicker, as it comes back. */
  def of(level: Int): Option[MemoryPressure] =
    if (level == UiHidden) None
    else if (level == RunningCritical || level >= Moderate) Some(MemoryPressure.Critical)
    else if (level >= RunningModerate) Some(MemoryPressure.Moderate)
    else None
}

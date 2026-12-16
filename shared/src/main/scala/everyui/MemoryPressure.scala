package everyui

/** How short of memory the platform says the app is (`Platform.onMemoryPressure`). `Moderate`: memory is getting short,
  * or the app has gone out of sight, and what can be had again should be let go (Android's RUNNING_MODERATE,
  * RUNNING_LOW, UI_HIDDEN and BACKGROUND; a desktop JVM's tenured heap past 85% after a collection; a browser's heap past
  * 85% of its limit; a Roku's memory warning or the device's level gone low). `Critical`: the app is about to be ended
  * for it, and everything that is not needed now should go (Android's RUNNING_CRITICAL, MODERATE, COMPLETE and
  * onLowMemory; the tenured heap past 95%; a browser's heap past 95%; tvOS's memory warning; a Roku's device level gone
  * critical). */
enum MemoryPressure {
  case Moderate, Critical
}

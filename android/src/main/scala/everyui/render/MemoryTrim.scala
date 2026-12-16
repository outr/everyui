package everyui.render

import android.content.{ComponentCallbacks2, Context}
import everyui.MemoryPressure

/** Android's memory pressure (`ComponentCallbacks2`) as EveryUI's (`everyui.perf.MemoryPressures`): heard through the
  * application's callbacks (`watch`, as the process's runtime starts: an activity's, a service's, a widget's), and
  * through `EveryUIActivity`'s own onTrimMemory and onLowMemory, which an app's activity may override and call on to.
  * Android tells the application and each of its components the same level at once: those after the first are not
  * told again (`MemoryPressures.quietMs`). Each is on the main thread. */
object MemoryTrim {
  private var watched = false

  /** Android's trim `level` heard: told as its pressure (`TrimPressure`). */
  def trimmed(level: Int): Unit = TrimPressure.of(level).foreach(told)

  /** Android's onLowMemory heard: a critical pressure. */
  def low(): Unit = told(MemoryPressure.Critical)

  /** The application's callbacks heard from now on, and the backend's caches let go at each pressure
    * (`Host.dropCaches`). Once a process. */
  def watch(context: Context): Unit = {
    val first = synchronized {
      val was = watched
      watched = true
      !was
    }
    if (first) {
      everyui.perf.MemoryPressures.cache(level => Host.dropCaches(level))
      context.getApplicationContext.registerComponentCallbacks(new ComponentCallbacks2 {
        override def onTrimMemory(level: Int): Unit = trimmed(level)
        override def onLowMemory(): Unit = low()
        override def onConfigurationChanged(config: android.content.res.Configuration): Unit = ()
      })
    }
  }

  // said on the main thread, as Android says it there; one said elsewhere (an app's own) is handed to it
  private def told(level: MemoryPressure): Unit =
    if (android.os.Looper.myLooper() eq android.os.Looper.getMainLooper) everyui.perf.MemoryPressures.press(level)
    else new android.os.Handler(android.os.Looper.getMainLooper).post(() => everyui.perf.MemoryPressures.press(level))
}

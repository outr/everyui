package everyui.render

import everyui.health.{HealthStore, UnsupportedHealth}

/** Health data (`everyui.health.Health`) on Android: Health Connect, through everyui-health-android, whose store
  * (`everyui.health.HealthConnect`) is found by its name, so the backend never depends on the module or its client
  * library. An app that did not add the module, or did not name what it reads with `everyuiHealth` (whose shrinker
  * rules keep the store), finds none and answers as every other platform does: every call HealthUnsupported. */
object HealthAccess {
  private lazy val found: HealthStore =
    try {
      // a Scala object: its class, and the one instance it holds
      val module = Class.forName("everyui.health.HealthConnect$").getField("MODULE$")
      module.get(null).asInstanceOf[HealthStore]
    }
    catch { case _: Throwable => UnsupportedHealth }

  def store(): HealthStore = found
}

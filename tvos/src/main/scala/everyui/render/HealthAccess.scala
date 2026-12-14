package everyui.render

import everyui.health.{HealthStore, UnsupportedHealth}

/** Health data (`everyui.health.Health`). An Apple TV has no health store, and an iPhone's or an iPad's (HealthKit)
  * is not read yet, which comes as another HealthStore behind the same API: every call answers HealthUnsupported. */
object HealthAccess {
  def store(): HealthStore = UnsupportedHealth
}

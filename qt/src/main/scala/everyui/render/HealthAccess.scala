package everyui.render

import everyui.health.{HealthStore, UnsupportedHealth}

/** Health data (`everyui.health.Health`). The Linux desktop has no health store:
  * every call answers HealthUnsupported. */
object HealthAccess {
  def store(): HealthStore = UnsupportedHealth
}

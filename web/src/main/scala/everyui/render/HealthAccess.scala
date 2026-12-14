package everyui.render

import everyui.health.{HealthStore, UnsupportedHealth}

/** Health data (`everyui.health.Health`). The web has no health store a page can read:
  * every call answers HealthUnsupported. */
object HealthAccess {
  def store(): HealthStore = UnsupportedHealth
}

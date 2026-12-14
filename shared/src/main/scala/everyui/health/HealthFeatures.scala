package everyui.health

/** What the device's health store offers beside the records themselves (`Health.features`): medical records,
  * reading with the app closed (`background`), and reading further back than 30 days before the first grant
  * (`history`). Each is asked for only where it is offered; none where there is no store. */
case class HealthFeatures(medical: Boolean, background: Boolean, history: Boolean)

object HealthFeatures {
  val none: HealthFeatures = HealthFeatures(medical = false, background = false, history = false)
}

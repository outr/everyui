package everyui.health

/** Why a call to the health store answered nothing (the Left of every `Health` call but `availability`). Its cases'
  * names are their own, since a Roku channel's type names are global. */
sealed trait HealthFailure

object HealthFailure {
  /** No health store here (`HealthAvailability.Unsupported`), or not the part asked for: medical records where the
    * device's store has none (`HealthFeatures.medical`). */
  case object HealthUnsupported extends HealthFailure
  /** The store must be installed or updated first (`HealthAvailability.NeedsUpdate`, `Health.openUpdate`). */
  case object HealthNeedsUpdate extends HealthFailure
  /** The person has not granted what the call reads, or, with the app closed, reading in the background. */
  case class HealthNotGranted(message: String) extends HealthFailure
  /** The changes token is too old or no longer valid (`Health.changes`): the app reads what it keeps in full again
    * and takes a new token. */
  case object HealthTokenExpired extends HealthFailure
  /** Anything else, as the store put it: it was busy, it refused the app for asking too often, it was not reached. */
  case class HealthError(message: String) extends HealthFailure
}

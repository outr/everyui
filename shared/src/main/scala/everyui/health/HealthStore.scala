package everyui.health

import everyui.async.Task

/** A platform's health store, behind `Health`: Health Connect on Android (everyui-health-android's HealthConnect),
  * and `UnsupportedHealth` wherever there is none. Another platform's store (Apple's HealthKit) is one more of these,
  * with `Health` as it is. Answers come on the thread that draws. */
trait HealthStore {
  def availability(): Task[HealthAvailability]

  def features(): Task[HealthFeatures]

  def granted(): Task[Either[HealthFailure, HealthGrants]]

  def request(types: Set[HealthType], medical: Set[MedicalType], background: Boolean,
              history: Boolean): Task[Either[HealthFailure, HealthGrants]]

  def read(kind: HealthType, from: Long, to: Long): Task[Either[HealthFailure, List[HealthRecord]]]

  def readMedical(kind: MedicalType): Task[Either[HealthFailure, List[MedicalRecord]]]

  def changesToken(types: Set[HealthType]): Task[Either[HealthFailure, String]]

  def changes(token: String): Task[Either[HealthFailure, HealthChanges]]

  def openUpdate(): Unit

  def openSettings(): Unit
}

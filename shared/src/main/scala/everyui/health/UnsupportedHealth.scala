package everyui.health

import everyui.async.Task

/** No health store: the web, the desktop, a Roku, an Apple TV, and Android where the app has no Health Connect (it
  * did not add everyui-health-android, or Android is older than 9). Unsupported, nothing offered, and every call
  * answers HealthUnsupported at once. */
object UnsupportedHealth extends HealthStore {
  def availability(): Task[HealthAvailability] = Task.pure(HealthAvailability.Unsupported)

  def features(): Task[HealthFeatures] = Task.pure(HealthFeatures.none)

  def granted(): Task[Either[HealthFailure, HealthGrants]] = unsupported[HealthGrants]

  def request(types: Set[HealthType], medical: Set[MedicalType], background: Boolean,
              history: Boolean): Task[Either[HealthFailure, HealthGrants]] = unsupported[HealthGrants]

  def read(kind: HealthType, from: Long, to: Long): Task[Either[HealthFailure, List[HealthRecord]]] =
    unsupported[List[HealthRecord]]

  def readMedical(kind: MedicalType): Task[Either[HealthFailure, List[MedicalRecord]]] =
    unsupported[List[MedicalRecord]]

  def changesToken(types: Set[HealthType]): Task[Either[HealthFailure, String]] = unsupported[String]

  def changes(token: String): Task[Either[HealthFailure, HealthChanges]] = unsupported[HealthChanges]

  def openUpdate(): Unit = ()

  def openSettings(): Unit = ()

  private def unsupported[T]: Task[Either[HealthFailure, T]] =
    Task.pure[Either[HealthFailure, T]](Left(HealthFailure.HealthUnsupported))
}

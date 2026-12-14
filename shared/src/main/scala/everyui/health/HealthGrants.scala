package everyui.health

/** What the person lets the app read (`Health.granted`, `Health.request`), which is each kind on its own, never one
  * yes or no: the kinds of records, the kinds of medical records, reading with the app closed (`background`) and
  * reading further back than 30 days before the first grant (`history`). They may take any of it back at any time in
  * the store's own settings (`Health.openSettings`), so the app reads what it holds again before it relies on it. */
case class HealthGrants(types: Set[HealthType], medical: Set[MedicalType], background: Boolean, history: Boolean) {
  /** Whether records of `kind` may be read. */
  def has(kind: HealthType): Boolean = types.contains(kind)

  /** Whether medical records of `kind` may be read. */
  def hasMedical(kind: MedicalType): Boolean = medical.contains(kind)

  /** Whether nothing at all is granted. */
  def isEmpty: Boolean = types.isEmpty && medical.isEmpty && !background && !history
}

object HealthGrants {
  val none: HealthGrants = HealthGrants(Set.empty, Set.empty, background = false, history = false)
}

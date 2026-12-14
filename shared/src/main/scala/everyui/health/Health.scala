package everyui.health

import everyui.async.Task

/** Health data on the device, read with the person's leave: on Android, Health Connect (everyui-health-android, with
  * `everyuiHealth` in the app's build naming what it reads); everywhere else, for now, none (`Unsupported`), every
  * call answering `HealthUnsupported`. Reading only: nothing is written.
  *
  * Every call but `availability` and `features` answers an Either, its Left the reason it read nothing
  * (`HealthFailure`), since a read can fail for reasons the app acts on: not granted, the store needing an update, a
  * changes token gone stale. Times are milliseconds since 1970. Answers come on the thread that draws.
  *
  * {{{
  *   Health.availability.flatMap {
  *     case HealthAvailability.Installed =>
  *       Health.request(Set(HealthType.Sleep, HealthType.HeartRate)).flatMap {
  *         case Right(grants) if grants.has(HealthType.Sleep) =>
  *           Health.read(HealthType.Sleep, weekAgo, now).map {
  *             case Right(nights) => show(nights.collect { case s: HealthRecord.SleepRecord => s })
  *             case Left(why) => Toast.show("No sleep: " + why)
  *           }
  *         case _ => Task.unit
  *       }
  *     case HealthAvailability.NeedsUpdate => Task(Health.openUpdate())
  *     case HealthAvailability.Unsupported => Task.unit
  *   }.start()
  * }}}
  *
  * With the app closed (a `BackgroundApp`'s work), the reads work the same once the person has granted reading in the
  * background (`request(..., background = true)`); nothing there asks. */
object Health {
  /** Whether the device has a health store: Installed, NeedsUpdate (`openUpdate`) or Unsupported. */
  def availability: Task[HealthAvailability] = store.availability()

  /** What the store offers beside the records: medical records, reading in the background, reading history. */
  def features: Task[HealthFeatures] = store.features()

  /** What the person has granted, without asking. */
  def granted: Task[Either[HealthFailure, HealthGrants]] = store.granted()

  /** Ask for `types` and `medical` (the store's own screen, each a choice of its own), and with `background` reading
    * with the app closed, asked after them and only where some was granted, and with `history` reading back further
    * than 30 days before the first grant. Only what the app's build declares can be granted, and only what the store
    * offers is asked (`features`); the answer is everything granted now, whatever was asked. With no window, nothing
    * is asked and the answer is what is held. Android shows its screen at most twice for what the person refused,
    * after which they grant it in the store's settings (`openSettings`). */
  def request(types: Set[HealthType], medical: Set[MedicalType] = Set.empty, background: Boolean = false,
              history: Boolean = false): Task[Either[HealthFailure, HealthGrants]] =
    store.request(types, medical, background, history)

  /** The records of `kind` from `from` to `to` (milliseconds since 1970; a span's records where it starts in the
    * range), oldest first, every page of them. */
  def read(kind: HealthType, from: Long, to: Long): Task[Either[HealthFailure, List[HealthRecord]]] =
    store.read(kind, from, to)

  /** Every medical record of `kind`, from every source, with its FHIR JSON and where it came from; HealthUnsupported
    * where the store has no medical records. */
  def readMedical(kind: MedicalType): Task[Either[HealthFailure, List[MedicalRecord]]] = store.readMedical(kind)

  /** A token to ask what changes in `types` from now on (`changes`), at least one type, each granted. */
  def changesToken(types: Set[HealthType]): Task[Either[HealthFailure, String]] = store.changesToken(types)

  /** What changed since `token`: records written and deleted, the next token, and whether more are waiting.
    * HealthTokenExpired where the token is too old (Health Connect keeps changes 30 days) or no longer valid: the
    * app reads in full again and takes a new token. */
  def changes(token: String): Task[Either[HealthFailure, HealthChanges]] = store.changes(token)

  /** The store's listing in the app store, to install or update it (Android's Health Connect in Google Play); nothing
    * where there is none. */
  def openUpdate(): Unit = store.openUpdate()

  /** The store's own settings for this app, where the person grants or takes back what it reads; nothing where there
    * is none. */
  def openSettings(): Unit = store.openSettings()

  private def store: HealthStore = everyui.render.HealthAccess.store()
}

package everyui.health

/** What HealthReader asks of Health Connect, one call at a time, each answered once with what the library gave or
  * what it threw: the seam between the reading's rules (paging, changes, failures), checked on a plain JVM, and the
  * client library (AndroidConnectClient). An answer may come on any thread. */
trait ConnectClient {
  /** Every permission the app holds, as Health Connect names them. */
  def held(done: Either[Throwable, Set[String]] => Unit): Unit

  /** One page of `kind`'s records from `from` to `to` (milliseconds since 1970), oldest first: the first where `page`
    * is None, else the one it names. */
  def readPage(kind: HealthType, from: Long, to: Long, page: Option[String],
               done: Either[Throwable, ConnectPage] => Unit): Unit

  /** A changes token for `kinds`. */
  def changesToken(kinds: Set[HealthType], done: Either[Throwable, String] => Unit): Unit

  /** One batch of what changed since `token`. */
  def changes(token: String, done: Either[Throwable, ConnectChanges] => Unit): Unit

  /** One page of medical resources of `kind`, from every source: the first where `page` is None. */
  def medicalPage(kind: MedicalType, page: Option[String], done: Either[Throwable, ConnectMedicalPage] => Unit): Unit

  /** The medical data sources with these ids. */
  def medicalSources(ids: List[String], done: Either[Throwable, List[MedicalSource]] => Unit): Unit
}

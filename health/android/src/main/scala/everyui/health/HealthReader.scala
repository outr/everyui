package everyui.health

/** The reading's rules over Health Connect (`client`), each call answered once: what is granted; every page of a
  * read, in order, until the library gives no next page (or gives the one it gave last, which would never end);
  * changes, an expired token answered as HealthTokenExpired; and medical records with their sources. Nothing here
  * waits or hops threads: `done` is told on whatever thread the client answered on. */
final class HealthReader(client: ConnectClient) {
  /** The permissions held, as Health Connect names them. */
  def held(done: Either[HealthFailure, Set[String]] => Unit): Unit =
    client.held {
      case Left(t) => done(Left(HealthFailures.of(t, changes = false)))
      case Right(names) => done(Right(names))
    }

  def granted(done: Either[HealthFailure, HealthGrants] => Unit): Unit =
    held(answer => done(answer.map(HealthPermissions.grants)))

  def read(kind: HealthType, from: Long, to: Long, done: Either[HealthFailure, List[HealthRecord]] => Unit): Unit =
    if (from >= to) done(Right(Nil))
    else page(kind, from, to, None, Nil, done)

  // the pages so far kept newest first, each in its own order, and put together once at the end
  private def page(kind: HealthType, from: Long, to: Long, token: Option[String], got: List[List[HealthRecord]],
                   done: Either[HealthFailure, List[HealthRecord]] => Unit): Unit =
    client.readPage(kind, from, to, token, {
      case Left(t) => done(Left(HealthFailures.of(t, changes = false)))
      case Right(p) =>
        val all = p.records.map(HealthRecords.of) :: got
        p.next.filter(n => n.nonEmpty && !token.contains(n)) match {
          case Some(next) => page(kind, from, to, Some(next), all, done)
          case None => done(Right(all.reverse.flatten))
        }
    })

  def changesToken(kinds: Set[HealthType], done: Either[HealthFailure, String] => Unit): Unit =
    if (kinds.isEmpty) done(Left(HealthFailure.HealthError("a changes token needs at least one type")))
    else client.changesToken(kinds, {
      case Left(t) => done(Left(HealthFailures.of(t, changes = false)))
      case Right(token) => done(Right(token))
    })

  def changes(token: String, done: Either[HealthFailure, HealthChanges] => Unit): Unit =
    if (token.isEmpty) done(Left(HealthFailure.HealthTokenExpired))
    else client.changes(token, {
      case Left(t) => done(Left(HealthFailures.of(t, changes = true)))
      case Right(c) if c.expired => done(Left(HealthFailure.HealthTokenExpired))
      case Right(c) => done(Right(HealthChanges(c.upserted.map(HealthRecords.of), c.deleted, c.next, c.hasMore)))
    })

  /** Every medical resource of `kind`, every page, then their sources read once each; where the sources cannot be
    * read the records still come, each source known by its id alone, since the records are what was asked for. */
  def readMedical(kind: MedicalType, done: Either[HealthFailure, List[MedicalRecord]] => Unit): Unit =
    medicalPage(kind, None, Nil, {
      case Left(f) => done(Left(f))
      case Right(resources) =>
        val ids = resources.map(_.source).filter(_.nonEmpty).distinct
        if (ids.isEmpty) done(Right(resources.map(r => HealthRecords.medical(r, kind, Map.empty))))
        else client.medicalSources(ids, answer => {
          val sources = answer.toOption.getOrElse(Nil).map(s => s.id -> s).toMap
          done(Right(resources.map(r => HealthRecords.medical(r, kind, sources))))
        })
    })

  private def medicalPage(kind: MedicalType, token: Option[String], got: List[List[ConnectMedical]],
                          done: Either[HealthFailure, List[ConnectMedical]] => Unit): Unit =
    client.medicalPage(kind, token, {
      case Left(t) => done(Left(HealthFailures.of(t, changes = false)))
      case Right(p) =>
        val all = p.resources :: got
        p.next.filter(n => n.nonEmpty && !token.contains(n)) match {
          case Some(next) => medicalPage(kind, Some(next), all, done)
          case None => done(Right(all.reverse.flatten))
        }
    })
}

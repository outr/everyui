package everyui.health

/** What changed in the store since a changes token (`Health.changes`): the records written or changed since, in full;
  * the ids of those deleted; the token to ask with `next` time; and whether more are waiting now (`hasMore`), to be
  * asked for at once with `next`. */
case class HealthChanges(upserted: List[HealthRecord], deleted: List[String], next: String, hasMore: Boolean)

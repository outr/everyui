package everyui.health

/** One batch of changes (ChangesResponse): the records written since the token (those of a type HealthType does not
  * cover left out), the ids of those deleted, the next token, whether more are waiting, and whether the token had
  * expired. */
case class ConnectChanges(upserted: List[ConnectRecord], deleted: List[String], next: String, hasMore: Boolean,
                          expired: Boolean)

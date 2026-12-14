package everyui.health

/** One page of records read (ReadRecordsResponse): its records, and the token of the next page, None after the last. */
case class ConnectPage(records: List[ConnectRecord], next: Option[String])

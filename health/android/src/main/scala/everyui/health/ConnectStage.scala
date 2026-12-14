package everyui.health

/** One stage of a sleep session as Health Connect gives it: its span in milliseconds since 1970 and its code
  * (SleepSessionRecord.STAGE_TYPE_*). */
case class ConnectStage(start: Long, end: Long, code: Int)

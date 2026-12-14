package everyui.health

/** One stage of a sleep session, from `start` to `end` in milliseconds since 1970. */
case class SleepStage(start: Long, end: Long, kind: SleepStageKind)

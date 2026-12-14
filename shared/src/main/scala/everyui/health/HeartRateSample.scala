package everyui.health

/** One heart rate measured at `time` (milliseconds since 1970), in beats a minute. */
case class HeartRateSample(time: Long, bpm: Double)

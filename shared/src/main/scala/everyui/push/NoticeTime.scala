package everyui.push

/** How long a notification stands before Android takes it away by itself (`Notice.timeoutAfter`, a push's
  * "noticeTimeoutAfter"), in seconds, counted from when it was last posted. */
object NoticeTime {
  /** Its key in a push. */
  val key: String = "noticeTimeoutAfter"
  /** The longest it is given: thirty days. */
  val longest: Double = 30.0 * 24.0 * 3600.0

  /** `seconds` where it is a time: a number above 0, held to `longest`. */
  def held(seconds: Double): Option[Double] =
    if (seconds.isNaN || seconds <= 0.0) None else Some(math.min(longest, seconds))

  /** The time a push's keys name, None where they name none or no number above 0. */
  def of(data: Map[String, String]): Option[Double] =
    data.getOrElse(key, "").trim.toDoubleOption.flatMap(held)

  /** The keys and values `seconds` is sent with: none where it is no time. */
  def fields(seconds: Double): Map[String, String] = held(seconds) match {
    case Some(s) => Map(key -> (if (s == math.floor(s)) s.toLong.toString else s.toString))
    case None => Map.empty
  }

  /** `seconds` in milliseconds, one at least; None where it is no time. */
  def millis(seconds: Double): Option[Long] = held(seconds).map(s => math.max(1L, math.round(s * 1000.0)))
}

package everyui.location

/** Whether the device moves, as its motion sensors say (Android, while EveryUI's service hears them: `VisitTracker`).
  * They are one-shot: each fires once and is asked for again, so what is heard next depends on what was heard last.
  * Each is since when (`since`), and `from` is when it last left off being at rest; milliseconds since 1970. */
sealed trait Stirring {
  def since: Long
  def from: Long
}

object Stirring {
  /** Still: the motion sensor is asked to tell when it moves, and nothing else is awake. */
  case class AtRest(since: Long) extends Stirring {
    override def from: Long = since
  }
  /** Moving: the stationary sensor is asked to tell when it stops, or, where the device has none, the motion sensor is
    * asked again a while later (`Harkening`). */
  case class Stirred(since: Long, from: Long) extends Stirring
  /** Whether it still moves, found out by the motion sensor alone: asked again, and at rest if it says nothing. */
  case class Harkening(since: Long, from: Long) extends Stirring
}

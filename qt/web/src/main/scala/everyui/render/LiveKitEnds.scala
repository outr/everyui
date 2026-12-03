package everyui.render

import everyui.call.{CallEnd, CallQuality}

/** What LiveKit's client says of a call's end and its connections, as EveryUI says them: the web's LiveKitRoom reads
  * them off its objects, Qt's (QtCallRoom) off what the call's page tells. */
object LiveKitEnds {
  def quality(q: String): CallQuality = q match {
    case "excellent" => CallQuality.Excellent
    case "good" => CallQuality.Good
    case "poor" => CallQuality.Poor
    case "lost" => CallQuality.Lost
    case _ => CallQuality.Unknown
  }

  /** Why the room says it ended (its DisconnectReason; -1 none given). */
  def ended(reason: Int): CallEnd = reason match {
    case -1 => CallEnd.Lost
    case 1 => CallEnd.Left
    case 2 => CallEnd.Replaced
    case 4 => CallEnd.Removed
    case 5 | 10 => CallEnd.Closed
    case 7 => CallEnd.Refused("could not join the room")
    case 11 | 12 | 13 => CallEnd.Closed
    case 15 => CallEnd.Failed("media failure")
    case 16 => CallEnd.Failed("agent error")
    // SERVER_SHUTDOWN, STATE_MISMATCH, MIGRATION, SIGNAL_CLOSE, CONNECTION_TIMEOUT, and anything unknown
    case _ => CallEnd.Lost
  }

  /** Why joining failed: a ConnectionError's `reason` (a number; NotAllowed 0, Cancelled 3, LeaveRequest 4), or
    * whatever else was thrown. */
  def failed(name: String, message: String, reason: Int): CallEnd =
    if (name != "ConnectionError") CallEnd.Failed(message)
    else reason match {
      case 0 => CallEnd.Refused(message)
      case 3 | 4 => CallEnd.Left
      case _ => CallEnd.Failed(message)
    }
}

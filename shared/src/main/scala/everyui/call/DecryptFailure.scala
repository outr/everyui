package everyui.call

/** Frames of a call encrypted end to end that would not open, or would not seal (`Call.decryptFailed`): whose
  * (`participant`, their identity; None where the engine does not say, or for this person's own sealing), why
  * (`reason`), and the engine's words (`message`, which never holds a key). The engine tells of a run of them, not of
  * every frame (LiveKit's: at most one a second for a key, five a minute). A failure for someone whose key the app has
  * not set yet, or set late, passes once it is set; one that goes on means their key is not this device's: a member the
  * app's group does not have, or a device on an epoch of its own. (0.1.99) */
final case class DecryptFailure(participant: Option[String], reason: DecryptFailure.Reason, message: String)

object DecryptFailure {
  /** Why frames would not open. */
  sealed abstract class Reason

  /** The key at the frame's index did not open it (another key, or the frame tampered with). */
  case object InvalidKey extends Reason
  /** No key at the frame's index: none set for its sender yet, or not that one. */
  case object MissingKey extends Reason
  /** Anything else the engine says: its worker failing, a frame it cannot read. */
  case object Internal extends Reason

  /** The reason LiveKit's words name ("InvalidKey: ...", its CryptorErrorReason's name first), Internal for any
    * other. */
  def reasonOf(message: String): Reason =
    if (message.contains("InvalidKey")) InvalidKey
    else if (message.contains("MissingKey")) MissingKey
    else Internal
}

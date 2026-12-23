package everyui.audio

/** Why a capture ended: stopped by the app, refused, unavailable here, lost, or failed. It ends once, and nothing
  * comes after it. */
sealed trait CaptureEnd

object CaptureEnd {
  /** The app stopped it ([[Capture.stop]]). */
  case object Stopped extends CaptureEnd
  /** The person (or the platform's policy) refused the microphone. */
  case object Denied extends CaptureEnd
  /** No microphone here, or none this platform lets an app record from. */
  case object Unavailable extends CaptureEnd
  /** The microphone went away while it was recording: unplugged, or taken by the system. */
  case object Lost extends CaptureEnd
  /** Anything else: `message` is for the person, in the language in use (`Words`), and what the platform said of it is
    * in the log. (0.1.107; before, the platform's own words) */
  case class Failed(message: String) extends CaptureEnd

  /** What the platform said of a capture it could not make or go on with (an exception, a code), told to the log, and
    * the end the person is told of in its place. */
  private[everyui] def broke(detail: String): CaptureEnd = {
    everyui.scribe.warn("The microphone failed: " + detail)
    Failed(everyui.i18n.Words("audio.microphoneFailed"))
  }
}

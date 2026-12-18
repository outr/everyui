package everyui.render

import everyui.call.{CallEngine, CallFeed, CallRoom, PreviewFeed, PreviewMedia}

/** Calls through a LiveKit server on Qt (`QtCalls`): LiveKit's own browser client, as on the web, in a page of Qt
  * WebEngine's that is never shown, wherever the build has everyui-qt-web. It encrypts a call end to end (`CallKeys`)
  * as the web does, with LiveKit's own encryption in that page, its worker beside the client there. */
object QtCallEngine extends CallEngine {
  def name: String = "livekit"

  def supported: Boolean = QtCalls.supported()

  def room(feed: CallFeed): CallRoom = new QtCallRoom(feed)

  /** A preview's camera and microphone as LiveKit's own local tracks in the call's page, which its room publishes as
    * the call is joined (QtCallPreview). */
  override def preview(feed: PreviewFeed): PreviewMedia =
    if (supported) new QtCallPreview(feed) else PreviewMedia.unavailable

  /** None where calls run here and the call's page has not said its engine cannot reach a call's frames (LiveKit's
    * `isE2EESupported`, which the page tells as it loads, QtCalls.encryption): before it has loaded, a call is let try,
    * and the page ends it (`CallEnd.NotEncrypted`) where it finds it cannot, never joining it in the clear. (0.1.99) */
  override def whyNotEncrypted: Option[String] =
    if (!supported) Some("calls are not available here")
    else if (QtCalls.encryption.contains(false)) {
      Some("Qt WebEngine here cannot encrypt a call's media: it has neither RTCRtpScriptTransform nor insertable streams")
    }
    else None
}

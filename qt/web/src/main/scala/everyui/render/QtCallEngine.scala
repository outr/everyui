package everyui.render

import everyui.call.{CallEngine, CallFeed, CallRoom, PreviewFeed, PreviewMedia}

/** Calls through a LiveKit server on Qt (`QtCalls`): LiveKit's own browser client, as on the web, in a page of Qt
  * WebEngine's that is never shown, wherever the build has everyui-qt-web. */
object QtCallEngine extends CallEngine {
  def name: String = "livekit"

  def supported: Boolean = QtCalls.supported()

  def room(feed: CallFeed): CallRoom = new QtCallRoom(feed)

  /** A preview's camera and microphone as LiveKit's own local tracks in the call's page, which its room publishes as
    * the call is joined (QtCallPreview). */
  override def preview(feed: PreviewFeed): PreviewMedia =
    if (supported) new QtCallPreview(feed) else PreviewMedia.unavailable
}

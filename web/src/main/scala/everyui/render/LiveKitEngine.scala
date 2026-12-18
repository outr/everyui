package everyui.render

import everyui.call.{CallEngine, CallFeed, CallRoom, PreviewFeed, PreviewMedia}
import org.scalajs.dom

import scala.scalajs.js

/** Calls through a LiveKit server (`everyui.call.Call`), with LiveKit's own browser client (LiveKitScript), the web's
  * engine: wherever the page may use WebRTC and the microphone (a secure context). It encrypts a call end to end
  * (`CallKeys`) with LiveKit's own encryption where the browser lets a page reach a call's frames: Chrome's insertable
  * streams, or the standard `RTCRtpScriptTransform` (Firefox, Safari), as LiveKit's `isE2EESupported` asks. */
object LiveKitEngine extends CallEngine {
  def name: String = "livekit"

  def supported: Boolean = CallAccess.supported()

  def room(feed: CallFeed): CallRoom = new LiveKitRoom(feed)

  /** A preview's camera and microphone as LiveKit's own local tracks, which its room publishes as the call is
    * joined (LiveKitPreview). */
  override def preview(feed: PreviewFeed): PreviewMedia =
    if (supported) new LiveKitPreview(feed) else PreviewMedia.unavailable

  /** None where the browser lets a page reach a call's frames (LiveKit's `isE2EESupported`, asked of the browser
    * itself, as the client may not be loaded yet), has workers and WebCrypto, and the encryption worker
    * (`LiveKitScript.workerUrl`) is of the page's own origin, as a worker must be. (0.1.99) */
  override def whyNotEncrypted: Option[String] = {
    val window = dom.window.asInstanceOf[js.Dynamic]
    def defined(v: js.Dynamic): Boolean = !js.isUndefined(v) && v != null
    val sender = window.RTCRtpSender
    val insertable = defined(sender) && defined(sender.prototype.createEncodedStreams)
    val transform = defined(window.RTCRtpScriptTransform)
    if (!supported) Some("calls are not available in this page")
    else if (!insertable && !transform) {
      Some("this browser cannot encrypt a call's media: it has neither RTCRtpScriptTransform nor insertable streams")
    }
    else if (!defined(window.Worker)) Some("this browser has no workers, which encrypt a call's media")
    else if (!defined(window.crypto) || !defined(window.crypto.subtle)) Some("this page has no WebCrypto")
    else {
      val sameOrigin = try new dom.URL(LiveKitScript.workerUrl).origin == dom.window.location.origin catch {
        case _: Throwable => false
      }
      if (sameOrigin) None
      else Some("LiveKit's encryption worker (" + LiveKitScript.workerUrl + ") is not of the page's own origin")
    }
  }
}

package everyui.callpage

import everyui.call.*
import everyui.render.Platform
import everyui.ui
import org.scalajs.dom

import scala.scalajs.js

/** `?case=e2ee` on the call page, for webcheck's CallEncryptionCheck: a call encrypted end to end (`CallKeys`, the
  * key `?key=<hex>` shared, at index 0; none without it) joined at `?url=` with `?token=`, its microphone and camera
  * sent, and the tile of `?peer=` (the other side's identity) drawn. Logs `e2ee support <supported> <why>` as it
  * starts, then `e2ee state <state>`, `e2ee encrypted <on>` as this side's sealing turns on, `e2ee sealed <identity
  * ...>` as the participants sealed change, `e2ee people <identity:cam ...>` (`cam` where their camera is shown),
  * `e2ee decrypt <identity> <reason>` the first time someone's frames will not open, and every second `e2ee frames <n>`,
  * the frames the peer's picture has decoded so far (none where their frames will not open). (0.1.99) */
object E2eePage {
  def run(): Unit = {
    val url = Platform.launchArg("url")
    val token = Platform.launchArg("token")
    val peer = Platform.launchArg("peer")
    val keys = Option(Platform.launchArg("key")).filter(_.nonEmpty).map { hex =>
      val bytes = hex.grouped(2).map(b => Integer.parseInt(b, 16).toByte).toArray
      val k = new CallKeys
      k.setKey(None, 0, bytes)
      k
    }
    val call = new Call
    Platform.log("e2ee support " + call.encryptionSupported + " " + call.whyNotEncrypted.getOrElse("-"))
    call.state.attach(s => Platform.log("e2ee state " + s))
    call.encrypted.attach(on => Platform.log("e2ee encrypted " + on))
    val sealedNow = reactify.Val(call.everyone().filter(_.encrypted).map(_.identity).mkString(" "))
    sealedNow.attach(s => Platform.log("e2ee sealed " + s))
    val people = reactify.Val(call.everyone().map(p => p.identity + (if (p.camera.nonEmpty) ":cam" else "")).mkString(" "))
    people.attach(p => Platform.log("e2ee people " + p))
    var undecrypted = Set.empty[String]
    call.decryptFailed.attach { f =>
      val who = f.participant.getOrElse("-")
      if (!undecrypted.contains(who)) {
        undecrypted += who
        Platform.log("e2ee decrypt " + who + " " + f.reason)
      }
    }
    val tile = new VideoTile(call, peer)
    tile.position.left @= 20.0
    tile.position.top @= 20.0
    tile.size.width @= 420.0
    tile.size.height @= 236.0
    ui.children += tile
    // the frames the peer's picture decoded: its tile's <video>, the only one in the page
    dom.window.setInterval(() => {
      var frames = 0
      dom.document.querySelectorAll("video").foreach { v =>
        val q = v.asInstanceOf[js.Dynamic].getVideoPlaybackQuality
        if (js.typeOf(q) == "function") {
          frames += v.asInstanceOf[js.Dynamic].getVideoPlaybackQuality().totalVideoFrames.asInstanceOf[Double].toInt
        }
      }
      Platform.log("e2ee frames " + frames.toString)
    }, 1000)
    call.connect(url, token, microphone = true, camera = true, encryption = keys)
    Platform.log("e2ee page ready")
  }
}

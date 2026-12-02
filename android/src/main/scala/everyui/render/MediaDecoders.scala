package everyui.render

import android.media.MediaCodecList
import everyui.media.MediaTypes

/** What this device decodes (`Platform.canPlay`), by its codecs (MediaCodecList): a file of a type plays where one of
  * the codecs it is made with has a decoder here, as both a web view (Chromium, which decodes through the platform's
  * codecs and its own) and a MediaPlayer play it. An MP4 is H.264 or H.265, a WebM VP8, VP9 or AV1, an M4A or an AAC
  * file AAC, an Ogg sound Vorbis or Opus; a WAV needs none. HLS is H.264 in segments; DASH neither plays. */
object MediaDecoders {
  private lazy val decoded: Set[String] = new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos.toList
    .filterNot(_.isEncoder).flatMap(_.getSupportedTypes.toList).map(_.toLowerCase).toSet

  private def any(codecs: String*): Boolean = codecs.exists(decoded.contains)

  def decodes(contentType: String): Boolean = MediaTypes.bare(contentType) match {
    case "video/mp4" | "video/x-m4v" | "video/quicktime" | "application/vnd.apple.mpegurl" | "application/x-mpegurl" =>
      any("video/avc", "video/hevc")
    case "video/webm" => any("video/x-vnd.on2.vp8", "video/x-vnd.on2.vp9", "video/av01")
    case "video/x-matroska" => any("video/avc", "video/hevc", "video/x-vnd.on2.vp8", "video/x-vnd.on2.vp9")
    case "audio/mp4" | "audio/x-m4a" | "audio/aac" => any("audio/mp4a-latm")
    case "audio/mpeg" | "audio/mp3" => any("audio/mpeg")
    case "audio/ogg" | "audio/opus" | "audio/webm" => any("audio/vorbis", "audio/opus")
    case "audio/flac" | "audio/x-flac" => any("audio/flac")
    case "audio/wav" | "audio/x-wav" | "audio/wave" => true
    case _ => false
  }
}

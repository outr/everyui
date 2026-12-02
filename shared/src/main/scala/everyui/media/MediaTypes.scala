package everyui.media

/** Content types as the players read them (`Platform.canPlay`): the type alone, its parameters aside, and whether it is
  * a sound's or a video's at all. */
object MediaTypes {
  /** `contentType` without its parameters (`; codecs="avc1.42E01E"`), in lower case. */
  def bare(contentType: String): String = contentType.takeWhile(_ != ';').trim.toLowerCase

  /** Whether `contentType` is a sound's, a video's or a stream's of them (HLS, DASH): what `canPlay` is about. */
  def isMedia(contentType: String): Boolean = {
    val t = bare(contentType)
    t.startsWith("audio/") || t.startsWith("video/") || t == "application/vnd.apple.mpegurl" ||
      t == "application/x-mpegurl" || t == "application/dash+xml"
  }

  /** Whether `contentType` is a stream (HLS, DASH) rather than a file. */
  def isStream(contentType: String): Boolean = {
    val t = bare(contentType)
    t == "application/vnd.apple.mpegurl" || t == "application/x-mpegurl" || t == "application/dash+xml"
  }

  /** Whether `contentType` is a sound's alone. */
  def isAudio(contentType: String): Boolean = bare(contentType).startsWith("audio/")

  /** Whether `contentType` is one of `types` (each bare, in lower case): a platform's list of what it plays. */
  def listed(contentType: String, types: List[String]): Boolean = types.contains(bare(contentType))
}

package everyui.media

/** What a sound or a video would be played in (`Platform.canPlay`): a WebView's page, by the platform's web engine, or a
  * player of the app's own (`VideoView`, `AudioPlayer`), by the platform's player. Each has codecs of its own: Qt's web
  * engine as the bundle ships it plays no H.264 or AAC, where its player (FFmpeg) does. */
sealed trait PlayIn

object PlayIn {
  /** A WebView's page, the engine's own player (a video or a sound shown as the page, or in it). */
  case object WebView extends PlayIn
  /** The platform's player: `VideoView`, `AudioPlayer`. */
  case object VideoView extends PlayIn
}

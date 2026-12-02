package everyui.render

import everyui.audio.{CaptureEnd, PcmOutput}

/** Players and voice audio, where the build has them.
  *
  * Qt Multimedia (and FFmpeg under it) is a library a tray or a form does not want, so the players (`QtMultimedia`,
  * in the optional `everyui-qt-media`, which links it) are compiled only into a build that adds them, and found here
  * by name, as the web guests are (`WebGuest`). Without them a video or a sound is a box whose source fails at once
  * (its `error`), a capture ends as unavailable and what is played is over at once, unheard (`AudioAccess`). */
trait QtMedia extends everyui.qt.Instantiable {
  def capturable(): Boolean
  def playable(): Boolean
  /** Whether a player plays a sound or a video of `contentType`, by what the build's FFmpeg decodes. */
  def plays(contentType: String): Boolean
  def capture(rate: Int, echoCancellation: Boolean, opened: Int => Unit, heard: Array[Float] => Unit,
              ended: CaptureEnd => Unit): () => Unit
  def output(sampleRate: Int, drained: Long => Unit): PcmOutput
}

object QtMedia {
  /** The players, installed in the Qt layer as they are found. */
  lazy val found: Option[QtMedia] = everyui.qt.Os.made[QtMedia]("everyui.render.QtMultimedia")

  /** The players installed in the Qt layer, where the build has them: before the first is made. */
  def prepare(): Unit = found.foreach(_ => ())
}

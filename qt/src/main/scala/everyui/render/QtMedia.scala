package everyui.render

import everyui.audio.{CaptureEnd, PcmOutput}

/** Players and voice audio, where the build has them.
  *
  * Qt Multimedia (and FFmpeg under it) is a library a tray or a form does not want, so the players (`QtMultimedia`,
  * in the optional `everyui-qt-media`, which links it) are compiled only into a build that adds them, and found here
  * by name, as the web guests are (`WebGuest`). Without them a video or a sound is a box whose source fails at once
  * (its `error`), a capture ends as unavailable and what is played is over at once, unheard (`AudioAccess`). */
trait QtMedia extends everyui.qt.Instantiable {
  /** Whether the system records and plays, never waiting on Qt Multimedia: true until its own answers are in. */
  def capturable(): Boolean
  def playable(): Boolean
  /** Whether what the speakers play can be taken out of a capture here, asked of the sound server now. */
  def cancelsEcho(): Boolean
  /** Whether Qt Multimedia's own answers are in (its backend made on a thread of its own as either is first asked). */
  def audioKnown(): Boolean
  /** Its backend may be made from now, on a thread of its own, where it has been asked for (the first window drawn, the web
    * engine started: QtDesktop). */
  def prepareAudio(): Unit
  /** Whether a player plays a sound or a video of `contentType`, by what the build's FFmpeg decodes. */
  def plays(contentType: String): Boolean
  /** The default microphone at `rate`, with `echoCancellation` through the canceller where there is one (asked for by an
    * app's `desktopCanceller`: AudioAccess), told `opened` with the rate it runs at and whether its echo is cancelled:
    * again where either changes. */
  def capture(rate: Int, echoCancellation: Boolean, opened: (Int, Boolean) => Unit, heard: Array[Float] => Unit,
              ended: CaptureEnd => Unit): () => Unit
  def output(sampleRate: Int, drained: Long => Unit): PcmOutput
}

object QtMedia {
  /** The players, installed in the Qt layer as they are found. */
  lazy val found: Option[QtMedia] = everyui.qt.Os.made[QtMedia]("everyui.render.QtMultimedia")

  /** The players installed in the Qt layer, where the build has them: before the first is made. */
  def prepare(): Unit = found.foreach(_ => ())
}

package everyui.render

import everyui.audio.{CaptureEnd, PcmOutput, SilentOutput}

/** Voice audio (`everyui.audio`) through Qt Multimedia, where the build has it (`QtMedia`, everyui-qt-media): the
  * default microphone to record, the default speakers to play, 16-bit mono PCM both ways. Without it, neither: a
  * capture ends at once as unavailable; what is played is over at once, unheard. */
object AudioAccess {
  def capturable(): Boolean = QtMedia.found.exists(_.capturable())
  def playable(): Boolean = QtMedia.found.exists(_.playable())

  /** The microphone at `rate` (or the nearest it takes), told `opened` with the rate it runs at, then each block it
    * hears as samples from -1 to 1; what stops it. */
  def capture(rate: Int, echoCancellation: Boolean, opened: Int => Unit, heard: Array[Float] => Unit,
              ended: CaptureEnd => Unit): () => Unit = QtMedia.found match {
    case Some(media) => media.capture(rate, echoCancellation, opened, heard, ended)
    case None =>
      Platform.later(() => ended(CaptureEnd.Unavailable))
      () => ()
  }

  def output(sampleRate: Int, drained: Long => Unit): PcmOutput =
    QtMedia.found.map(_.output(sampleRate, drained)).getOrElse(new SilentOutput(drained))
}

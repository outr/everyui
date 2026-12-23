package everyui.render

import everyui.audio.{CaptureEnd, PcmOutput, SilentOutput}

/** Voice audio (`everyui.audio`) through Qt Multimedia, where the build has it (`QtMedia`, everyui-qt-media): the
  * default microphone to record, the default speakers to play, 16-bit mono PCM both ways. Without it, neither: a
  * capture ends at once as unavailable; what is played is over at once, unheard.
  *
  * Whether it records and plays is answered at once, never waiting on Qt Multimedia, whose backend, made as it is first
  * asked, held the thread that draws 0.6 to 1.8 s (FFmpeg's asks every hardware decoder there is): it is made on a
  * thread of its own, once asked for and once the first window has been drawn (`prepare`), and until its answers are in
  * (`known`: about a second after the first paint here), the answer is true where the build has the module, as a
  * build with it records and plays (a capture finds out whether a microphone is there, ending as unavailable where
  * none is). Asked again once they are in, the answer is Qt Multimedia's own: whether there is a default microphone,
  * and default speakers. */
object AudioAccess {
  def capturable(): Boolean = QtMedia.found.exists(_.capturable())
  def playable(): Boolean = QtMedia.found.exists(_.playable())
  /** Whether an echo can be cancelled here: on Linux with PipeWire, its echo-cancel module and that module's WebRTC
    * plugin. Asked of the sound server, a few milliseconds, at most every five seconds. */
  def cancelsEcho(): Boolean = QtMedia.found.exists(_.cancelsEcho())
  /** Whether Qt Multimedia's own answers are in (true without the module: there is nothing to wait for). */
  def known: Boolean = QtMedia.found.forall(_.audioKnown())

  /** Qt Multimedia's backend may be made from now, where it has been asked for: once the first window has been drawn and
    * the web engine started (QtDesktop), as both start the GPU's libraries, which are not safe to start from two threads
    * at once. */
  def prepare(): Unit = QtMedia.found.foreach(_.prepareAudio())

  /** The microphone at `rate` (or the nearest it takes), told `opened` with the rate it runs at and whether its
    * echo is cancelled (again where either changes), then each block it hears as samples from -1 to 1; what stops it.
    *
    * With `echoCancellation` alone it is the microphone's own sound. With `desktopCanceller` too, where that can be done
    * (`cancelsEcho`), what is heard is PipeWire's own canceller's: its echo-cancel module in this process, which follows
    * the system's default microphone and speakers as they change. The microphone's own sound stands in wherever that
    * gives nothing. The speakers' sound is the canceller's reference and comes to nobody else ("echo cancelling" in everyui_qt_media.cpp). */
  def capture(rate: Int, echoCancellation: Boolean, desktopCanceller: Boolean, opened: (Int, Boolean) => Unit,
              heard: Array[Float] => Unit, ended: CaptureEnd => Unit): () => Unit = QtMedia.found match {
    case Some(media) => media.capture(rate, echoCancellation && desktopCanceller, opened, heard, ended)
    case None =>
      Platform.later(() => ended(CaptureEnd.Unavailable))
      () => ()
  }

  def output(sampleRate: Int, drained: Long => Unit): PcmOutput =
    QtMedia.found.map(_.output(sampleRate, drained)).getOrElse(new SilentOutput(drained))
}

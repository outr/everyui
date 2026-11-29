package everyui.render

import everyui.audio.{CaptureEnd, PcmOutput}
import everyui.qt.{Abi, Host, Ids}

import scala.collection.mutable
import scala.scalanative.unsafe.*

/** Voice audio (`everyui.audio`) through Qt Multimedia: the default microphone to record (QAudioSource), the default
  * speakers to play (QAudioSink, `QtOutput`), 16-bit mono PCM both ways. */
object AudioAccess {
  def capturable(): Boolean = Abi.eui_audio_capturable() != 0
  def playable(): Boolean = Abi.eui_audio_playable() != 0

  /** The microphone at `rate` (or the nearest it takes), told `opened` with the rate it runs at, then each block it
    * hears as samples from -1 to 1; what stops it. */
  def capture(rate: Int, echoCancellation: Boolean, opened: Int => Unit, heard: Array[Float] => Unit,
              ended: CaptureEnd => Unit): () => Unit = {
    val runs = stackalloc[CInt]()
    val id = Abi.eui_audio_in(rate, runs)
    if (id == 0L) {
      Platform.later(() => ended(CaptureEnd.Unavailable))
      () => ()
    }
    else {
      val deviceRate = !runs
      Platform.later(() => opened(deviceRate))
      hearing(id) = waiting => if (waiting > 0) {
        val block = new Array[Short](waiting)
        val n = Abi.eui_audio_read(id, block.at(0).asInstanceOf[Ptr[CShort]], waiting)
        heard(Array.tabulate(n)(i => everyui.audio.Pcm.toFloat(block(i))))
      }
      listen()
      () => {
        hearing.remove(id)
        Abi.eui_audio_in_stop(id)
      }
    }
  }

  def output(sampleRate: Int, drained: Long => Unit): PcmOutput = {
    listen()
    new QtOutput(sampleRate, drained)
  }

  // each capture's and output's news, by its number (EUI_SOUND)
  private[render] val hearing = mutable.LongMap.empty[Int => Unit]
  private var listening = false
  private def listen(): Unit = if (!listening) {
    listening = true
    Host.onWindow(Ids.Sound, (a, b, _) => hearing.get(a.toLong).foreach(_(b.toInt)))
  }
}

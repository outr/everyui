package everyui.render

import everyui.audio.{CaptureEnd, PcmOutput}
import everyui.qt.{Host, Ids}

import scala.collection.mutable

/** Players and voice audio over Qt Multimedia (everyui_qt_media.cpp), found by name (`QtMedia`): its players
  * installed in the Qt layer as it is made; the default microphone to record (QAudioSource, or with
  * echo cancelling, where it can be done here, PipeWire's own canceller), the default speakers to
  * play (QAudioSink, `QtOutput`), 16-bit mono PCM both ways. */
class QtMultimedia extends QtMedia {
  MediaAbi.eui_media_install()

  def capturable(): Boolean = MediaAbi.eui_audio_capturable() != 0
  def playable(): Boolean = MediaAbi.eui_audio_playable() != 0
  def cancelsEcho(): Boolean = MediaAbi.eui_audio_cancels() != 0
  def audioKnown(): Boolean = MediaAbi.eui_audio_known() != 0
  def prepareAudio(): Unit = MediaAbi.eui_audio_prepare()
  def plays(contentType: String): Boolean = MediaAbi.eui_media_plays(contentType) != 0

  def capture(rate: Int, echoCancellation: Boolean, opened: (Int, Boolean) => Unit, heard: Array[Float] => Unit,
              ended: CaptureEnd => Unit): () => Unit = {
    // (the rate it runs at, and whether its echo is cancelled: 1, 0, or -1 until its first sound tells)
    val now = new Array[Int](2)
    val id = MediaAbi.eui_audio_in(rate, if (echoCancellation) 1 else 0, now)
    if (id == 0L) {
      Platform.later(() => ended(CaptureEnd.Unavailable))
      () => ()
    }
    else {
      if (now(1) >= 0) {
        val deviceRate = now(0)
        val cancelled = now(1) == 1
        Platform.later(() => opened(deviceRate, cancelled))
      }
      QtMultimedia.hearing(id) = waiting => if (waiting < 0) {
        MediaAbi.eui_audio_in_now(id, now)
        opened(now(0), now(1) == 1)
      }
      else if (waiting > 0) {
        val block = new Array[Short](waiting)
        val n = MediaAbi.eui_audio_read(id, block, waiting)
        heard(Array.tabulate(n)(i => everyui.audio.Pcm.toFloat(block(i))))
      }
      QtMultimedia.listen()
      () => {
        QtMultimedia.hearing.remove(id)
        MediaAbi.eui_audio_in_stop(id)
      }
    }
  }

  def output(sampleRate: Int, drained: Long => Unit): PcmOutput = {
    QtMultimedia.listen()
    new QtOutput(sampleRate, drained)
  }
}

object QtMultimedia {
  // each capture's and output's news, by its number (EUI_SOUND)
  private[render] val hearing = mutable.LongMap.empty[Int => Unit]
  private var listening = false
  private[render] def listen(): Unit = if (!listening) {
    listening = true
    Host.onWindow(Ids.Sound, (a, b, _) => hearing.get(a.toLong).foreach(_(b.toInt)))
  }
}

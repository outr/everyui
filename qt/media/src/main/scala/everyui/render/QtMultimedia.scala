package everyui.render

import everyui.audio.{CaptureEnd, PcmOutput}
import everyui.qt.{Host, Ids}

import scala.collection.mutable

/** Players and voice audio over Qt Multimedia (everyui_qt_media.cpp), found by name (`QtMedia`): its players
  * installed in the Qt layer as it is made; the default microphone to record (QAudioSource), the default speakers to
  * play (QAudioSink, `QtOutput`), 16-bit mono PCM both ways. */
class QtMultimedia extends QtMedia {
  MediaAbi.eui_media_install()

  def capturable(): Boolean = MediaAbi.eui_audio_capturable() != 0
  def playable(): Boolean = MediaAbi.eui_audio_playable() != 0
  def audioKnown(): Boolean = MediaAbi.eui_audio_known() != 0
  def prepareAudio(): Unit = MediaAbi.eui_audio_prepare()
  def plays(contentType: String): Boolean = MediaAbi.eui_media_plays(contentType) != 0

  def capture(rate: Int, echoCancellation: Boolean, opened: Int => Unit, heard: Array[Float] => Unit,
              ended: CaptureEnd => Unit): () => Unit = {
    val runs = new Array[Int](1)
    val id = MediaAbi.eui_audio_in(rate, runs)
    if (id == 0L) {
      Platform.later(() => ended(CaptureEnd.Unavailable))
      () => ()
    }
    else {
      val deviceRate = runs(0)
      Platform.later(() => opened(deviceRate))
      QtMultimedia.hearing(id) = waiting => if (waiting > 0) {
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

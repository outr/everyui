package everyui.render

import everyui.audio.PcmOutput
import everyui.qt.Abi

import scala.scalanative.unsafe.*

/** A player's output here: the default speakers at the player's rate (QAudioSink), fed by the Qt layer from what is
  * written; each block's `number` handed to `drained` once the speakers have played past it. */
final class QtOutput(sampleRate: Int, drained: Long => Unit) extends PcmOutput {
  private val id: Long = Abi.eui_audio_out(sampleRate)
  private var gain = 1.0
  private var written = 0L
  // each block's number and the frame it ends at, oldest first
  private var queued = Vector.empty[(Long, Long)]

  if (id == 0L) Platform.log("audio: no output to play on")
  else AudioAccess.hearing(id) = played => {
    val (done, rest) = queued.span(_._2 <= played)
    queued = rest
    done.foreach(d => drained(d._1))
  }

  def write(samples: Array[Short], number: Long): Unit =
    if (id == 0L || samples.isEmpty) Platform.later(() => drained(number))
    else {
      Abi.eui_audio_write(id, samples.at(0).asInstanceOf[Ptr[CShort]], samples.length, gain)
      written += samples.length
      queued = queued :+ (number -> written)
    }

  def flush(): Unit = if (id != 0L) {
    Abi.eui_audio_flush(id)
    written = 0L
    queued = Vector.empty
  }

  def volume(level: Double): Unit = gain = math.max(0.0, math.min(1.0, level))

  def close(): Unit = if (id != 0L) {
    AudioAccess.hearing.remove(id)
    Abi.eui_audio_close(id)
  }
}

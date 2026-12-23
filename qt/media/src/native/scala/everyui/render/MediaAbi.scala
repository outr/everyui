package everyui.render

import scala.scalanative.unsafe.*

/** everyui-qt-media's part of the Qt layer's C ABI (everyui.h; everyui_qt_media.cpp) in Scala's own types: its
  * players installed in the tree, and voice audio. Scala Native's edition, over the generated externs (`MediaLib`);
  * the JVM's (media/src/jvm) has the same calls over FFM. */
object MediaAbi {
  def eui_media_install(): Unit = MediaLib.eui_media_install()
  def eui_audio_capturable(): Int = MediaLib.eui_audio_capturable()
  def eui_audio_playable(): Int = MediaLib.eui_audio_playable()
  def eui_audio_known(): Int = MediaLib.eui_audio_known()
  def eui_audio_prepare(): Unit = MediaLib.eui_audio_prepare()
  /** Whether a player plays a sound or a video of content type `kind`: 1 or 0. */
  def eui_media_plays(kind: String): Int = Zone.acquire { implicit z => MediaLib.eui_media_plays(toCString(kind)) }
  /** Whether a capture's echo can be cancelled here: 1 or 0. */
  def eui_audio_cancels(): Int = MediaLib.eui_audio_cancels()
  /** A capture from the default microphone at `rate`, its echo cancelled where `echo` is 1 and it can be; 0 where there
    * is none. The rate it runs at into `now(0)`, and whether its echo is cancelled into `now(1)`: 1, 0, or -1, not known
    * yet. */
  def eui_audio_in(rate: Int, echo: Int, now: Array[Int]): Long = MediaLib.eui_audio_in(rate, echo, now.at(0))
  /** What a capture is now, as `eui_audio_in` says it. */
  def eui_audio_in_now(capture: Long, now: Array[Int]): Unit = MediaLib.eui_audio_in_now(capture, now.at(0))
  /** Up to `capacity` frames heard, into `out`: how many. */
  def eui_audio_read(capture: Long, out: Array[Short], capacity: Int): Int =
    if (capacity <= 0) 0 else MediaLib.eui_audio_read(capture, out.at(0), capacity)
  def eui_audio_in_stop(capture: Long): Unit = MediaLib.eui_audio_in_stop(capture)
  def eui_audio_out(rate: Int): Long = MediaLib.eui_audio_out(rate)
  def eui_audio_write(output: Long, samples: Array[Short], frames: Int, volume: Double): Unit =
    if (frames > 0) MediaLib.eui_audio_write(output, samples.at(0), frames, volume)
  def eui_audio_flush(output: Long): Unit = MediaLib.eui_audio_flush(output)
  def eui_audio_close(output: Long): Unit = MediaLib.eui_audio_close(output)
}

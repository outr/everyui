package everyui.render

import everyui.qt.Frame

import java.lang.foreign.{MemorySegment, ValueLayout}

/** everyui-qt-media's part of the Qt layer's C ABI (everyui.h; everyui_qt_media.cpp) in Scala's own types: its
  * players installed in the tree, and voice audio. The JVM's edition, over the generated FFM bindings (`MediaLib`, in
  * libeveryui_qt_media.so, loaded only by an app that has the module); Scala Native's (media/src/native) has the same
  * calls over its externs. */
object MediaAbi {
  def eui_media_install(): Unit = MediaLib.eui_media_install()
  def eui_audio_capturable(): Int = MediaLib.eui_audio_capturable()
  def eui_audio_playable(): Int = MediaLib.eui_audio_playable()
  def eui_audio_known(): Int = MediaLib.eui_audio_known()
  def eui_audio_prepare(): Unit = MediaLib.eui_audio_prepare()
  /** Whether a player plays a sound or a video of content type `kind`: 1 or 0. */
  def eui_media_plays(kind: String): Int = Frame(f => MediaLib.eui_media_plays(f.str(kind)))
  /** A capture from the default microphone at `rate`, the rate it opened at into `opened(0)`; 0 where there is none. */
  def eui_audio_in(rate: Int, opened: Array[Int]): Long = Frame { f =>
    val o = f.allocate(4L)
    val id = MediaLib.eui_audio_in(rate, o)
    opened(0) = o.get(ValueLayout.JAVA_INT, 0L)
    id
  }
  /** Up to `capacity` frames heard, into `out`: how many. */
  def eui_audio_read(capture: Long, out: Array[Short], capacity: Int): Int =
    if (capacity <= 0) 0
    else Frame { f =>
      val o = f.allocate(2L * capacity)
      val n = MediaLib.eui_audio_read(capture, o, capacity)
      if (n > 0) MemorySegment.copy(o, ValueLayout.JAVA_SHORT, 0L, out, 0, n)
      n
    }
  def eui_audio_in_stop(capture: Long): Unit = MediaLib.eui_audio_in_stop(capture)
  def eui_audio_out(rate: Int): Long = MediaLib.eui_audio_out(rate)
  def eui_audio_write(output: Long, samples: Array[Short], frames: Int, volume: Double): Unit =
    if (frames > 0) Frame(f => MediaLib.eui_audio_write(output, f.shorts(samples, frames), frames, volume))
  def eui_audio_flush(output: Long): Unit = MediaLib.eui_audio_flush(output)
  def eui_audio_close(output: Long): Unit = MediaLib.eui_audio_close(output)
}

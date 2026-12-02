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
  /** A PDF opened from `bytes`, its number; 0 where it is not, `status(0)` 1 damaged, 2 locked by a password. */
  def eui_pdf_open(bytes: Array[Byte], status: Array[Int]): Long = Frame { f =>
    val s = f.allocate(4L)
    val id = MediaLib.eui_pdf_open(f.bytes(bytes, bytes.length), bytes.length.toLong, s)
    status(0) = s.get(ValueLayout.JAVA_INT, 0L)
    id
  }
  def eui_pdf_pages(doc: Long): Int = MediaLib.eui_pdf_pages(doc)
  def eui_pdf_page_size(doc: Long, page: Int, out: Array[Double]): Int = Frame { f =>
    val o = f.allocate(16L)
    val n = MediaLib.eui_pdf_page_size(doc, page, o)
    MemorySegment.copy(o, ValueLayout.JAVA_DOUBLE, 0L, out, 0, 2)
    n
  }
  def eui_pdf_render(doc: Long, page: Int, scale: Double, name: String): Long =
    Frame(f => MediaLib.eui_pdf_render(doc, page, scale, f.str(name)))
  def eui_pdf_release(name: String): Unit = Frame(f => MediaLib.eui_pdf_release(f.str(name)))
  def eui_pdf_words(doc: Long, page: Int): String = {
    val p = MediaLib.eui_pdf_words(doc, page)
    if (p.address() == 0L) ""
    else {
      val s = Frame.string(p)
      everyui.qt.Lib.eui_free_str(p)
      s
    }
  }
  def eui_pdf_close(doc: Long): Unit = MediaLib.eui_pdf_close(doc)
}

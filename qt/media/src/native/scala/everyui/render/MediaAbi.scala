package everyui.render

import scala.scalanative.unsafe.*
import scala.scalanative.unsigned.*

/** everyui-qt-media's part of the Qt layer's C ABI (everyui.h; everyui_qt_media.cpp) in Scala's own types: its
  * players installed in the tree, and voice audio. Scala Native's edition, over the generated externs (`MediaLib`);
  * the JVM's (media/src/jvm) has the same calls over FFM. */
object MediaAbi {
  def eui_media_install(): Unit = MediaLib.eui_media_install()
  def eui_audio_capturable(): Int = MediaLib.eui_audio_capturable()
  def eui_audio_playable(): Int = MediaLib.eui_audio_playable()
  /** Whether a player plays a sound or a video of content type `kind`: 1 or 0. */
  def eui_media_plays(kind: String): Int = Zone.acquire { implicit z => MediaLib.eui_media_plays(toCString(kind)) }
  /** A capture from the default microphone at `rate`, the rate it opened at into `opened(0)`; 0 where there is none. */
  def eui_audio_in(rate: Int, opened: Array[Int]): Long = MediaLib.eui_audio_in(rate, opened.at(0))
  /** Up to `capacity` frames heard, into `out`: how many. */
  def eui_audio_read(capture: Long, out: Array[Short], capacity: Int): Int =
    if (capacity <= 0) 0 else MediaLib.eui_audio_read(capture, out.at(0), capacity)
  def eui_audio_in_stop(capture: Long): Unit = MediaLib.eui_audio_in_stop(capture)
  def eui_audio_out(rate: Int): Long = MediaLib.eui_audio_out(rate)
  def eui_audio_write(output: Long, samples: Array[Short], frames: Int, volume: Double): Unit =
    if (frames > 0) MediaLib.eui_audio_write(output, samples.at(0), frames, volume)
  def eui_audio_flush(output: Long): Unit = MediaLib.eui_audio_flush(output)
  def eui_audio_close(output: Long): Unit = MediaLib.eui_audio_close(output)
  /** A PDF opened from `bytes`, its number; 0 where it is not, `status(0)` 1 damaged, 2 locked by a password. */
  def eui_pdf_open(bytes: Array[Byte], status: Array[Int]): Long =
    MediaLib.eui_pdf_open(if (bytes.isEmpty) null else bytes.at(0), bytes.length.toCSize, status.at(0))
  def eui_pdf_pages(doc: Long): Int = MediaLib.eui_pdf_pages(doc)
  def eui_pdf_page_size(doc: Long, page: Int, out: Array[Double]): Int = MediaLib.eui_pdf_page_size(doc, page, out.at(0))
  def eui_pdf_render(doc: Long, page: Int, scale: Double, name: String): Long =
    Zone.acquire { implicit z => MediaLib.eui_pdf_render(doc, page, scale, toCString(name)) }
  def eui_pdf_release(name: String): Unit = Zone.acquire { implicit z => MediaLib.eui_pdf_release(toCString(name)) }
  def eui_pdf_words(doc: Long, page: Int): String = {
    val p = MediaLib.eui_pdf_words(doc, page)
    if (p == null) ""
    else {
      val s = fromCString(p)
      everyui.qt.Lib.eui_free_str(p)
      s
    }
  }
  def eui_pdf_close(doc: Long): Unit = MediaLib.eui_pdf_close(doc)
}

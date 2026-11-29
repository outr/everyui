package everyui.render

import scala.scalanative.unsafe.*

/** everyui-qt-media's part of the Qt layer's C ABI (everyui.h; everyui_qt_media.cpp): its players installed in the
  * tree, and voice audio. */
@extern
object MediaAbi {
  def eui_media_install(): Unit = extern
  def eui_audio_capturable(): CInt = extern
  def eui_audio_playable(): CInt = extern
  def eui_audio_in(rate: CInt, opened: Ptr[CInt]): Long = extern
  def eui_audio_read(capture: Long, out: Ptr[CShort], capacity: CInt): CInt = extern
  def eui_audio_in_stop(capture: Long): Unit = extern
  def eui_audio_out(rate: CInt): Long = extern
  def eui_audio_write(output: Long, samples: Ptr[CShort], frames: CInt, volume: CDouble): Unit = extern
  def eui_audio_flush(output: Long): Unit = extern
  def eui_audio_close(output: Long): Unit = extern
}

package everyui.qt

import scala.scalanative.unsafe.*

/** The render library's C ABI (resources/scala-native/everyui.h, drawn by everyui_qt.cpp): a node is a number, set by
  * property, placed in a parent, and heard through the one callback given `eui_init`. */
@extern object Abi {
  type Callback = CFuncPtr5[Long, CInt, CDouble, CDouble, CString, CInt]

  def eui_init(app: CString, width: CInt, height: CInt, callback: Callback): CInt = extern
  def eui_load_font(path: CString): CInt = extern
  /** The main loop: the thread is in Qt's code until the window closes, so the collector is not to wait for it. */
  @blocking def eui_run(): Unit = extern
  def eui_quit(): Unit = extern
  def eui_window(width: CInt, height: CInt, shown: CInt): Unit = extern
  def eui_app_id(id: CString): Unit = extern
  def eui_window_place(x: CInt, y: CInt): Unit = extern
  def eui_window_geometry(out: Ptr[CInt]): Unit = extern
  def eui_spawn(command: CString): CInt = extern

  def eui_node_new(kind: CInt): Long = extern
  def eui_node_free(node: Long): Unit = extern
  def eui_set_root(node: Long): Unit = extern
  def eui_insert(parent: Long, child: Long, index: CInt): Unit = extern
  def eui_append(parent: Long, child: Long): Unit = extern
  def eui_remove(child: Long): Unit = extern

  def eui_set_f64(node: Long, prop: CInt, v: CDouble): Unit = extern
  def eui_set_i32(node: Long, prop: CInt, v: CInt): Unit = extern
  def eui_set_str(node: Long, prop: CInt, s: CString): Unit = extern
  def eui_get_f64(node: Long, prop: CInt): CDouble = extern
  def eui_get_i32(node: Long, prop: CInt): CInt = extern
  def eui_get_str(node: Long, prop: CInt): CString = extern
  def eui_free_str(s: CString): Unit = extern
  def eui_select(node: Long, start: CInt, end: CInt): Unit = extern
  def eui_measure_text(node: Long, wrapWidth: CDouble, width: Ptr[CDouble], height: Ptr[CDouble]): Unit = extern
  def eui_motion(node: Long, tracks: CString): Unit = extern
  def eui_runs_clear(node: Long): Unit = extern
  def eui_run_add(node: Long, text: CString, family: CString, weight: CInt, size: CDouble, flags: CInt, color: CString,
                  background: CString, letterSpacing: CDouble, href: CString, image: CString): Unit = extern

  def eui_image_add(name: CString, bytes: Ptr[Byte], length: CSize): CInt = extern
  def eui_image_size(name: CString, width: Ptr[CDouble], height: Ptr[CDouble]): CInt = extern
  def eui_image_cells(name: CString, across: CInt, down: CInt, out: Ptr[CInt]): CInt = extern
  def eui_image_cache(entries: Ptr[CInt], budget: CDouble): CDouble = extern
  def eui_snapshot(node: Long, scale: CDouble, width: Ptr[CInt], height: Ptr[CInt], length: Ptr[CSize]): Ptr[Byte] = extern
  def eui_picture(bytes: Ptr[Byte], length: CSize, width: CInt, height: CInt, fit: CInt, fill: CString, out: Ptr[CSize]): Ptr[Byte] = extern
  def eui_free_bytes(bytes: Ptr[Byte]): Unit = extern

  def eui_listen(node: Long, event: CInt): Unit = extern
  def eui_focus(node: Long, on: CInt): Unit = extern
  def eui_after(ms: CDouble, token: Long): Unit = extern
  def eui_next_frame(): Unit = extern

  def eui_clipboard_set(text: CString, html: CString): CInt = extern
  def eui_clipboard_get(): CString = extern
  def eui_open_url(url: CString): CInt = extern
  def eui_keep_awake(on: CInt): Unit = extern
  def eui_location_supported(): CInt = extern
  def eui_location_start(token: Long, precise: CInt, distance: CDouble): Unit = extern
  def eui_location_stop(token: Long): Unit = extern
  def eui_file_dialog(token: Long, mode: CInt, title: CString, name: CString, filters: CString): CInt = extern
  def eui_file_dialog_close(token: Long): Unit = extern
  def eui_keep_running(on: CInt): Unit = extern
  def eui_screen_area(x: CInt, y: CInt, out: Ptr[CInt]): Unit = extern
  def eui_popup(node: Long, x: CInt, y: CInt, width: CInt, height: CInt, on: CInt): Unit = extern
  def eui_decode(bytes: Ptr[Byte], length: CSize, width: Ptr[CInt], height: Ptr[CInt]): Ptr[CInt] = extern
  def eui_announce(words: CString, assertive: CInt): Unit = extern
  def eui_zone_offset(ms: CDouble): CDouble = extern
  def eui_zone_next(ms: CDouble): CDouble = extern
  def eui_collate(a: CString, b: CString, language: CString): CInt = extern
  def eui_launcher(progress: CDouble, count: CInt): Unit = extern
  def eui_media_tracks(node: Long): CString = extern
  def eui_media_info(node: Long, field: CInt): CString = extern
  def eui_audio_capturable(): CInt = extern
  def eui_audio_playable(): CInt = extern
  def eui_audio_in(rate: CInt, opened: Ptr[CInt]): Long = extern
  def eui_audio_read(capture: Long, out: Ptr[CShort], capacity: CInt): CInt = extern
  def eui_audio_in_stop(capture: Long): Unit = extern
  def eui_audio_out(rate: CInt): Long = extern
  def eui_audio_write(output: Long, samples: Ptr[CShort], frames: CInt, volume: CDouble): Unit = extern
  def eui_audio_flush(output: Long): Unit = extern
  def eui_audio_close(output: Long): Unit = extern

  def eui_screenshot(path: CString): CInt = extern
  def eui_frames_record(on: CInt): Unit = extern
  def eui_frames_read(out: Ptr[CDouble], cap: CSize): CSize = extern
  def eui_calls(): Long = extern
  def eui_now(): CDouble = extern
  def eui_test_key(name: CString, pressed: CInt): CInt = extern
  def eui_test_click(node: Long): CInt = extern
  def eui_test_type(node: Long, text: CString): CInt = extern
  def eui_test_point(x: CDouble, y: CDouble): CInt = extern
  def eui_test_wheel(x: CDouble, y: CDouble, dy: CDouble): CInt = extern
  def eui_test_pump(ms: CDouble): Unit = extern
}

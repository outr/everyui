package everyui.qt

import scala.scalanative.libc.string.memcpy
import scala.scalanative.unsafe.*
import scala.scalanative.unsigned.*

/** The render library's C ABI (everyui.h) in Scala's own types, the program's one way to the Qt layer: words as
  * Strings, bytes and numbers as arrays, and a value the call fills in given as an array it fills. Scala Native's
  * edition, over the externs generated from the header (`Lib`): words go as C strings made for the call, and what the
  * layer makes (words, a PNG, pixels) is copied out and given back. The JVM's edition (qt/src/jvm) has the same calls
  * over FFM, so everything over them is compiled unchanged on both. */
object Abi {
  // the one callback eui_init is given: a C function pointer, which captures nothing, so it goes to Host
  private val events: Lib.eui_event_fn = (node: Long, event: CInt, a: CDouble, b: CDouble, text: CString) =>
    Host.handle(node, event, a, b, if (text == null) null else fromCString(text))

  private def taken(c: CString): String =
    if (c == null) ""
    else {
      val s = fromCString(c)
      Lib.eui_free_str(c)
      s
    }

  private def copied(p: Ptr[Byte], n: Int): Array[Byte] = {
    val out = new Array[Byte](n)
    if (n > 0) memcpy(out.at(0), p, n.toCSize)
    Lib.eui_free_bytes(p)
    out
  }

  /** `run` on the thread that will draw: this one, the program's first, whose loop runs until the window closes. */
  def onGuiThread(run: () => Unit): Unit = run()

  def eui_init(app: String, width: Int, height: Int): Int =
    Zone.acquire { implicit z => Lib.eui_init(toCString(app), width, height, events) }
  def eui_load_font(path: String): Int = Zone.acquire { implicit z => Lib.eui_load_font(toCString(path)) }
  def eui_run(): Unit = Lib.eui_run()
  def eui_quit(): Unit = Lib.eui_quit()
  def eui_share_gl(): Unit = Lib.eui_share_gl()
  def eui_window(width: Int, height: Int, shown: Int): Unit = Lib.eui_window(width, height, shown)
  def eui_app_id(id: String): Unit = Zone.acquire { implicit z => Lib.eui_app_id(toCString(id)) }
  def eui_window_place(x: Int, y: Int): Unit = Lib.eui_window_place(x, y)
  /** Where the window is, its content's size and whether it is shown, into `out(0..4)`. */
  def eui_window_geometry(out: Array[Int]): Unit = Lib.eui_window_geometry(out.at(0))
  def eui_spawn(command: String): Int = Zone.acquire { implicit z => Lib.eui_spawn(toCString(command)) }

  inline def eui_node_new(kind: Int): Long = Lib.eui_node_new(kind)
  inline def eui_node_free(node: Long): Unit = Lib.eui_node_free(node)
  inline def eui_set_root(node: Long): Unit = Lib.eui_set_root(node)
  inline def eui_insert(parent: Long, child: Long, index: Int): Unit = Lib.eui_insert(parent, child, index)
  inline def eui_append(parent: Long, child: Long): Unit = Lib.eui_append(parent, child)
  inline def eui_remove(child: Long): Unit = Lib.eui_remove(child)

  inline def eui_set_f64(node: Long, prop: Int, v: Double): Unit = Lib.eui_set_f64(node, prop, v)
  inline def eui_set_i32(node: Long, prop: Int, v: Int): Unit = Lib.eui_set_i32(node, prop, v)
  def eui_set_str(node: Long, prop: Int, s: String): Unit =
    Zone.acquire { implicit z => Lib.eui_set_str(node, prop, toCString(s)) }
  inline def eui_get_f64(node: Long, prop: Int): Double = Lib.eui_get_f64(node, prop)
  inline def eui_get_i32(node: Long, prop: Int): Int = Lib.eui_get_i32(node, prop)
  def eui_get_str(node: Long, prop: Int): String = taken(Lib.eui_get_str(node, prop))
  inline def eui_select(node: Long, start: Int, end: Int): Unit = Lib.eui_select(node, start, end)
  /** The words' width and height into `out(0)` and `out(1)`. */
  def eui_measure_text(node: Long, wrapWidth: Double, out: Array[Double]): Unit =
    Lib.eui_measure_text(node, wrapWidth, out.at(0), out.at(1))
  def eui_motion(node: Long, tracks: String): Unit = Zone.acquire { implicit z => Lib.eui_motion(node, toCString(tracks)) }
  inline def eui_runs_clear(node: Long): Unit = Lib.eui_runs_clear(node)
  def eui_run_add(node: Long, text: String, family: String, weight: Int, size: Double, flags: Int, color: String,
                  background: String, letterSpacing: Double, href: String, image: String): Unit = Zone.acquire { implicit z =>
    Lib.eui_run_add(node, toCString(text), toCString(family), weight, size, flags, toCString(color),
      toCString(background), letterSpacing, toCString(href), toCString(image))
  }

  def eui_image_add(name: String, bytes: Array[Byte]): Int =
    Zone.acquire { implicit z => Lib.eui_image_add(toCString(name), bytes.at(0), bytes.length.toCSize) }
  /** The picture's natural size into `out(0)` and `out(1)`; 0 where it has one. */
  def eui_image_size(name: String, out: Array[Double]): Int =
    Zone.acquire { implicit z => Lib.eui_image_size(toCString(name), out.at(0), out.at(1)) }
  def eui_image_cells(name: String, across: Int, down: Int, out: Array[Int]): Int =
    Zone.acquire { implicit z => Lib.eui_image_cells(toCString(name), across, down, out.at(0)) }
  /** The cache's size in kB, its entries into `entries(0)`. */
  def eui_image_cache(entries: Array[Int], budget: Double): Double = Lib.eui_image_cache(entries.at(0), budget)
  /** A PNG of the node, its width and height into `size(0)` and `size(1)`; null where none was made. */
  def eui_snapshot(node: Long, scale: Double, size: Array[Int]): Array[Byte] = {
    val length = stackalloc[CSize]()
    val png = Lib.eui_snapshot(node, scale, size.at(0), size.at(1), length)
    if (png == null) null else copied(png, (!length).toInt)
  }
  /** A picture's bytes (or an SVG document) drawn `width` by `height` as a PNG; null where it does not draw. */
  def eui_picture(bytes: Array[Byte], width: Int, height: Int, fit: Int, fill: String): Array[Byte] = {
    val length = stackalloc[CSize]()
    val png = Zone.acquire { implicit z =>
      Lib.eui_picture(bytes.at(0), bytes.length.toCSize, width, height, fit, toCString(fill), length)
    }
    if (png == null) null else copied(png, (!length).toInt)
  }

  inline def eui_listen(node: Long, event: Int): Unit = Lib.eui_listen(node, event)
  inline def eui_focus(node: Long, on: Int): Unit = Lib.eui_focus(node, on)
  inline def eui_after(ms: Double, token: Long): Unit = Lib.eui_after(ms, token)
  inline def eui_next_frame(): Unit = Lib.eui_next_frame()

  def eui_clipboard_set(text: String, html: String): Int =
    Zone.acquire { implicit z => Lib.eui_clipboard_set(toCString(text), toCString(html)) }
  def eui_clipboard_get(): String = taken(Lib.eui_clipboard_get())
  def eui_open_url(url: String): Int = Zone.acquire { implicit z => Lib.eui_open_url(toCString(url)) }
  def eui_file_dialog(token: Long, mode: Int, title: String, name: String, filters: String): Int =
    Zone.acquire { implicit z => Lib.eui_file_dialog(token, mode, toCString(title), toCString(name), toCString(filters)) }
  def eui_file_dialog_close(token: Long): Unit = Lib.eui_file_dialog_close(token)
  def eui_keep_running(on: Int): Unit = Lib.eui_keep_running(on)
  /** The free area of the screen at x, y into `out(0..3)`. */
  def eui_screen_area(x: Int, y: Int, out: Array[Int]): Unit = Lib.eui_screen_area(x, y, out.at(0))
  def eui_popup(node: Long, x: Int, y: Int, width: Int, height: Int, on: Int): Unit =
    Lib.eui_popup(node, x, y, width, height, on)
  /** A picture's pixels (ARGB, row by row), its width and height into `size(0)` and `size(1)`; null where it does not
    * decode. */
  def eui_decode(bytes: Array[Byte], size: Array[Int]): Array[Int] = {
    val decoded = Lib.eui_decode(bytes.at(0), bytes.length.toCSize, size.at(0), size.at(1))
    if (decoded == null) null
    else {
      val n = size(0) * size(1)
      val px = new Array[Int](n)
      if (n > 0) memcpy(px.at(0).asInstanceOf[Ptr[Byte]], decoded.asInstanceOf[Ptr[Byte]], (n * 4).toCSize)
      Lib.eui_free_bytes(decoded.asInstanceOf[Ptr[Byte]])
      px
    }
  }
  def eui_announce(words: String, assertive: Int): Unit =
    Zone.acquire { implicit z => Lib.eui_announce(toCString(words), assertive) }
  def eui_zone_offset(ms: Double): Double = Lib.eui_zone_offset(ms)
  def eui_zone_next(ms: Double): Double = Lib.eui_zone_next(ms)
  def eui_collate(a: String, b: String, language: String): Int =
    Zone.acquire { implicit z => Lib.eui_collate(toCString(a), toCString(b), toCString(language)) }
  def eui_media_tracks(node: Long): String = taken(Lib.eui_media_tracks(node))
  def eui_media_info(node: Long, field: Int): String = taken(Lib.eui_media_info(node, field))

  def eui_screenshot(path: String): Int = Zone.acquire { implicit z => Lib.eui_screenshot(toCString(path)) }
  def eui_test_screen(path: String): Int = Zone.acquire { implicit z => Lib.eui_test_screen(toCString(path)) }
  def eui_test_font_weight(family: String, weight: Int, italic: Int): Int =
    Zone.acquire { implicit z => Lib.eui_test_font_weight(toCString(family), weight, italic) }
  def eui_test_css_weight(weights: String, weight: Int): Int =
    Zone.acquire { implicit z => Lib.eui_test_css_weight(toCString(weights), weight) }
  def eui_frames_record(on: Int): Unit = Lib.eui_frames_record(on)
  /** The frames recorded into `out` (four numbers each), how many numbers. */
  def eui_frames_read(out: Array[Double]): Int = Lib.eui_frames_read(out.at(0), out.length.toCSize).toInt
  def eui_audit(on: Int): Unit = Lib.eui_audit(on)
  def eui_audit_report(): String = taken(Lib.eui_audit_report())
  inline def eui_calls(): Long = Lib.eui_calls()
  inline def eui_now(): Double = Lib.eui_now()
  def eui_test_key(name: String, pressed: Int): Int = Zone.acquire { implicit z => Lib.eui_test_key(toCString(name), pressed) }
  def eui_test_chord(name: String, modifiers: Int): Int =
    Zone.acquire { implicit z => Lib.eui_test_chord(toCString(name), modifiers) }
  def eui_test_click(node: Long): Int = Lib.eui_test_click(node)
  def eui_test_type(node: Long, text: String): Int =
    Zone.acquire { implicit z => Lib.eui_test_type(node, toCString(text)) }
  def eui_test_point(x: Double, y: Double): Int = Lib.eui_test_point(x, y)
  def eui_test_mouse(kind: Int, x: Double, y: Double, modifiers: Int): Int = Lib.eui_test_mouse(kind, x, y, modifiers)
  def eui_test_wheel(x: Double, y: Double, dy: Double): Int = Lib.eui_test_wheel(x, y, dy)
  def eui_test_pump(ms: Double): Unit = Lib.eui_test_pump(ms)
}

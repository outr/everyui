package everyui.qt

import scala.scalanative.libc.stdlib.{free, malloc}
import scala.scalanative.libc.string.memcpy
import scala.scalanative.runtime.{Intrinsics, RawPtr, fromRawPtr, toRawPtr}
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

  // `s` as NUL-terminated UTF-8 in the call's zone (null as ""), encoded here as `getBytes` would (an unpaired
  // surrogate as "?"): `toCString` went through `getBytes`, whose encoder cost 4.8 KB of the collected heap a call, six
  // calls a run of styled words, every run of a line at every token of a reply streaming in
  private def cstr(s: String)(using z: Zone): CString = {
    val text = if (s == null) "" else s
    val out = alloc[Byte](utf8(text) + 1)
    write(text, toRawPtr(out))
    out
  }

  // the words of the calls under way on the drawing thread, in one buffer of C's kept for the program's life, each
  // call's after those of the calls it is inside (an event the layer tells in a call makes calls of its own) and taken
  // back as it returns: a call's words cost nothing of the collected heap but the pointer to each, where a zone of its
  // own (`Zone.acquire`) cost 0.7 KB of it a call in a debug build as apps ship, its sizes' unsigned arithmetic boxed.
  // Words that do not fit go in a buffer of their own, let go as the outermost call returns, and the room is made as
  // big as they needed then, up to `roomMost` (words longer than that, a document set whole, always go apart).
  private var room: RawPtr = null
  private var roomSize = 0
  private var used = 0
  private var depth = 0
  private var wanted = 0
  private var spilled: List[RawPtr] = Nil
  private val roomMost = 65536

  // whether this thread writes its calls' words in the room: the drawing thread's, where the program's calls are made
  private def roomy: Boolean = Thread.currentThread() eq Host.drawing

  // a call begun: where its words start
  private def enter(): Int = {
    if (depth == 0 && wanted > roomSize && roomSize < roomMost) {
      if (room != null) free(fromRawPtr[Byte](room))
      roomSize = math.min(roomMost, math.max(4096, wanted * 2))
      room = toRawPtr(malloc(roomSize.toCSize))
    }
    depth += 1
    used
  }

  // the call begun at `mark` returned: its words let go
  private def leave(mark: Int): Unit = {
    used = mark
    depth -= 1
    if (depth == 0 && spilled.nonEmpty) {
      spilled.foreach(p => free(fromRawPtr[Byte](p)))
      spilled = Nil
    }
  }

  // `s` written into the room for the call under way, as `cstr` writes it: where it is, for a call of `Raw`'s
  private def put(s: String): RawPtr = {
    val text = if (s == null) "" else s
    val n = utf8(text) + 1
    wanted = math.max(wanted, used + n)
    val raw =
      if (room != null && used + n <= roomSize) {
        val at = Intrinsics.elemRawPtr(room, Intrinsics.castIntToRawSize(used))
        used += n
        at
      }
      else {
        val p = toRawPtr(malloc(n.toCSize))
        spilled = p :: spilled
        p
      }
    write(text, raw)
    raw
  }

  // the calls whose words go from the room, each word where it is in it: a `CString` was an object made for each
  @extern private object Raw {
    @name("eui_set_str") def setStr(node: Long, prop: CInt, s: RawPtr): Unit = extern
    @name("eui_motion") def motion(node: Long, tracks: RawPtr): Unit = extern
    @name("eui_run_add") def runAdd(node: Long, text: RawPtr, family: RawPtr, weight: CInt, size: CDouble, flags: CInt,
                                    color: RawPtr, background: RawPtr, letterSpacing: CDouble, href: RawPtr,
                                    image: RawPtr): Unit = extern
  }

  // how many bytes `text` takes as UTF-8, as `write` writes it
  private def utf8(text: String): Int = {
    var n = 0
    var i = 0
    while (i < text.length) {
      val c = text.charAt(i)
      n += (if (c < 0x80) 1 else if (c < 0x800) 2 else if (Abi.paired(text, i)) 4 else if (Character.isSurrogate(c)) 1
        else 3)
      i += (if (Abi.paired(text, i)) 2 else 1)
    }
    n
  }

  // `text` as UTF-8 at `raw`, NUL-terminated
  private def write(text: String, raw: RawPtr): Unit = {
    var k = 0
    var i = 0
    while (i < text.length) {
      val c = text.charAt(i)
      if (c < 0x80) {
        poke(raw, k, c)
        k += 1
        i += 1
      }
      else if (c < 0x800) {
        poke(raw, k, 0xC0 | (c >> 6))
        poke(raw, k + 1, 0x80 | (c & 0x3F))
        k += 2
        i += 1
      }
      else if (Abi.paired(text, i)) {
        val p = Character.toCodePoint(c, text.charAt(i + 1))
        poke(raw, k, 0xF0 | (p >> 18))
        poke(raw, k + 1, 0x80 | ((p >> 12) & 0x3F))
        poke(raw, k + 2, 0x80 | ((p >> 6) & 0x3F))
        poke(raw, k + 3, 0x80 | (p & 0x3F))
        k += 4
        i += 2
      }
      else if (Character.isSurrogate(c)) {
        poke(raw, k, '?')
        k += 1
        i += 1
      }
      else {
        poke(raw, k, 0xE0 | (c >> 12))
        poke(raw, k + 1, 0x80 | ((c >> 6) & 0x3F))
        poke(raw, k + 2, 0x80 | (c & 0x3F))
        k += 3
        i += 1
      }
    }
    poke(raw, k, 0)
  }

  // byte `b` at `k` past `raw`, written with nothing made (in a build that does not inline, `Ptr` indexing made a pointer
  // for each byte)
  private def poke(raw: RawPtr, k: Int, b: Int): Unit =
    Intrinsics.storeByte(Intrinsics.elemRawPtr(raw, Intrinsics.castIntToRawSize(k)), b.toByte)

  // whether `s` holds a surrogate pair at `i`
  private def paired(s: String, i: Int): Boolean =
    Character.isHighSurrogate(s.charAt(i)) && i + 1 < s.length && Character.isLowSurrogate(s.charAt(i + 1))

  /** `run` on the thread that will draw: this one, the program's first, whose loop runs until the window closes. */
  def onGuiThread(run: () => Unit): Unit = run()

  // (no shutdown hook guards the exit here, as the JVM's does: Scala Native runs its hooks inside C's `exit`, after Qt's
  // statics have gone. The layer's own `exit`, which main's return reaches too, lets Qt go, or guards the exit, before
  // C's handlers: everyui_exit.cpp, "the program's exit on Scala Native")
  def eui_init(app: String, width: Int, height: Int): Int =
    Zone.acquire { implicit z => Lib.eui_init(cstr(app), width, height, events) }
  /** The layer let go of without its loop (everyui.h), on the thread that made it, the loop not running. */
  def eui_end(): Unit = Lib.eui_end()
  def eui_load_font(path: String): Int = Zone.acquire { implicit z => Lib.eui_load_font(cstr(path)) }
  def eui_run(): Int = Lib.eui_run()
  def eui_quit(): Unit = Lib.eui_quit()
  def eui_share_gl(): Unit = Lib.eui_share_gl()
  /** A window (by its root, 0 the first open): its size where above 0, and shown (1), hidden (0), raised (2), closed (3). */
  def eui_window(win: Long, width: Int, height: Int, shown: Int): Unit = Lib.eui_window(win, width, height, shown)
  def eui_app_id(id: String): Unit = Zone.acquire { implicit z => Lib.eui_app_id(cstr(id)) }
  def eui_window_place(win: Long, x: Int, y: Int): Unit = Lib.eui_window_place(win, x, y)
  /** Where a window is, its content's size and whether it is shown, into `out(0..4)`. */
  def eui_window_geometry(win: Long, out: Array[Int]): Unit = Lib.eui_window_geometry(win, out.at(0))
  /** Another window, its content `root`, `width` by `height`, not yet shown: 0 where it was made. */
  def eui_window_open(root: Long, width: Int, height: Int): Int = Lib.eui_window_open(root, width, height)
  /** The root of the window `node` is in, 0 for none. */
  def eui_window_of(node: Long): Long = Lib.eui_window_of(node)
  /** A window's pixel ratio, focus, refresh rate, minimised and shown, into `out(0..4)`. */
  def eui_window_facts(win: Long, out: Array[Double]): Unit = Lib.eui_window_facts(win, out.at(0))
  /** A window's corner, content's size and maximised, into `out(0..4)`; and its screen's name. */
  def eui_window_frame(win: Long, out: Array[Double]): Unit = Lib.eui_window_frame(win, out.at(0))
  def eui_window_screen(win: Long): String = taken(Lib.eui_window_screen(win))
  def eui_window_handle(win: Long): String = taken(Lib.eui_window_handle(win))
  /** A window put where a session kept it (everyui.h). */
  def eui_window_restore(win: Long, x: Int, y: Int, width: Int, height: Int, maximized: Int, placed: Int, screen: String): Unit =
    Zone.acquire { implicit z => Lib.eui_window_restore(win, x, y, width, height, maximized, placed, cstr(screen)) }
  /** Windows the compositor brings back under names (everyui.h): the session to resume, before eui_init; its id; a
    * window's name, before it is first shown (1 where the compositor is asked to restore it); a name forgotten. */
  def eui_window_session(id: String): Unit = Zone.acquire { implicit z => Lib.eui_window_session(cstr(id)) }
  def eui_window_session_id(): String = taken(Lib.eui_window_session_id())
  def eui_window_name(win: Long, name: String): Int = Zone.acquire { implicit z => Lib.eui_window_name(win, cstr(name)) }
  def eui_window_forget(name: String): Unit = Zone.acquire { implicit z => Lib.eui_window_forget(cstr(name)) }

  inline def eui_node_new(kind: Int): Long = Lib.eui_node_new(kind)
  inline def eui_node_free(node: Long): Unit = Lib.eui_node_free(node)
  inline def eui_set_root(node: Long): Unit = Lib.eui_set_root(node)
  inline def eui_insert(parent: Long, child: Long, index: Int): Unit = Lib.eui_insert(parent, child, index)
  inline def eui_append(parent: Long, child: Long): Unit = Lib.eui_append(parent, child)
  inline def eui_remove(child: Long): Unit = Lib.eui_remove(child)

  inline def eui_set_f64(node: Long, prop: Int, v: Double): Unit = Lib.eui_set_f64(node, prop, v)
  inline def eui_set_i32(node: Long, prop: Int, v: Int): Unit = Lib.eui_set_i32(node, prop, v)
  def eui_set_str(node: Long, prop: Int, s: String): Unit =
    if (roomy) {
      val mark = enter()
      try Raw.setStr(node, prop, put(s)) finally leave(mark)
    }
    else Zone.acquire { implicit z => Lib.eui_set_str(node, prop, cstr(s)) }
  /** A node's face at once: laid out again once, where set one by one each laid its words out again. */
  def eui_set_font(node: Long, family: String, weight: Int, size: Double, italic: Int, lineHeight: Double,
                   baseline: Double): Unit =
    Zone.acquire { implicit z => Lib.eui_set_font(node, cstr(family), weight, size, italic, lineHeight, baseline) }
  inline def eui_get_f64(node: Long, prop: Int): Double = Lib.eui_get_f64(node, prop)
  inline def eui_get_i32(node: Long, prop: Int): Int = Lib.eui_get_i32(node, prop)
  def eui_get_str(node: Long, prop: Int): String = taken(Lib.eui_get_str(node, prop))
  inline def eui_select(node: Long, start: Int, end: Int): Unit = Lib.eui_select(node, start, end)
  /** The words' width and height into `out(0)` and `out(1)`. */
  def eui_measure_text(node: Long, wrapWidth: Double, out: Array[Double]): Unit =
    if (roomy) {
      Lib.eui_measure_text(node, wrapWidth, measuredAcross, measuredDown)
      out(0) = !measuredAcross
      out(1) = !measuredDown
    }
    else Lib.eui_measure_text(node, wrapWidth, out.at(0), out.at(1))
  /** Which of a text node's styled runs has its letters under `x`, `y` in its box, -1 for none. */
  inline def eui_run_at(node: Long, x: Double, y: Double): Int = Lib.eui_run_at(node, x, y)
  /** Where the words of its runs from character `from` up to `to` are drawn, in its box: x, y, width and height of a box
    * for each stretch of a line, as many as `out` holds, and how many there are. */
  def eui_run_boxes(node: Long, from: Int, to: Int, out: Array[Double]): Int =
    Lib.eui_run_boxes(node, from, to, out.at(0), out.length / 4)
  // where the drawing thread's measures are written, made once (`Array.at` made a pointer for each, twice a measure)
  private lazy val measuredAcross: Ptr[Double] = malloc(16.toCSize).asInstanceOf[Ptr[Double]]
  private lazy val measuredDown: Ptr[Double] = measuredAcross + 1
  def eui_motion(node: Long, tracks: String): Unit =
    if (roomy) {
      val mark = enter()
      try Raw.motion(node, put(tracks)) finally leave(mark)
    }
    else Zone.acquire { implicit z => Lib.eui_motion(node, cstr(tracks)) }
  inline def eui_runs_clear(node: Long): Unit = Lib.eui_runs_clear(node)
  def eui_run_add(node: Long, text: String, family: String, weight: Int, size: Double, flags: Int, color: String,
                  background: String, letterSpacing: Double, href: String, image: String): Unit =
    if (roomy) {
      val mark = enter()
      try Raw.runAdd(node, put(text), put(family), weight, size, flags, put(color), put(background), letterSpacing,
        put(href), put(image))
      finally leave(mark)
    }
    else Zone.acquire { implicit z =>
      Lib.eui_run_add(node, cstr(text), cstr(family), weight, size, flags, cstr(color),
        cstr(background), letterSpacing, cstr(href), cstr(image))
    }

  /** A picture's bytes under `name`, 0 where they are one; none lets the picture of that name go. */
  def eui_image_add(name: String, bytes: Array[Byte]): Int = {
    val handed = if (bytes.isEmpty) new Array[Byte](1) else bytes
    Zone.acquire { implicit z => Lib.eui_image_add(cstr(name), handed.at(0), bytes.length.toCSize) }
  }
  /** A file's picture (`bytes` empty: `name` its path) or a picture's bytes decoded off the drawing thread: the request's
    * number, told as `Ids.Picture` once it is handed over; 0 where there is nothing to wait for. */
  def eui_image_decode(name: String, bytes: Array[Byte]): Long = {
    val handed = if (bytes.isEmpty) new Array[Byte](1) else bytes
    Zone.acquire { implicit z => Lib.eui_image_decode(cstr(name), handed.at(0), bytes.length.toCSize).toLong }
  }
  def eui_image_report(): String = taken(Lib.eui_image_report())
  /** The moving pictures (everyui.h): how many play and rest and the frames drawn in all, then a line each. */
  def eui_image_moving(): String = taken(Lib.eui_image_moving())
  def eui_text_report(): String = taken(Lib.eui_text_report())
  /** How the layer came up (ms): `init <n> app <n> renderer <quick|raster> rhi <0|1>`, and where quick was asked
    * for, `check <n> <how> window <n>` (everyui.h). */
  def eui_start_report(): String = taken(Lib.eui_start_report())
  /** The picture's natural size into `out(0)` and `out(1)`; 0 where it has one. */
  def eui_image_size(name: String, out: Array[Double]): Int =
    Zone.acquire { implicit z => Lib.eui_image_size(cstr(name), out.at(0), out.at(1)) }
  def eui_image_cells(name: String, across: Int, down: Int, out: Array[Int]): Int =
    Zone.acquire { implicit z => Lib.eui_image_cells(cstr(name), across, down, out.at(0)) }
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
      Lib.eui_picture(bytes.at(0), bytes.length.toCSize, width, height, fit, cstr(fill), length)
    }
    if (png == null) null else copied(png, (!length).toInt)
  }

  inline def eui_listen(node: Long, event: Int): Unit = Lib.eui_listen(node, event)
  inline def eui_focus(node: Long, on: Int): Unit = Lib.eui_focus(node, on)
  inline def eui_after(ms: Double, token: Long): Unit = Lib.eui_after(ms, token)
  inline def eui_next_frame(): Unit = Lib.eui_next_frame()

  def eui_clipboard_set(text: String, html: String): Int =
    Zone.acquire { implicit z => Lib.eui_clipboard_set(cstr(text), cstr(html)) }
  def eui_clipboard_get(): String = taken(Lib.eui_clipboard_get())
  def eui_open_url(url: String): Int = Zone.acquire { implicit z => Lib.eui_open_url(cstr(url)) }
  def eui_activation_token(token: String): Unit = Zone.acquire { implicit z => Lib.eui_activation_token(cstr(token)) }
  def eui_file_dialog(token: Long, mode: Int, title: String, name: String, filters: String): Int =
    Zone.acquire { implicit z => Lib.eui_file_dialog(token, mode, cstr(title), cstr(name), cstr(filters)) }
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
    Zone.acquire { implicit z => Lib.eui_announce(cstr(words), assertive) }
  def eui_zone_offset(ms: Double): Double = Lib.eui_zone_offset(ms)
  def eui_zone_next(ms: Double): Double = Lib.eui_zone_next(ms)
  def eui_collate(a: String, b: String, language: String): Int =
    Zone.acquire { implicit z => Lib.eui_collate(cstr(a), cstr(b), cstr(language)) }
  def eui_media_tracks(node: Long): String = taken(Lib.eui_media_tracks(node))
  def eui_media_info(node: Long, field: Int): String = taken(Lib.eui_media_info(node, field))

  def eui_screenshot(path: String): Int = Zone.acquire { implicit z => Lib.eui_screenshot(cstr(path)) }
  def eui_test_screen(path: String): Int = Zone.acquire { implicit z => Lib.eui_test_screen(cstr(path)) }
  def eui_test_screen_pixel(x: Double, y: Double, out: Array[Double]): Int = Lib.eui_test_screen_pixel(x, y, out.at(0))
  def eui_test_raster(path: String): Int = Zone.acquire { implicit z => Lib.eui_test_raster(cstr(path)) }
  def eui_test_font_weight(family: String, weight: Int, italic: Int): Int =
    Zone.acquire { implicit z => Lib.eui_test_font_weight(cstr(family), weight, italic) }
  def eui_test_css_weight(weights: String, weight: Int): Int =
    Zone.acquire { implicit z => Lib.eui_test_css_weight(cstr(weights), weight) }
  def eui_frames_record(on: Int): Unit = Lib.eui_frames_record(on)
  /** The frames recorded into `out` (four numbers each), how many numbers. */
  def eui_frames_read(out: Array[Double]): Int = Lib.eui_frames_read(out.at(0), out.length.toCSize).toInt
  def eui_turns_record(on: Int): Unit = Lib.eui_turns_record(on)
  /** The turns recorded into `out` (two numbers each), how many turns there were; the recording emptied. */
  def eui_turns_read(out: Array[Double]): Int = Lib.eui_turns_read(out.at(0), out.length.toCSize).toInt
  def eui_audit(on: Int): Unit = Lib.eui_audit(on)
  def eui_audit_report(): String = taken(Lib.eui_audit_report())
  inline def eui_calls(): Long = Lib.eui_calls()
  inline def eui_now(): Double = Lib.eui_now()
  def eui_instructions(): Double = Lib.eui_instructions()
  def eui_test_key(name: String, pressed: Int): Int = Zone.acquire { implicit z => Lib.eui_test_key(cstr(name), pressed) }
  def eui_test_chord(name: String, modifiers: Int): Int =
    Zone.acquire { implicit z => Lib.eui_test_chord(cstr(name), modifiers) }
  def eui_test_click(node: Long): Int = Lib.eui_test_click(node)
  def eui_test_type(node: Long, text: String): Int =
    Zone.acquire { implicit z => Lib.eui_test_type(node, cstr(text)) }
  def eui_test_press(node: Long, name: String): Int =
    Zone.acquire { implicit z => Lib.eui_test_press(node, cstr(name)) }
  def eui_test_keyin(name: String, modifiers: Int): Int =
    Zone.acquire { implicit z => Lib.eui_test_keyin(cstr(name), modifiers) }
  def eui_test_side(forward: Int, x: Double, y: Double): Int = Lib.eui_test_side(forward, x, y)
  def eui_test_area_bar(node: Long, pointer: Int, out: Array[Double]): Int =
    Lib.eui_test_area_bar(node, pointer, out.at(0))
  def eui_caret_line(node: Long, show: Int, out: Array[Double]): Int = Lib.eui_caret_line(node, show, out.at(0))
  def eui_test_point(x: Double, y: Double): Int = Lib.eui_test_point(x, y)
  def eui_test_mouse(kind: Int, x: Double, y: Double, modifiers: Int): Int = Lib.eui_test_mouse(kind, x, y, modifiers)
  def eui_test_wheel(x: Double, y: Double, dx: Double, dy: Double): Int = Lib.eui_test_wheel(x, y, dx, dy)
  def eui_test_notch(x: Double, y: Double, notches: Double, pixels: Double): Int = Lib.eui_test_notch(x, y, notches, pixels)
  def eui_test_turn(x: Double, y: Double, angle: Double, pixels: Double, how: Int): Int = Lib.eui_test_turn(x, y, angle, pixels, how)
  def eui_test_wheel_lines(lines: Int): Int = Lib.eui_test_wheel_lines(lines)
  def eui_test_reachability(reachability: Int): Unit = Lib.eui_test_reachability(reachability)
  def eui_online(): Int = Lib.eui_online()
  def eui_test_window_mouse(kind: Int, x: Double, y: Double): Int = Lib.eui_test_window_mouse(kind, x, y)
  def eui_test_window_wheel(x: Double, y: Double, dy: Double): Int = Lib.eui_test_window_wheel(x, y, dy)
  def eui_test_window_type(text: String): Int =
    Zone.acquire { implicit z => Lib.eui_test_window_type(cstr(text)) }
  def eui_test_window_pointer(kind: Int, x: Double, y: Double, button: Int, modifiers: Int): Int =
    Lib.eui_test_window_pointer(kind, x, y, button, modifiers)
  def eui_test_window_notch(x: Double, y: Double, notches: Double, pixels: Double, modifiers: Int): Int =
    Lib.eui_test_window_notch(x, y, notches, pixels, modifiers)
  def eui_test_window_notch_across(x: Double, y: Double, notches: Double, pixels: Double, modifiers: Int): Int =
    Lib.eui_test_window_notch_across(x, y, notches, pixels, modifiers)
  def eui_test_window_pan(x: Double, y: Double, dx: Double, dy: Double): Int = Lib.eui_test_window_pan(x, y, dx, dy)
  def eui_test_window_turn(x: Double, y: Double, angle: Double, pixels: Double, how: Int): Int =
    Lib.eui_test_window_turn(x, y, angle, pixels, how)
  def eui_test_window_key(name: String, modifiers: Int, kind: Int): Int =
    Zone.acquire { implicit z => Lib.eui_test_window_key(cstr(name), modifiers, kind) }
  /** An input method's `preedit` (none for null) and `commit` for the window's focus; `out`: whether it takes one, and
    * the caret's box in the window (x, y, width, height). */
  def eui_test_window_ime(preedit: String, commit: String, out: Array[Double]): Int =
    Zone.acquire { implicit z =>
      Lib.eui_test_window_ime(if (preedit == null) null else cstr(preedit), cstr(commit), out.at(0))
    }
  def eui_test_window_touch(kind: Int, x: Double, y: Double): Int = Lib.eui_test_window_touch(kind, x, y)
  def eui_test_window_popup(out: Array[Double]): Int = Lib.eui_test_window_popup(out.at(0))
  def eui_test_window_drop(kind: Int, x: Double, y: Double, paths: String): Int =
    Zone.acquire { implicit z => Lib.eui_test_window_drop(kind, x, y, cstr(paths)) }
  def eui_test_window_away(away: Int): Int = Lib.eui_test_window_away(away)
  def eui_test_window_cursor(): Int = Lib.eui_test_window_cursor()
  def eui_test_tooltip(): String = taken(Lib.eui_test_tooltip())
  def eui_plain_tips(held: Int): Unit = Lib.eui_plain_tips(held)
  /** The node with the keyboard's focus, and in `active(0)` 1 where the window has the system's focus. */
  def eui_test_window_focus(active: Array[Int]): Long = Lib.eui_test_window_focus(active.at(0)).toLong
  /** The window's native id while shown (0 where not), and in `lost(0)` how many times its native surface was let go. */
  def eui_test_window(lost: Array[Int]): Long = Lib.eui_test_window(lost.at(0)).toLong
  def eui_test_swap_interval(): Int = Lib.eui_test_swap_interval()
  def eui_test_pixmap_cache(): Int = Lib.eui_test_pixmap_cache()
  def eui_test_exit(code: Int): Unit = Lib.eui_test_exit(code)
  def eui_test_display_lost(): Unit = Lib.eui_test_display_lost()
  def eui_test_pump(ms: Double): Unit = Lib.eui_test_pump(ms)
  def eui_test_target(win: Long): Unit = Lib.eui_test_target(win)
}

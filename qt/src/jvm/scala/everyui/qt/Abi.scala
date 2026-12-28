package everyui.qt

import java.lang.foreign.{MemorySegment, ValueLayout}

/** The render library's C ABI (everyui.h) in Scala's own types, the program's one way to the Qt layer: words as
  * Strings, bytes and numbers as arrays, and a value the call fills in given as an array it fills. The JVM's edition,
  * over the FFM bindings generated from the header (`Lib`, whose downcall handles are constants the JIT inlines): words
  * and out-values go in a `Frame` of the call's, and what the layer makes (words, a PNG, pixels) is copied out and given
  * back. Scala Native's edition (qt/src/native) has the same calls over its externs, so everything over them is
  * compiled unchanged on both. */
object Abi {
  import ValueLayout.{JAVA_DOUBLE, JAVA_INT, JAVA_LONG}

  // the one callback eui_init is given
  private val events: Lib.eui_event_fn = (node: Long, event: Int, a: Double, b: Double, text: MemorySegment) =>
    Host.handle(node, event, a, b, Frame.string(text))

  private def taken(p: MemorySegment): String =
    if (p.address() == 0L) ""
    else {
      val s = Frame.string(p)
      Lib.eui_free_str(p)
      s
    }

  private def copied(p: MemorySegment, n: Long): Array[Byte] = {
    val out = p.reinterpret(n).toArray(ValueLayout.JAVA_BYTE)
    Lib.eui_free_bytes(p)
    out
  }

  private def ints(from: MemorySegment, to: Array[Int], n: Int): Unit =
    MemorySegment.copy(from, JAVA_INT, 0L, to, 0, n)

  /** `run` on a thread of its own that becomes Qt's: the window is made there and its loop runs there until the
    * window closes, every event coming back on it, while this one waits. Its stack is a large one (64 MB), as the JVM's
    * first thread has by `-Xss`, so a deep chain of reactions is never short of room.
    *
    * The JVM ending meanwhile (a SIGTERM, `System.exit` on another thread) first ends Qt's loop and waits for it, up to
    * three seconds: it went on to run the libraries' own teardown (C's `exit`) while that thread was still painting, and
    * Qt crashed in a painter's state (a SIGSEGV in QPainterState, about one launch in 25 sent a SIGTERM mid-motion). */
  def onGuiThread(run: () => Unit): Unit = {
    var failed: Throwable = null
    val t = new Thread(null, () => {
      try run() catch { case e: Throwable => failed = e }
    }, "everyui-qt", 64L * 1024L * 1024L)
    val ending = new Thread(() => if (looping) {
      Lib.eui_quit()
      t.join(3000L)
    }, "everyui-qt-end")
    Runtime.getRuntime.addShutdownHook(ending)
    t.start()
    t.join()
    try Runtime.getRuntime.removeShutdownHook(ending) catch { case _: IllegalStateException => () }   // (ending already)
    if (failed != null) throw failed
  }
  // whether Qt's loop runs (`eui_run`), which the JVM ending waits out
  @volatile private var looping = false

  def eui_init(app: String, width: Int, height: Int): Int = {
    guarded
    Frame.gui = Thread.currentThread()
    Frame(f => Lib.eui_init(f.str(app), width, height, Lib.eui_event_fn(events)))
  }
  /** The layer let go of without its loop (everyui.h), on the thread that made it, the loop not running. */
  def eui_end(): Unit = Lib.eui_end()
  // the process's exit guarded once the program is ending (everyui.h: eui_exit_guard), where Qt is still up then: its
  // thread never came back to end it (the program ended on it, or the hook above waited it out)
  private lazy val guarded: Unit =
    Runtime.getRuntime.addShutdownHook(new Thread(() => Lib.eui_exit_guard(), "everyui-qt-exit"))
  def eui_load_font(path: String): Int = Frame(f => Lib.eui_load_font(f.str(path)))
  def eui_run(): Int = {
    looping = true
    try Lib.eui_run() finally looping = false
  }
  def eui_quit(): Unit = Lib.eui_quit()
  def eui_share_gl(): Unit = Lib.eui_share_gl()
  /** A window (by its root, 0 the first open): its size where above 0, and shown (1), hidden (0), raised (2), closed (3). */
  def eui_window(win: Long, width: Int, height: Int, shown: Int): Unit = Lib.eui_window(win, width, height, shown)
  def eui_app_id(id: String): Unit = Frame(f => Lib.eui_app_id(f.str(id)))
  def eui_window_place(win: Long, x: Int, y: Int): Unit = Lib.eui_window_place(win, x, y)
  /** Where a window is, its content's size and whether it is shown, into `out(0..4)`. */
  def eui_window_geometry(win: Long, out: Array[Int]): Unit = Frame { f =>
    val o = f.allocate(4L * 5)
    Lib.eui_window_geometry(win, o)
    ints(o, out, 5)
  }
  /** Another window, its content `root`, `width` by `height`, not yet shown: 0 where it was made. */
  def eui_window_open(root: Long, width: Int, height: Int): Int = Lib.eui_window_open(root, width, height)
  /** The root of the window `node` is in, 0 for none. */
  def eui_window_of(node: Long): Long = Lib.eui_window_of(node)
  /** A window's pixel ratio, focus, refresh rate, minimised and shown, into `out(0..4)`. */
  def eui_window_facts(win: Long, out: Array[Double]): Unit = Frame { f =>
    val o = f.allocate(8L * 5)
    Lib.eui_window_facts(win, o)
    MemorySegment.copy(o, JAVA_DOUBLE, 0L, out, 0, 5)
  }
  /** A window's corner, content's size and maximised, into `out(0..4)`; and its screen's name. */
  def eui_window_frame(win: Long, out: Array[Double]): Unit = Frame { f =>
    val o = f.allocate(8L * 5)
    Lib.eui_window_frame(win, o)
    MemorySegment.copy(o, JAVA_DOUBLE, 0L, out, 0, 5)
  }
  def eui_window_screen(win: Long): String = taken(Lib.eui_window_screen(win))
  def eui_window_handle(win: Long): String = taken(Lib.eui_window_handle(win))
  /** A window put where a session kept it (everyui.h). */
  def eui_window_restore(win: Long, x: Int, y: Int, width: Int, height: Int, maximized: Int, placed: Int, screen: String): Unit =
    Frame(f => Lib.eui_window_restore(win, x, y, width, height, maximized, placed, f.str(screen)))
  /** Windows the compositor brings back under names (everyui.h): the session to resume, before eui_init; its id; a
    * window's name, before it is first shown (1 where the compositor is asked to restore it); a name forgotten. */
  def eui_window_session(id: String): Unit = Frame(f => Lib.eui_window_session(f.str(id)))
  def eui_window_session_id(): String = taken(Lib.eui_window_session_id())
  def eui_window_name(win: Long, name: String): Int = Frame(f => Lib.eui_window_name(win, f.str(name)))
  def eui_window_forget(name: String): Unit = Frame(f => Lib.eui_window_forget(f.str(name)))

  inline def eui_node_new(kind: Int): Long = Lib.eui_node_new(kind)
  inline def eui_node_free(node: Long): Unit = Lib.eui_node_free(node)
  inline def eui_set_root(node: Long): Unit = Lib.eui_set_root(node)
  inline def eui_insert(parent: Long, child: Long, index: Int): Unit = Lib.eui_insert(parent, child, index)
  inline def eui_append(parent: Long, child: Long): Unit = Lib.eui_append(parent, child)
  inline def eui_remove(child: Long): Unit = Lib.eui_remove(child)

  inline def eui_set_f64(node: Long, prop: Int, v: Double): Unit = Lib.eui_set_f64(node, prop, v)
  inline def eui_set_i32(node: Long, prop: Int, v: Int): Unit = Lib.eui_set_i32(node, prop, v)
  def eui_set_str(node: Long, prop: Int, s: String): Unit = Frame(f => Lib.eui_set_str(node, prop, f.str(s)))
  /** A node's face at once: laid out again once, where set one by one each laid its words out again. */
  def eui_set_font(node: Long, family: String, weight: Int, size: Double, italic: Int, lineHeight: Double,
                   baseline: Double): Unit =
    Frame(f => Lib.eui_set_font(node, f.str(family), weight, size, italic, lineHeight, baseline))
  inline def eui_get_f64(node: Long, prop: Int): Double = Lib.eui_get_f64(node, prop)
  inline def eui_get_i32(node: Long, prop: Int): Int = Lib.eui_get_i32(node, prop)
  def eui_get_str(node: Long, prop: Int): String = taken(Lib.eui_get_str(node, prop))
  inline def eui_select(node: Long, start: Int, end: Int): Unit = Lib.eui_select(node, start, end)
  /** The words' width and height into `out(0)` and `out(1)`. */
  def eui_measure_text(node: Long, wrapWidth: Double, out: Array[Double]): Unit = Frame { f =>
    val o = f.allocate(16L)
    Lib.eui_measure_text(node, wrapWidth, o, o.asSlice(8L))
    out(0) = o.getAtIndex(JAVA_DOUBLE, 0L)
    out(1) = o.getAtIndex(JAVA_DOUBLE, 1L)
  }
  /** Which of a text node's styled runs has its letters under `x`, `y` in its box, -1 for none. */
  inline def eui_run_at(node: Long, x: Double, y: Double): Int = Lib.eui_run_at(node, x, y)
  /** Where the words of its runs from character `from` up to `to` are drawn, in its box: x, y, width and height of a box
    * for each stretch of a line, as many as `out` holds, and how many there are. */
  def eui_run_boxes(node: Long, from: Int, to: Int, out: Array[Double]): Int = Frame { f =>
    val o = f.allocate(8L * out.length)
    val n = Lib.eui_run_boxes(node, from, to, o, out.length / 4)
    MemorySegment.copy(o, JAVA_DOUBLE, 0L, out, 0, out.length)
    n
  }
  def eui_motion(node: Long, tracks: String): Unit = Frame(f => Lib.eui_motion(node, f.str(tracks)))
  inline def eui_runs_clear(node: Long): Unit = Lib.eui_runs_clear(node)
  def eui_run_add(node: Long, text: String, family: String, weight: Int, size: Double, flags: Int, color: String,
                  background: String, letterSpacing: Double, href: String, image: String): Unit = Frame { f =>
    Lib.eui_run_add(node, f.str(text), f.str(family), weight, size, flags, f.str(color), f.str(background),
      letterSpacing, f.str(href), f.str(image))
  }

  /** A picture's bytes under `name`, 0 where they are one; none lets the picture of that name go. */
  def eui_image_add(name: String, bytes: Array[Byte]): Int = {
    val handed = if (bytes.isEmpty) new Array[Byte](1) else bytes
    Frame(f => Lib.eui_image_add(f.str(name), f.bytes(handed, handed.length), bytes.length.toLong))
  }
  /** A file's picture (`bytes` empty: `name` its path) or a picture's bytes decoded off the drawing thread: the request's
    * number, told as `Ids.Picture` once it is handed over; 0 where there is nothing to wait for. */
  def eui_image_decode(name: String, bytes: Array[Byte]): Long = {
    val handed = if (bytes.isEmpty) new Array[Byte](1) else bytes
    Frame(f => Lib.eui_image_decode(f.str(name), f.bytes(handed, handed.length), bytes.length.toLong))
  }
  def eui_image_report(): String = taken(Lib.eui_image_report())
  /** The moving pictures (everyui.h): how many play and rest and the frames drawn in all, then a line each. */
  def eui_image_moving(): String = taken(Lib.eui_image_moving())
  def eui_text_report(): String = taken(Lib.eui_text_report())
  /** How the layer came up (ms): `init <n> app <n> renderer <quick|raster> rhi <0|1>`, and where quick was asked
    * for, `check <n> <how> window <n>` (everyui.h). */
  def eui_start_report(): String = taken(Lib.eui_start_report())
  /** The picture's natural size into `out(0)` and `out(1)`; 0 where it has one. */
  def eui_image_size(name: String, out: Array[Double]): Int = Frame { f =>
    val o = f.allocate(16L)
    val r = Lib.eui_image_size(f.str(name), o, o.asSlice(8L))
    out(0) = o.getAtIndex(JAVA_DOUBLE, 0L)
    out(1) = o.getAtIndex(JAVA_DOUBLE, 1L)
    r
  }
  def eui_image_cells(name: String, across: Int, down: Int, out: Array[Int]): Int = Frame { f =>
    val o = f.allocate(4L * out.length)
    val r = Lib.eui_image_cells(f.str(name), across, down, o)
    ints(o, out, out.length)
    r
  }
  /** The cache's size in kB, its entries into `entries(0)`. */
  def eui_image_cache(entries: Array[Int], budget: Double): Double = Frame { f =>
    val e = f.allocate(4L)
    val r = Lib.eui_image_cache(e, budget)
    entries(0) = e.get(JAVA_INT, 0L)
    r
  }
  /** A PNG of the node, its width and height into `size(0)` and `size(1)`; null where none was made. */
  def eui_snapshot(node: Long, scale: Double, size: Array[Int]): Array[Byte] = Frame { f =>
    val o = f.allocate(16L)
    val png = Lib.eui_snapshot(node, scale, o, o.asSlice(4L), o.asSlice(8L))
    if (png.address() == 0L) null
    else {
      ints(o, size, 2)
      copied(png, o.get(JAVA_LONG, 8L))
    }
  }
  /** A picture's bytes (or an SVG document) drawn `width` by `height` as a PNG; null where it does not draw. */
  def eui_picture(bytes: Array[Byte], width: Int, height: Int, fit: Int, fill: String): Array[Byte] = Frame { f =>
    val length = f.allocate(8L)
    val png = Lib.eui_picture(f.bytes(bytes, bytes.length), bytes.length.toLong, width, height, fit, f.str(fill), length)
    if (png.address() == 0L) null else copied(png, length.get(JAVA_LONG, 0L))
  }

  inline def eui_listen(node: Long, event: Int): Unit = Lib.eui_listen(node, event)
  inline def eui_focus(node: Long, on: Int): Unit = Lib.eui_focus(node, on)
  inline def eui_after(ms: Double, token: Long): Unit = Lib.eui_after(ms, token)
  inline def eui_next_frame(): Unit = Lib.eui_next_frame()

  def eui_clipboard_set(text: String, html: String): Int = Frame(f => Lib.eui_clipboard_set(f.str(text), f.str(html)))
  def eui_clipboard_get(): String = taken(Lib.eui_clipboard_get())
  def eui_open_url(url: String): Int = Frame(f => Lib.eui_open_url(f.str(url)))
  def eui_activation_token(token: String): Unit = Frame(f => Lib.eui_activation_token(f.str(token)))
  def eui_file_dialog(token: Long, mode: Int, title: String, name: String, filters: String): Int =
    Frame(f => Lib.eui_file_dialog(token, mode, f.str(title), f.str(name), f.str(filters)))
  def eui_file_dialog_close(token: Long): Unit = Lib.eui_file_dialog_close(token)
  def eui_keep_running(on: Int): Unit = Lib.eui_keep_running(on)
  /** The free area of the screen at x, y into `out(0..3)`. */
  def eui_screen_area(x: Int, y: Int, out: Array[Int]): Unit = Frame { f =>
    val o = f.allocate(16L)
    Lib.eui_screen_area(x, y, o)
    ints(o, out, 4)
  }
  def eui_popup(node: Long, x: Int, y: Int, width: Int, height: Int, on: Int): Unit =
    Lib.eui_popup(node, x, y, width, height, on)
  /** A picture's pixels (ARGB, row by row), its width and height into `size(0)` and `size(1)`; null where it does not
    * decode. */
  def eui_decode(bytes: Array[Byte], size: Array[Int]): Array[Int] = Frame { f =>
    val o = f.allocate(8L)
    val px = Lib.eui_decode(f.bytes(bytes, bytes.length), bytes.length.toLong, o, o.asSlice(4L))
    if (px.address() == 0L) null
    else {
      ints(o, size, 2)
      val out = px.reinterpret(4L * size(0) * size(1)).toArray(JAVA_INT)
      Lib.eui_free_bytes(px)
      out
    }
  }
  def eui_announce(words: String, assertive: Int): Unit = Frame(f => Lib.eui_announce(f.str(words), assertive))
  def eui_zone_offset(ms: Double): Double = Lib.eui_zone_offset(ms)
  def eui_zone_next(ms: Double): Double = Lib.eui_zone_next(ms)
  def eui_collate(a: String, b: String, language: String): Int =
    Frame(f => Lib.eui_collate(f.str(a), f.str(b), f.str(language)))
  def eui_media_tracks(node: Long): String = taken(Lib.eui_media_tracks(node))
  def eui_media_info(node: Long, field: Int): String = taken(Lib.eui_media_info(node, field))

  def eui_screenshot(path: String): Int = Frame(f => Lib.eui_screenshot(f.str(path)))
  def eui_test_screen(path: String): Int = Frame(f => Lib.eui_test_screen(f.str(path)))
  def eui_test_screen_pixel(x: Double, y: Double, out: Array[Double]): Int = Frame { f =>
    val o = f.allocate(8L * 3)
    val n = Lib.eui_test_screen_pixel(x, y, o)
    MemorySegment.copy(o, JAVA_DOUBLE, 0L, out, 0, 3)
    n
  }
  def eui_test_raster(path: String): Int = Frame(f => Lib.eui_test_raster(f.str(path)))
  def eui_test_font_weight(family: String, weight: Int, italic: Int): Int =
    Frame(f => Lib.eui_test_font_weight(f.str(family), weight, italic))
  def eui_test_css_weight(weights: String, weight: Int): Int = Frame(f => Lib.eui_test_css_weight(f.str(weights), weight))
  def eui_frames_record(on: Int): Unit = Lib.eui_frames_record(on)
  /** The frames recorded into `out` (four numbers each), how many numbers. */
  def eui_frames_read(out: Array[Double]): Int = Frame { f =>
    val o = f.allocate(8L * out.length)
    val n = Lib.eui_frames_read(o, out.length.toLong)
    MemorySegment.copy(o, JAVA_DOUBLE, 0L, out, 0, out.length)
    n.toInt
  }
  def eui_turns_record(on: Int): Unit = Lib.eui_turns_record(on)
  /** The turns recorded into `out` (two numbers each), how many turns there were; the recording emptied. */
  def eui_turns_read(out: Array[Double]): Int = Frame { f =>
    val o = f.allocate(8L * out.length)
    val n = Lib.eui_turns_read(o, out.length.toLong)
    MemorySegment.copy(o, JAVA_DOUBLE, 0L, out, 0, out.length)
    n.toInt
  }
  def eui_audit(on: Int): Unit = Lib.eui_audit(on)
  def eui_audit_report(): String = taken(Lib.eui_audit_report())
  inline def eui_calls(): Long = Lib.eui_calls()
  inline def eui_now(): Double = Lib.eui_now()
  def eui_instructions(): Double = Lib.eui_instructions()
  def eui_test_key(name: String, pressed: Int): Int = Frame(f => Lib.eui_test_key(f.str(name), pressed))
  def eui_test_chord(name: String, modifiers: Int): Int = Frame(f => Lib.eui_test_chord(f.str(name), modifiers))
  def eui_test_click(node: Long): Int = Lib.eui_test_click(node)
  def eui_test_type(node: Long, text: String): Int = Frame(f => Lib.eui_test_type(node, f.str(text)))
  def eui_test_press(node: Long, name: String): Int = Frame(f => Lib.eui_test_press(node, f.str(name)))
  def eui_test_keyin(name: String, modifiers: Int): Int = Frame(f => Lib.eui_test_keyin(f.str(name), modifiers))
  def eui_test_side(forward: Int, x: Double, y: Double): Int = Lib.eui_test_side(forward, x, y)
  def eui_test_area_bar(node: Long, pointer: Int, out: Array[Double]): Int = Frame { f =>
    val o = f.allocate(8L * out.length)
    val n = Lib.eui_test_area_bar(node, pointer, o)
    MemorySegment.copy(o, JAVA_DOUBLE, 0L, out, 0, out.length)
    n
  }
  def eui_caret_line(node: Long, show: Int, out: Array[Double]): Int = Frame { f =>
    val o = f.allocate(8L * out.length)
    val n = Lib.eui_caret_line(node, show, o)
    MemorySegment.copy(o, JAVA_DOUBLE, 0L, out, 0, out.length)
    n
  }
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
  def eui_test_window_type(text: String): Int = Frame(f => Lib.eui_test_window_type(f.str(text)))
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
    Frame(f => Lib.eui_test_window_key(f.str(name), modifiers, kind))
  /** An input method's `preedit` (none for null) and `commit` for the window's focus; `out`: whether it takes one, and
    * the caret's box in the window (x, y, width, height). */
  def eui_test_window_ime(preedit: String, commit: String, out: Array[Double]): Int = Frame { f =>
    val o = f.allocate(8L * out.length)
    val n = Lib.eui_test_window_ime(if (preedit == null) MemorySegment.NULL else f.str(preedit), f.str(commit), o)
    MemorySegment.copy(o, JAVA_DOUBLE, 0L, out, 0, out.length)
    n
  }
  def eui_test_window_touch(kind: Int, x: Double, y: Double): Int = Lib.eui_test_window_touch(kind, x, y)
  def eui_test_window_popup(out: Array[Double]): Int = Frame { f =>
    val o = f.allocate(8L * out.length)
    val n = Lib.eui_test_window_popup(o)
    MemorySegment.copy(o, JAVA_DOUBLE, 0L, out, 0, out.length)
    n
  }
  def eui_test_window_drop(kind: Int, x: Double, y: Double, paths: String): Int =
    Frame(f => Lib.eui_test_window_drop(kind, x, y, f.str(paths)))
  def eui_test_window_away(away: Int): Int = Lib.eui_test_window_away(away)
  def eui_test_window_cursor(): Int = Lib.eui_test_window_cursor()
  def eui_test_tooltip(): String = taken(Lib.eui_test_tooltip())
  def eui_plain_tips(held: Int): Unit = Lib.eui_plain_tips(held)
  /** The node with the keyboard's focus, and in `active(0)` 1 where the window has the system's focus. */
  def eui_test_window_focus(active: Array[Int]): Long = Frame { f =>
    val a = f.allocate(4L)
    val id = Lib.eui_test_window_focus(a)
    active(0) = a.get(JAVA_INT, 0L)
    id
  }
  /** The window's native id while shown (0 where not), and in `lost(0)` how many times its native surface was let go. */
  def eui_test_window(lost: Array[Int]): Long = Frame { f =>
    val l = f.allocate(4L)
    val id = Lib.eui_test_window(l)
    lost(0) = l.get(JAVA_INT, 0L)
    id
  }
  def eui_test_swap_interval(): Int = Lib.eui_test_swap_interval()
  def eui_test_pixmap_cache(): Int = Lib.eui_test_pixmap_cache()
  def eui_test_exit(code: Int): Unit = Lib.eui_test_exit(code)
  def eui_test_display_lost(): Unit = Lib.eui_test_display_lost()
  def eui_test_pump(ms: Double): Unit = Lib.eui_test_pump(ms)
  def eui_test_target(win: Long): Unit = Lib.eui_test_target(win)
}

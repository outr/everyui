package everyui.qt

import everyui.render.Platform

/** The app driven through the Qt layer's own hooks (`--walk=`), for a headless check: keys and words go to the app's
  * window alone, never to the system's input. Steps, `;` between them, each after the last has run and the app's
  * frames have settled:
  *
  * {{{
  *   wait:1.5      wait that many seconds, on the clock (the app's own delays are)
  *   key:Tab       a key pressed and released, by the web's name (Enter, ArrowDown, Escape, " ")
  *   type:words    words typed into the field that has the focus, as its own key events
  *   point:x:y     a press of the primary button at the window's point `x`, `y` and its release (a click)
  *   drag:x:y:x2:y2  the primary button pressed at `x`, `y`, moved held to `x2`, `y2` in steps, and let go there
  *                 (`:8` after, Shift held: the selection carried on); dclick:x:y a double click there, tclick:x:y a third
  *   chord:c:1     a key pressed and released with modifiers held (1 Control, 2 Meta, 4 Alt, 8 Shift): Ctrl+C
  *   selected      the words selected with the pointer logged, and what is on the clipboard
  *   shot:a.png    the window saved as a PNG
  *   screen:a.png  what the screen shows of the window saved, as its repaints left it (shot draws it all again)
  *   wheel:40:300  a touchpad's scroll of 40 px at the window's middle (or at `:x:y` after), once a frame, 300 times
  *   frames:on     the frames recorded from here; frames:log logs their intervals and the app's work in them
  *   beat:on       a heartbeat every 16 ms from here (beat:off stops it); beat logs how late its beats came
  *   tree          every component's place and size logged
  *   memory        the process's RSS and PSS logged (/proc/self/smaps_rollup), and its CPU time so far
  *   turns         the drawing thread's turns since the last logged (with `--measure=1`, from the loop's start): the
  *                 longest, the three longest and when each began after the first paint, how many took 50 ms or more
  *   pictures      what of the pictures shown was decoded by the layer's threads and what on the drawing thread, and
  *                 the nodes given one decoded off it, and the first handed over, in order (`off <n> there <n> shown <n> order
  *                 <names>`)
  *   audit         the layer's count since the last (eui_audit_report's first line) logged: under the quick renderer, what
  *                 it drew and made, and the textures and layers it holds
  *   log:words     a line in the log, to find the place by
  *   pace:0.02     how long each step after this one is given before the next, in place of 0.25 s (a `wait`'s own is its
  *                 own): for steps that are each followed by an `until` of what they do
  *   until:words   wait until the app has logged a line with `words` in it since the walk began (`:seconds` after,
  *                 60 by default, of waiting the program did, not of the clock: `waited`; past them the walk goes on,
  *                 the wait logged as run out; `shows`, `await` and `settle` count theirs so too, and each
  *                 spell only as much as the app and the processes it started were given of the CPU they asked for:
  *                 `Progress`, so a machine starved of it does not run a wait out on work never done)
  *   settle:words:q  wait until the app has logged a line with `words` in it since the step before this one began (the
  *                 notch, the key that moves it), and then none more for `q` seconds (1 by default): a reading the app
  *                 logs as it changes, taken once it has stopped changing (60 s at most, then logged as run out)
  *   shows:x:y:rrggbb  wait until the screen shows the colour `rrggbb` at the window's point `x`, `y`, within 24 of each
  *                 channel (`:tolerance` after it, then `:seconds`, 60 by default; past them the walk goes on, logged as
  *                 run out): a page or a document drawn by an engine of its own, which tells nothing as it draws
  *   await:file    wait until `file` exists (`:seconds` after, 60 by default), as `until` waits for a line: a check's
  *                 own pace, which makes it once it has read what it wanted of the app as it stands
  *   click:x:y     a press and release at the window's point handed to the window as the system hands a mouse's: Qt
  *                 finds what is on top there, an overlay or an embed's web view (`point` goes to the layer alone);
  *                 a popup of the app's over the point (a web page's dropdown, a window of its own) has it, logged
  *   wheelat:x:y:dy  a wheel's turn of `dy` pixels handed to the window at its point `x`, `y`, as `click` hands a press
  *   typein:words  words typed, handed to the window, which gives them to what has the focus (an embed's web view too)
  *   keyin:name:m  the key `name` pressed and released with modifiers `m` (1 Ctrl, 2 Meta, 4 Alt, 8 Shift) as the keyboard
  *                 sends it to what has the focus, heard by the layer first (an embed's web view's too)
  *   side:b:x:y    a mouse's back (`b` 0) or forward (1) button pressed and released at the root's point
  *   A person's input handed to the window on the screen as the system hands it (raster's, or the quick renderer's,
  *   which hands it on to raster's widgets), so it drives either renderer as a person would:
  *   activate      the window brought to the front and given the system's focus (a display with no window manager
  *                 focuses none by itself)
  *   wclick:x:y:b:m  the pointer moved to the window's point, and button `b` (1 primary, 2 secondary, 3 middle, 4 back,
  *                 5 forward; 1 if none) pressed and released there with modifiers `m`; wdclick:x:y a double click,
  *                 wtclick:x:y a third after it
  *   wdrag:x:y:x2:y2:m  the primary button pressed, moved held in steps, released (`m` 16: a finger's, as Qt makes it)
  *   hover:x:y     the pointer moved to the window's point (come into the window first, where it was not); leave: gone
  *   wkey:name:m   a key pressed and released (Tab, Enter, Escape, ArrowLeft, Home, ContextMenu, a character, F2...);
  *                 wkey:name:m:k pressed alone (`k` 1) or released alone (0): Shift, Control, Alt, Meta on their own too
  *   notchat:x:y:n:px:m  a mouse wheel's `n` notches (`px` the compositor's pixels for them, as Wayland gives; 0 as X11);
  *                 notchacross:x:y:n:px:m a sideways wheel's (buttons 6 and 7, right for more than 0); pan:x:y:dx:dy a
  *                 touchpad's turn of its own pixels across and down
  *   turnat:x:y:a:px:how  a turn down of angle `a` (eighths of a degree: 120 a notch, 15 a high-resolution wheel's eighth)
  *                 and `px` pixels beside it; `how` 1 in a phase, 2 from the system, 4 from a touchpad device, 8 as
  *                 Wayland hands every turn (the seat's one device, named a touchpad)
  *   spin:x:y:a:ms:n  a high-resolution wheel spun, as Wayland hands it: `n` turns of angle `a` (15 an eighth of a notch,
  *                 down for more than 0), one every `ms` milliseconds however long the frames take
  *   touch:x:y:x2:y2  a finger put down, moved in steps to `x2`, `y2` (a tap where none), lifted
  *   ime:pre:commit  an input method's preedit and commit for the focus, then `ime <takes> <x> <y> <w> <h>` logged: the
  *                 caret's box where its candidates go; imeoff  the composition ended with nothing committed
  *   drop:x:y:paths  files (their paths, `,` between them) dragged over the window's point and dropped there
  *   hold:x:y:paths  files dragged over the window's point and held there (`drag <taken>` logged: whether what is under
  *                 the point takes them); holdto:x:y moved on to another point, held; letgo the files taken away again;
  *                 dropheld:x:y dropped where they are held
  *   away          another window put in front with the system's focus, as Alt+Tab to another app; back: the app's again
  *   output:n:s:m  the window named n (`Window.name`) taken to the screen s as a person takes it: full screen on it, then
  *                 maximised (m 1) or not (QtWindowRestoreSpec, on a compositor with no other way)
  *   minimise      the window minimised, as its title bar's button does; close: closed as its close button closes it
  *   cursor        the cursor the window shows logged (`cursor <shape>`); focus: `focus <node> <active>` logged; popup:
  *                 `popup <open> <x> <y> <entries>`, a menu open over the window (a field's context menu)
  *   tip           the tips showing logged (`tip native=<words> rich=<words>`): the platform's own plain tip's words, and
  *                 the tooltip of the component whose tip EveryUI draws
  *   handle        the window as another program is told of it logged (`handle <x11:id or wayland:handle>`,
  *                 `eui_window_handle`), nothing after it where there is none
  *   renderer      the layer's own line logged (`renderer <line>`), which names the renderer drawing after Qt's
  *                 version: `Quick (OpenGL)`, `Widgets (raster)`
  *   pick          the file chooser opened for a file (the desktop portal's where there is one), what it gives logged
  *   window        the window's native id and how many times its native surface has been let go, logged
  *   quit          the app ends
  *   exit:3        Qt's loop ended with that code, as Qt ends it where its platform fails (QApplication::exit)
  *   lose          Qt's X connection lost under Xlib on a thread of its own: the process ends (everyui_display.cpp)
  * }}} */
object QtWalk {
  /** The frames recorded: their intervals' median and 99th percentile, how many ran over 25 ms, the app's work in
    * each (its median and 95th percentile), and each one's length from its start to its painting done (its median,
    * 99th percentile and longest, and how many took 50 ms or more: a collection that stops the program inside a frame
    * is in its length), in milliseconds. */
  def frames(): String = {
    val cap = 4 * 4096
    val out = new Array[Double](cap)
    val n = math.min(Abi.eui_frames_read(out), cap / 4)
    val starts = (0 until n).map(i => out(i * 4))
    val work = (0 until n).map(i => out(i * 4 + 1)).sorted
    val lengths = (0 until n).map(i => out(i * 4 + 3) - out(i * 4)).sorted
    val gaps = starts.sliding(2).collect { case Seq(a, b) => b - a }.toVector.sorted
    "frames " + n + " interval median " + at(gaps, 0.5) + " p99 " + at(gaps, 0.99) + " over25 " + gaps.count(_ > 25.0) +
      " work median " + at(work, 0.5) + " p95 " + at(work, 0.95) + " length median " + at(lengths, 0.5) +
      " p99 " + at(lengths, 0.99) + " max " + at(lengths, 1.0) + " over50 " + lengths.count(_ >= 50.0)
  }

  /** The thread that draws kept busy from here, as an app's own long work keeps it (`--busy=<ms>` of a check's launcher):
    * a task holding it `ms` milliseconds (asleep: no load on the machine), then a turn of its loop for what else waits,
    * then the next, until the program ends. */
  def busy(ms: Long): Unit = Platform.after(0.0, () => {
    Thread.sleep(ms)
    busy(ms)
  })

  // the heartbeat running (`beat:on`), a new one replacing it, and how late each beat came
  private var beating = 0
  private val late = scala.collection.mutable.ArrayBuffer.empty[Double]

  private def beatFrom(of: Int, asked: Double): Unit = Platform.after(0.016, () => if (of == beating) {
    val now = Platform.ticks()
    late += math.max(0.0, now - asked - 16.0)
    beatFrom(of, now)
  })

  /** The heartbeat's beats since the last said: a call on the thread that draws asked for every 16 ms, and how late
    * each came (its median, 99th percentile and longest, and how many were 50 ms or more late), in milliseconds. What
    * holds the thread holds it: a long handler or paint, or a collection that stops the program, which a window with no
    * frames of its own (a demo driving its views directly) shows nowhere else. */
  def beats(): String = {
    val v = late.toVector.sorted
    late.clear()
    "beats " + v.size + " late median " + at(v, 0.5) + " p99 " + at(v, 0.99) + " max " + at(v, 1.0) + " over50 " +
      v.count(_ >= 50.0)
  }

  /** When the first window was first drawn, on the layer's clock (`eui_now`), where `--measure=1` heard it. */
  private[qt] var paintedAt: Double = 0.0

  /** The drawing thread's turns since the last said (`--measure=1` records them from the loop's start): how many, the
    * longest, the three longest each with when it began (ms after the first paint), how many took 50 ms or more and
    * their time together (`busy`), and the longest begun before the first paint (`before`: the turn that drew it among them)
    * and after it (`after`), in milliseconds. */
  def turns(): String = {
    val cap = 100000
    val out = new Array[Double](cap * 2)
    val n = math.min(Abi.eui_turns_read(out), cap)
    val all = (0 until n).map(i => (out(i * 2), out(i * 2 + 1)))
    val top = all.sortBy(t => -t._2).take(3)
    def ms(v: Double): String = (math.round(v * 10.0) / 10.0).toString
    "turns " + n + " longest " + top.headOption.map(t => ms(t._2)).getOrElse("0") + " top " +
      top.map(t => ms(t._2) + "@" + math.round(t._1 - paintedAt).toString).mkString(",") + " over50 " +
      all.count(_._2 >= 50.0) + " busy " + math.round(all.map(_._2).sum).toString + " before " +
      ms(all.filter(_._1 < paintedAt).map(_._2).maxOption.getOrElse(0.0)) + " after " +
      ms(all.filter(_._1 >= paintedAt).map(_._2).maxOption.getOrElse(0.0))
  }

  private def at(v: Seq[Double], q: Double): String =
    if (v.isEmpty) "-" else "%.2f".format(v(math.min(v.size - 1, (q * v.size).toInt)))

  /** The process's RSS and PSS (kB), what of it is its own and written (private dirty, kB: its heaps, the GPU
    * driver's, not the libraries' pages it shares) and its CPU time so far (ms) and page faults that read from disk, from /proc. */
  def memory(): String = {
    def read(p: String) = try new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(p)), "UTF-8")
      catch { case _: Throwable => "" }
    def kb(name: String) = read("/proc/self/smaps_rollup").linesIterator.find(_.startsWith(name + ":"))
      .flatMap(_.split("\\s+").lift(1)).getOrElse("?")
    val stat = read("/proc/self/stat").split(')').last.trim.split(" ")
    val ticks = stat.lift(11).flatMap(_.toLongOption).getOrElse(0L) + stat.lift(12).flatMap(_.toLongOption).getOrElse(0L)
    val entries = new Array[Int](1)
    val cached = Abi.eui_image_cache(entries, 0.0)
    "rss " + kb("Rss") + " kB pss " + kb("Pss") + " kB cpu " + (ticks * 10L) + " ms faults " + stat.lift(9).getOrElse("?") + " nodes " + Abi.eui_get_f64(0L, Ids.Live).toInt +
      " pictures " + entries(0) + " " + cached.toLong + " kB dirty " + kb("Private_Dirty") + " kB"
  }

  /** Each component's place and size, logged as a tree (`[tree]` lines), for comparing a screen across backends. */
  def tree(c: everyui.component.Component, indent: String): Unit = {
    Platform.log("[tree] " + indent + c.kind + " x=" + c.position.left() + " y=" + c.position.top() + " w=" +
      c.size.width() + " h=" + c.size.height())
    c.childComponents.foreach(k => tree(k, indent + "  "))
  }

  /** A wait's bound, `seconds` of waiting, for a look made every `pause` seconds: asked at each look, whether it has run
    * out. A look counts for no more than its pause and a quarter of a second, so a spell in which the program did not
    * run at all (the machine giving its time to others, its pages read back from swap) is not waiting: timed by the
    * clock alone, a stall of the whole program ran the bound out and left one look, made the moment it woke, before
    * what it waited for (Qt WebEngine's own processes, a server) had run again (as FxSpec's `waiting` on the desktop).
    * And a spell counts as much of it as the program and the processes it started (Qt WebEngine's) were given of the
    * CPU they asked for (`Progress`): on a machine starved of it (load at three times its cores) a call's audio thread
    * had barely run as 30 s of the clock went by, and `until:preview level heard:30` ran out. */
  private[qt] def waited(seconds: Double, pause: Double): () => Boolean = {
    val progress = Progress.own(pause)
    () => progress.over(seconds)
  }

  // what the app has logged since the walk began, for `until`: added to on whichever thread logs, and read on the
  // drawing one, whole as it is then
  @volatile private var logged: Vector[String] = Vector.empty
  private def keep(line: String): Unit = synchronized { logged = logged :+ line }
  // where in it the step before this one began, and this one, for `settle`
  private var before = 0
  private var begun = 0

  // how long a step is given before the next, where it says nothing of its own (`pace`)
  private var pace = 0.25

  // whether the walk's pointer is in the window (`hover` brings it in, `leave` takes it out)
  private var inside = false

  // the pointer moved to the window's point, as a mouse comes to what it clicks (into the window first, where it was
  // not)
  private def moveTo(x: Double, y: Double): Unit = {
    if (!inside) Abi.eui_test_window_pointer(5, x, y, 0, 0)
    inside = true
    Abi.eui_test_window_pointer(2, x, y, 0, 0)
  }

  // `f` now, or where it may open a context menu (whose own loop runs until the menu closes), once this step is done
  private def menuSafe(menu: Boolean)(f: => Unit): Unit = if (menu) Platform.after(0.0, () => f) else f

  def start(steps: String): Unit = {
    Platform.heard = keep
    val list = steps.split(';').toList.map(_.trim).filter(_.nonEmpty)
    // the first once the window is drawn, and once only (a window opened later is drawn first too)
    var begun = false
    def begin(): Unit = if (!begun) {
      begun = true
      next(list)
    }
    if (Host.firstPaint >= 0.0) begin() else Host.onWindow(Ids.FirstPaint, (_, _, _) => Platform.after(0.5, () => begin()))
  }

  private def next(steps: List[String]): Unit = steps match {
    case Nil => ()
    case step :: rest =>
      before = begun
      begun = logged.size
      val colon = step.indexOf(':')
      val (verb, what) = if (colon < 0) (step, "") else (step.substring(0, colon), step.substring(colon + 1))
      var pause = pace
      verb match {
        // (on the clock: time let pass, as the app measures its own delays (a tip's, a double click's), so a step after
        // it sees what that time does; a wait for something to happen is `until`, `shows`, `await` or `settle`)
        case "wait" => pause = what.toDoubleOption.getOrElse(1.0)
        case "pace" => pace = what.toDoubleOption.getOrElse(0.25)
        case "key" =>
          Abi.eui_test_key(what, 1)
          Abi.eui_test_key(what, 0)
        case "type" => Abi.eui_test_type(0L, what)
        case "chord" =>
          val parts = what.split(':')
          Abi.eui_test_chord(parts(0), parts.lift(1).flatMap(_.toIntOption).getOrElse(0))
        case "drag" =>
          val at = what.split(':').map(_.toDouble)
          val held = if (at.length > 4) at(4).toInt else 0
          Abi.eui_test_mouse(1, at(0), at(1), held)
          (1 to 8).foreach(i => Abi.eui_test_mouse(2, at(0) + (at(2) - at(0)) * i / 8.0, at(1) + (at(3) - at(1)) * i / 8.0, held))
          Abi.eui_test_mouse(3, at(2), at(3), held)
        case "dclick" | "tclick" =>
          val at = what.split(':').map(_.toDouble)
          Abi.eui_test_mouse(1, at(0), at(1), 0)
          Abi.eui_test_mouse(3, at(0), at(1), 0)
          Abi.eui_test_mouse(4, at(0), at(1), 0)
          Abi.eui_test_mouse(3, at(0), at(1), 0)
          if (verb == "tclick") {
            Abi.eui_test_mouse(1, at(0), at(1), 0)
            Abi.eui_test_mouse(3, at(0), at(1), 0)
          }
        case "selected" =>
          Platform.log("[walk] selected: " + Platform.selectedText().replace("\n", "\\n"))
          everyui.render.ClipboardAccess.read(c => Platform.log("[walk] clipboard: " + c.getOrElse("").replace("\n", "\\n")))
        case "point" =>
          val at = what.split(':').map(_.toDouble)
          Abi.eui_test_point(at(0), at(1))
        case "shot" =>
          val saved = Abi.eui_screenshot(what)
          Platform.log("[walk] " + (if (saved == 0) "shot " + what else "shot failed: " + what))
        case "screen" =>
          val saved = Abi.eui_test_screen(what)
          Platform.log("[walk] " + (if (saved == 0) "screen " + what else "screen failed: " + what))
        case "log" => Platform.log("[walk] " + what)
        case "until" =>
          val parts = what.split(':')
          val seconds = if (parts.length > 1) parts.last.toDoubleOption.getOrElse(60.0) else 60.0
          val words = if (parts.length > 1 && parts.last.toDoubleOption.nonEmpty) parts.init.mkString(":") else what
          val over = waited(seconds, 0.05)
          def look(): Unit =
            if (logged.exists(_.contains(words))) {
              Platform.log("[walk] " + step)
              next(rest)
            } else if (over()) {
              Platform.log("[walk] until ran out: " + words)
              next(rest)
            } else Platform.after(0.05, () => look())
          look()
          return
        case "settle" =>
          val parts = what.split(':')
          val quiet = if (parts.length > 1) parts.last.toDoubleOption.getOrElse(1.0) else 1.0
          val words = if (parts.length > 1 && parts.last.toDoubleOption.nonEmpty) parts.init.mkString(":") else what
          val from = before
          val over = waited(60.0, 0.05)
          var heard = 0
          var still = waited(quiet, 0.05)
          def look(): Unit = {
            val now = logged.iterator.drop(from).count(_.contains(words))
            if (now != heard) {
              heard = now
              still = waited(quiet, 0.05)
            }
            if (heard > 0 && still()) {
              Platform.log("[walk] " + step)
              next(rest)
            } else if (over()) {
              Platform.log("[walk] settle ran out: " + words)
              next(rest)
            } else Platform.after(0.05, () => look())
          }
          look()
          return
        case "shows" =>
          val parts = what.split(':')
          val (x, y) = (parts(0).toDouble, parts(1).toDouble)
          val want = Integer.parseInt(parts(2), 16)
          val tolerance = if (parts.length > 3) parts(3).toInt else 24
          val seconds = if (parts.length > 4) parts(4).toDouble else 60.0
          val over = waited(seconds, 0.25)
          val rgb = new Array[Double](3)
          def near: Boolean = Abi.eui_test_screen_pixel(x, y, rgb) == 0 &&
            List(16, 8, 0).zip(rgb).forall { case (s, c) => math.abs(((want >> s) & 0xff) - c.toInt) <= tolerance }
          def look(): Unit =
            if (near) {
              Platform.log("[walk] " + step)
              next(rest)
            } else if (over()) {
              Platform.log("[walk] shows ran out: " + what + " (" + rgb.map(_.toInt).mkString(" ") + ")")
              next(rest)
            } else Platform.after(0.25, () => look())
          look()
          return
        case "await" =>
          // (a check's own pace: it makes the file once it has read what it wanted of the app as it is now)
          val parts = what.split(':')
          val seconds = if (parts.length > 1) parts.last.toDoubleOption.getOrElse(60.0) else 60.0
          val file = new java.io.File(if (parts.length > 1 && parts.last.toDoubleOption.nonEmpty) parts.init.mkString(":") else what)
          val over = waited(seconds, 0.05)
          def look(): Unit =
            if (file.exists) {
              Platform.log("[walk] " + step)
              next(rest)
            } else if (over()) {
              Platform.log("[walk] await ran out: " + file.getPath)
              next(rest)
            } else Platform.after(0.05, () => look())
          look()
          return
        case "click" =>
          val at = what.split(':').map(_.toDouble)
          // (2: a popup of the app's over the point took it, a web page's dropdown)
          if (Abi.eui_test_window_mouse(1, at(0), at(1)) == 2) Platform.log("[walk] click on a popup")
          Abi.eui_test_window_mouse(3, at(0), at(1))
        case "wheelat" =>
          val n = what.split(':').map(_.toDouble)
          Abi.eui_test_window_wheel(n(0), n(1), n(2))
        case "typein" => Abi.eui_test_window_type(what)
        case "keyin" =>
          val parts = what.split(':')
          Abi.eui_test_keyin(parts(0), parts.lift(1).flatMap(_.toIntOption).getOrElse(0))
        case "side" =>
          val n = what.split(':').map(_.toDouble)
          Abi.eui_test_side(n(0).toInt, n(1), n(2))
        case "activate" => Abi.eui_window(0L, 0, 0, 2)
        case "wclick" =>
          val n = what.split(':').map(_.toDouble)
          val (b, m) = (if (n.length > 2) n(2).toInt else 1, if (n.length > 3) n(3).toInt else 0)
          // (the secondary button's press opens a context menu whose loop runs until it closes: handed on once this step
          // is done, so the walk goes on in that loop, and can close it)
          moveTo(n(0), n(1))
          menuSafe(b == 2) {
            Abi.eui_test_window_pointer(1, n(0), n(1), b, m)
            Abi.eui_test_window_pointer(3, n(0), n(1), b, m)
          }
        case "wdclick" | "wtclick" =>
          val n = what.split(':').map(_.toDouble)
          moveTo(n(0), n(1))
          Abi.eui_test_window_pointer(1, n(0), n(1), 1, 0)
          Abi.eui_test_window_pointer(3, n(0), n(1), 1, 0)
          Abi.eui_test_window_pointer(4, n(0), n(1), 1, 0)
          Abi.eui_test_window_pointer(3, n(0), n(1), 1, 0)
          if (verb == "wtclick") {
            Abi.eui_test_window_pointer(1, n(0), n(1), 1, 0)
            Abi.eui_test_window_pointer(3, n(0), n(1), 1, 0)
          }
        case "wdrag" =>
          val n = what.split(':').map(_.toDouble)
          val m = if (n.length > 4) n(4).toInt else 0
          if ((m & 16) == 0) moveTo(n(0), n(1))
          Abi.eui_test_window_pointer(1, n(0), n(1), 1, m)
          (1 to 8).foreach(i => Abi.eui_test_window_pointer(2, n(0) + (n(2) - n(0)) * i / 8.0, n(1) + (n(3) - n(1)) * i / 8.0, 0, m))
          Abi.eui_test_window_pointer(3, n(2), n(3), 1, m)
        case "hover" =>
          val n = what.split(':').map(_.toDouble)
          moveTo(n(0), n(1))
        case "leave" =>
          inside = false
          Abi.eui_test_window_pointer(6, 0.0, 0.0, 0, 0)
        case "wkey" =>
          val parts = what.split(':')
          menuSafe(parts(0) == "ContextMenu") {
            Abi.eui_test_window_key(parts(0), parts.lift(1).flatMap(_.toIntOption).getOrElse(0),
              parts.lift(2).flatMap(_.toIntOption).getOrElse(2))
          }
        case "notchat" =>
          val n = what.split(':').map(_.toDouble)
          Abi.eui_test_window_notch(n(0), n(1), n(2), n.lift(3).getOrElse(0.0), n.lift(4).map(_.toInt).getOrElse(0))
        case "notchacross" =>
          val n = what.split(':').map(_.toDouble)
          Abi.eui_test_window_notch_across(n(0), n(1), n(2), n.lift(3).getOrElse(0.0), n.lift(4).map(_.toInt).getOrElse(0))
        case "turnat" =>
          val n = what.split(':').map(_.toDouble)
          Abi.eui_test_window_turn(n(0), n(1), n(2), n.lift(3).getOrElse(0.0), n.lift(4).map(_.toInt).getOrElse(0))
        case "spin" =>
          val n = what.split(':').map(_.toDouble)
          val began = Platform.ticks()
          // (each timed from the first, those a long frame held back told together after it, as a hand goes on turning)
          def turn(sent: Int): Unit = {
            var k = sent
            while (k < n(4).toInt && began + k * n(3) <= Platform.ticks()) {
              Abi.eui_test_window_turn(n(0), n(1), n(2), 0.0, 8)
              k += 1
            }
            if (k < n(4).toInt)
              Platform.after(math.max(0.0, (began + k * n(3) - Platform.ticks()) / 1000.0), () => turn(k))
          }
          turn(0)
          pause = n(3) * n(4) / 1000.0 + 1.5
        case "pan" =>
          val n = what.split(':').map(_.toDouble)
          Abi.eui_test_window_pan(n(0), n(1), n(2), n(3))
        case "touch" =>
          val n = what.split(':').map(_.toDouble)
          val (x2, y2) = if (n.length >= 4) (n(2), n(3)) else (n(0), n(1))
          Abi.eui_test_window_touch(1, n(0), n(1))
          if (n.length >= 4) (1 to 8).foreach(i => Abi.eui_test_window_touch(2, n(0) + (x2 - n(0)) * i / 8.0, n(1) + (y2 - n(1)) * i / 8.0))
          Abi.eui_test_window_touch(3, x2, y2)
        case "ime" =>
          val colon = what.indexOf(':')
          val (pre, commit) = if (colon < 0) (what, "") else (what.substring(0, colon), what.substring(colon + 1))
          val out = new Array[Double](5)
          Abi.eui_test_window_ime(if (pre.isEmpty) null else pre, commit, out)
          Platform.log("[walk] ime " + out.map(d => math.round(d).toString).mkString(" "))
        case "imeoff" => Abi.eui_test_window_ime("", "", new Array[Double](5))
        case "drop" =>
          val parts = what.split(':')
          val (x, y, paths) = (parts(0).toDouble, parts(1).toDouble, parts.drop(2).mkString(":").replace(",", "\n"))
          Abi.eui_test_window_drop(1, x, y, paths)
          Abi.eui_test_window_drop(2, x, y, paths)
          Abi.eui_test_window_drop(4, x, y, paths)
        case "hold" =>
          val parts = what.split(':')
          val (x, y, paths) = (parts(0).toDouble, parts(1).toDouble, parts.drop(2).mkString(":").replace(",", "\n"))
          Abi.eui_test_window_drop(1, x, y, paths)
          Platform.log("[walk] drag " + Abi.eui_test_window_drop(2, x, y, paths).toString)
        case "holdto" =>
          val n = what.split(':').map(_.toDouble)
          Platform.log("[walk] drag " + Abi.eui_test_window_drop(2, n(0), n(1), "").toString)
        case "letgo" => Abi.eui_test_window_drop(3, 0.0, 0.0, "")
        case "dropheld" =>
          val n = what.split(':').map(_.toDouble)
          Platform.log("[walk] drag " + Abi.eui_test_window_drop(4, n(0), n(1), "").toString)
        case "away" => Abi.eui_test_window_away(1)
        case "back" => Abi.eui_test_window_away(0)
        case "minimise" => Abi.eui_window(0L, 0, 0, 5)
        case "close" => Abi.eui_window(0L, 0, 0, 4)
        case "cursor" => Platform.log("[walk] cursor " + Abi.eui_test_window_cursor().toString)
        // the tips showing: the platform's own plain one (its words), and the one EveryUI draws (its component's tooltip)
        case "tip" =>
          val rich = everyui.Window.all.flatMap(w => w.within(everyui.tooltip.Tooltip.shownFor)).map(_.tooltip())
          Platform.log("[walk] tip native=" + Abi.eui_test_tooltip().replace('\n', ' ') + " rich=" + rich.mkString(","))
        // the layer's own line, which names the renderer drawing (QtRendererSpec: quick, the default, or raster)
        case "renderer" => Platform.log("[walk] renderer " + Abi.eui_get_str(0L, Ids.Info))
        case "popup" =>
          val out = new Array[Double](3)
          val open = Abi.eui_test_window_popup(out)
          Platform.log("[walk] popup " + open.toString + " " + out.map(d => math.round(d).toString).mkString(" "))
        case "focus" =>
          val active = new Array[Int](1)
          val id = Abi.eui_test_window_focus(active)
          Platform.log("[walk] focus " + id.toString + " " + active(0).toString)
        case "pick" =>
          everyui.render.FileAccess.pick(Nil, multiple = false, files =>
            Platform.log("[walk] picked " + files.map(_.name).mkString(",")))
        case "handle" => Platform.log("[walk] handle " + Abi.eui_window_handle(QtWindow.current.root))
        case "window" =>
          val lost = new Array[Int](1)
          val id = Abi.eui_test_window(lost)
          Platform.log("[walk] window " + id.toString + " lost " + lost(0).toString)
        case "wheel" =>
          val n = what.split(':').map(_.toDouble)
          val (dy, times) = (n(0), n(1))
          val (x, y) = if (n.length >= 4) (n(2), n(3)) else (Host.width / 2.0, Host.height / 2.0)
          def step(left: Int): Unit = if (left > 0) {
            Abi.eui_test_wheel(x, y, 0.0, dy)
            Host.nextFrame(() => step(left - 1))
          }
          step(times.toInt)
          pause = times / 60.0 + 0.5
        case "frames" if what == "on" => Abi.eui_frames_record(1)
        case "beat" if what == "on" =>
          beating += 1
          late.clear()
          beatFrom(beating, Platform.ticks())
        case "beat" if what == "off" => beating += 1
        case "beat" => Platform.log("[measure] " + QtWalk.beats())
        case "frames" => Platform.log("[measure] " + QtWalk.frames())
        case "turns" => Platform.log("[measure] " + QtWalk.turns())
        case "pictures" => Platform.log("[measure] pictures " + Abi.eui_image_report())
        case "budget" => Abi.eui_image_cache(new Array[Int](1), what.toDouble * 1024.0)
        case "tree" => QtWalk.tree(everyui.ui, "")
        case "memory" => Platform.log("[measure] " + QtWalk.memory())
        case "audit" => Platform.log("[measure] " + Abi.eui_audit_report().split('\n').head)
        case "quit" => Platform.quit()
        case "exit" => Abi.eui_test_exit(what.toInt)
        case "lose" => Abi.eui_test_display_lost()
        case other => Platform.log("[walk] no such step: " + other)
      }
      Platform.log("[walk] " + step)
      if (verb != "quit" && verb != "exit") Platform.after(pause, () => next(rest))
  }
}

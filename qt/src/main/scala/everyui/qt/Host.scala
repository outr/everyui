package everyui.qt

import everyui.Window

import scala.collection.mutable

/** The program's side of the boundary: the launch's arguments, and every handler the render library's events go to.
  * The one callback the layer is given (`Abi`'s) comes here, which finds the handler by node and event. All of it
  * runs on the thread that draws, but for `after`, which any thread may call (a reply from the network). */
object Host {
  var app: String = "EveryUI"
  /** The window acting's size, in its pixels (`QtWindow`). */
  def width: Double = QtWindow.current.width
  def height: Double = QtWindow.current.height
  var assets: String = "assets"
  var screenshot: String = ""
  var freeze: Double = -1.0
  var args: Map[String, String] = Map.empty
  /** The window acting's root, the layer's name for it. */
  def root: Long = QtWindow.current.root
  /** The thread that draws: the one that called `eui_init`. */
  var drawing: Thread = null
  val started: Double = Abi.eui_now()

  // the event being reported
  var button: Int = 0
  var pointerSerial: Long = -1L
  var modifierBits: Int = 0
  /** What Option makes of the key being reported, on a Mac (`Platform.optionKey`). */
  var option: everyui.event.OptionKey = everyui.event.OptionKey.none
  /** The node of the embed the key being reported is in, 0 for none. */
  var keyNode: Long = 0L
  /** When the window acting first painted, -1 until it has. */
  def firstPaint: Double = QtWindow.current.firstPaint
  /** Whether the wheel event being reported came from a touchpad, in pixels, rather than a wheel's notches. */
  var precise: Boolean = false

  private val pointers = mutable.LongMap.empty[mutable.Map[Int, List[(Double, Double) => Unit]]]
  private val heard = mutable.LongMap.empty[mutable.Map[Int, List[String => Unit]]]
  private val selections = mutable.LongMap.empty[List[(Int, Int) => Unit]]
  private var keys: List[(String, Boolean) => Boolean] = Nil
  private val pastes = mutable.LongMap.empty[String => Boolean]
  private val pastedFiles = mutable.LongMap.empty[List[String] => Boolean]
  private val windowHeard = mutable.Map.empty[Int, List[(Double, Double, String) => Unit]]
  // a timer's handler by its token: any thread may add one, so they are locked
  private val timers = mutable.LongMap.empty[() => Unit]
  private var nextToken = 1L
  private var frameWanted: Vector[() => Unit] = Vector.empty

  def setStr(node: Long, prop: Int, s: String): Unit = Abi.eui_set_str(node, prop, s)
  def getStr(node: Long, prop: Int): String = Abi.eui_get_str(node, prop)

  private val measured = new Array[Double](2)

  /** `(width, height)` of a text node's words, wrapped at `wrap` where above 0. */
  def measure(node: Long, wrap: Double): (Double, Double) = {
    Abi.eui_measure_text(node, wrap, measured)
    (measured(0), measured(1))
  }

  def listenPointer(node: Long, event: Int, f: (Double, Double) => Unit): Unit = {
    val m = pointers.getOrElseUpdate(node, mutable.Map.empty)
    val had = m.getOrElse(event, Nil)
    m(event) = had :+ f
    if (had.isEmpty) Abi.eui_listen(node, event)
  }
  /** `f` told the text of each `event` on `node` (a value, an action, a focus, a link, a player's news). */
  def listen(node: Long, event: Int, f: String => Unit): Unit = {
    val m = heard.getOrElseUpdate(node, mutable.Map.empty)
    m(event) = m.getOrElse(event, Nil) :+ f
  }
  /** `f` told each `event` on `node` with its numbers and words (a pinch, a drop), the layer told to report it. */
  def onNodeEvent(node: Long, event: Int, f: (Double, Double, String) => Unit): Unit = {
    val m = numbered.getOrElseUpdate(node, mutable.Map.empty)
    m(event) = m.getOrElse(event, Nil) :+ f
    Abi.eui_listen(node, event)
  }
  private val numbered = mutable.LongMap.empty[mutable.Map[Int, List[(Double, Double, String) => Unit]]]

  /** `f` asked of each `event` on `node`, its words what it is asked of, the layer waiting on the answer. */
  def onNodeAsked(node: Long, event: Int, f: String => Boolean): Unit =
    asked.getOrElseUpdate(node, mutable.Map.empty)(event) = f
  private val asked = mutable.LongMap.empty[mutable.Map[Int, String => Boolean]]

  /** The file chooser (the desktop portal's, `Portal.choose`, else Qt's own, `eui_file_dialog`): mode 0 a file, 1
    * files, 2 where to save `name`, 3 a folder; `done` told the paths chosen, none where it was cancelled. */
  def dialog(mode: Int, title: String, name: String, filters: String)(done: List[String] => Unit): Unit =
    if (!Portal.choose(mode, title, name, filters, Abi.eui_window_handle(QtWindow.current.root))(paths => guard("dialog")(done(paths)))) {
      val token = dialogs.synchronized {
        val t = nextToken
        nextToken += 1
        dialogs(t) = done
        t
      }
      Abi.eui_file_dialog(token, mode, title, name, filters)
    }
  private val dialogs = mutable.LongMap.empty[List[String] => Unit]

  def onSelection(node: Long, f: (Int, Int) => Unit): Unit = selections(node) = selections.getOrElse(node, Nil) :+ f
  def onKey(f: (String, Boolean) => Boolean): Unit = keys = keys :+ f
  /** A paste into `node`, its words before they land: whether `f` took it (the editor pastes them itself where not). */
  def onPaste(node: Long, f: String => Boolean): Unit = {
    pastes(node) = f
    Abi.eui_listen(node, Ids.Paste)
  }
  /** The files of a paste into `node`: files copied in a file manager by their paths, a picture copied as a `data:`
    * address: whether `f` took them. */
  def onPasteFiles(node: Long, f: List[String] => Boolean): Unit = {
    pastedFiles(node) = f
    Abi.eui_listen(node, Ids.PasteFiles)
  }
  /** The size the app is drawn at (`Platform.setUiScale`): the window's pixels over layout units. */
  var uiScale: Double = 1.0
  def unscaled(v: Double): Double = v / uiScale
  /** A pointer's place in the app's units: over the size the app was drawn at as its event began (`pointerSerial`), so
    * one that changes the size as it is heard (a click on ScaleControl's + or −) is the same place to every node it
    * climbs through, and the one that consumed it is still known for it (`Pointer.blocks` compares the place): read
    * over the size each node heard it at, the control under the + heard a click elsewhere, not consumed, and took it
    * as its own (back to 100%). As the desktop's `heardAt` and the web's. */
  def pointerUnscaled(v: Double): Double = v / heardAt
  private var heardAt: Double = 1.0
  private var heardSerial: Long = -1L
  /** `f` told each of `event`, the app's own (the system's scheme, a dialog's answer, a sound, a guest's request) or any
    * window's (a resize, its focus, its closing, its first paint: `QtWindow.onWindow` hears one window's). */
  def onWindow(event: Int, f: (Double, Double, String) => Unit): Unit =
    windowHeard(event) = windowHeard.getOrElse(event, Nil) :+ f

  /** A node let go: what heard it goes too. */
  def forget(node: Long): Unit = {
    pointers.remove(node)
    heard.remove(node)
    selections.remove(node)
    numbered.remove(node)
    asked.remove(node)
    pastes.remove(node)
    pastedFiles.remove(node)
  }

  /** How many calls asked for later (`after`) have not come yet. */
  private[qt] def timersWaiting: Int = timers.synchronized(timers.size)
  /** How many calls threads other than the one that draws have asked for, and the last such thread's name. */
  @volatile private[qt] var askedElsewhere: Int = 0
  @volatile private[qt] var lastElsewhere: String = ""

  /** How many nodes have handlers of each sort, and how many timers wait: what the idle audit watches for growth. */
  def census: String = {
    "pointers " + pointers.size.toString + ", events " + heard.size.toString + ", numbered " + numbered.size.toString +
      ", asked " + asked.size.toString + ", selections " + selections.size.toString + ", timers waiting " + timersWaiting.toString + ", frame callbacks " +
      frameWanted.size.toString
  }

  /** `f` on the thread that draws after `ms`, from any thread. */
  def after(ms: Double, f: () => Unit): Unit = {
    // counted for a diagnostic (`Debug`'s events), only while it is on: a call posted (`later`), or a timer
    if (everyui.debug.Debug.events) {
      if (ms <= 0.0) everyui.debug.DebugEvents.later() else everyui.debug.DebugEvents.after(ms / 1000.0)
    }
    // asked on the thread that draws, told in the window acting then (`Window.current`), whatever acts as it comes
    val here = Thread.currentThread() eq drawing
    val in = if (here) Window.asked else null
    val told: () => Unit = if (in == null) f else () => if (in.isOpen) in.within(f()) else f()
    val token = timers.synchronized {
      val t = nextToken
      nextToken += 1
      timers(t) = told
      if (!here) {
        askedElsewhere += 1
        lastElsewhere = Thread.currentThread().getName
      }
      t
    }
    Abi.eui_after(ms, token)
  }
  /** `f` once, on the next frame of the window's clock. */
  def nextFrame(f: () => Unit): Unit = {
    frameWanted = frameWanted :+ f
    Abi.eui_next_frame()
  }

  private def guard(what: String)(f: => Unit): Unit =
    try f catch { case t: Throwable => everyui.render.Platform.uncaughtHere(what, t) }

  // what Option makes of a key, as the render library says it (`optionKey`): the letter or digit it is without it, over
  // the character it types with it, 0 for an accent waiting for the next key; 0 for any other key
  private def optionOf(said: Int): everyui.event.OptionKey =
    if (said == 0) everyui.event.OptionKey.none
    else {
      val typed = said & 0xffff
      everyui.event.OptionKey((said >>> 16).toChar.toString,
        if (typed == 0) everyui.event.OptionKey.Dead else typed.toChar.toString)
    }

  /** Every event the render library reports, on the thread that draws: `text` null where it says none. */
  def handle(node: Long, event: Int, a: Double, b: Double, text: String): Int = {
    var handled = 0
    def words: String = if (text == null) "" else text
    // the window an event of a node's or of a window's came to acts from now on (`Window.current`)
    if (node != 0L && Window.many) acting(node)
    event match {
      case Ids.Timer =>
        val f = timers.synchronized(timers.remove(a.toLong))
        f.foreach(f => guard("timer")(f()))
      case Ids.Frame =>
        val due = frameWanted
        frameWanted = Vector.empty
        due.foreach(f => guard("frame")(f()))
      case Ids.KeyDown | Ids.KeyUp =>
        keyNode = node
        modifierBits = a.toInt
        val name = words
        val pressed = event == Ids.KeyDown
        option = optionOf(b.toInt)
        keys.foreach(f => guard("key")(if (f(name, pressed)) handled = 1))
        option = everyui.event.OptionKey.none
        // Ctrl+C that nothing took: the words selected with the pointer copied, as a browser copies a page's
        if (handled == 0 && pressed) guard("key")(if (everyui.render.TextSelection.copyKey(name)) handled = 1)
      case Ids.Paste => pastes.get(node).foreach(f => guard("paste")(if (f(words)) handled = 1))
      case Ids.PasteFiles =>
        val paths = words.split('\n').toList.filter(_.nonEmpty)
        pastedFiles.get(node).foreach(f => guard("paste")(if (f(paths)) handled = 1))
      case Ids.Pinch | Ids.Drop | Ids.Popup | Ids.WebMessage | Ids.WebFocus | Ids.WebDownload | Ids.WebAuth |
           Ids.WebAddress | Ids.WordsHeight | Ids.PictureMoves =>
        val said = words
        numbered.get(node).flatMap(_.get(event)).foreach(_.foreach(f => guard("event")(f(a, b, said))))
        handled = 1
      case Ids.WebAsk =>
        val said = words
        asked.get(node).flatMap(_.get(event)).foreach(f => guard("event")(if (f(said)) handled = 1))
      case Ids.Selection => selections.getOrElse(node, Nil).foreach(f => guard("selection")(f(a.toInt, b.toInt)))
      case Ids.ValueE | Ids.Action | Ids.FocusIn | Ids.FocusOut | Ids.Link | Ids.Media =>
        val said = words
        heard.get(node).flatMap(_.get(event)).foreach(_.foreach(f => guard("event")(f(said))))
      case Ids.Dialog if dialogs.contains(a.toLong) =>
        val paths = words.split('\n').toList.filter(_.nonEmpty)
        dialogs.remove(a.toLong).foreach(f => guard("dialog")(f(paths)))
      case Ids.Close if a == 0.0 =>
        guard("close")(if ((if (node == 0L) QtWindow.all.headOption else QtWindow.at(node)).exists(_.closeAsked())) handled = 1)
      case Ids.WindowFocus | Ids.FirstPaint | Ids.Close | Ids.Resize | Ids.Placed | Ids.Dialog | Ids.Presence | Ids.Scheme | Ids.Sound | Ids.WebRequest |
           Ids.WordsPressed | Ids.PdfDrawn | Ids.WebCall | Ids.Online | Ids.Picture =>
        val said = words
        // a window's own, told it (its root the node), then whatever hears every window's
        (if (node == 0L) QtWindow.all.headOption else QtWindow.at(node)).foreach(w => guard("window")(w.told(event, a, b, said)))
        windowHeard.getOrElse(event, Nil).foreach(f => guard("window")(f(a, b, said)))
      case _ =>
        if (event == Ids.Wheel) {
          // ("1 8": a touchpad's, with the modifiers held, which the program reads with it: Shift turning it sideways)
          val said = words.split(' ')
          precise = said(0) == "1"
          if (said.length > 1) said(1).toIntOption.foreach(m => modifierBits = m)
          pointerSerial = -1L
          everyui.event.Pointer.wheelTold()
          everyui.event.Pointer.wheelFine = precise
        }
        else if (text != null) {
          val parts = text.split(' ')
          button = parts(0).toIntOption.getOrElse(0)
          if (parts.length > 1) pointerSerial = parts(1).toLongOption.getOrElse(-1L)
        } else pointerSerial = -1L
        // the size its climb is read over, kept from its first node (a move carries the serial of the press before it,
        // so it is read at the size now)
        if (pointerSerial < 0L || event == Ids.Move || pointerSerial != heardSerial) {
          heardAt = uiScale
          heardSerial = if (event == Ids.Move) -1L else pointerSerial
        }
        val heard = pointers.get(node).flatMap(_.get(event)).getOrElse(Nil)
        // an enter says whether the pointer moved onto it ("0 7 1") or it moved under a still pointer ("0 7 0"), which
        // `Pointer.moved` says while it is heard
        val stirred = event != Ids.Enter || text == null || text.split(' ').lift(2).forall(_ != "0")
        everyui.event.Pointer.told(stirred)
        try {
          if (event == Ids.Wheel && !precise && heard.nonEmpty) glide(node, heard, a, b)
          else heard.foreach(f => guard("pointer")(f(a, b)))
        } finally everyui.event.Pointer.told(true)
        // a turn taken, and what of it went unused, across and down, which the layer hands on up (Pointer.leaveWheel)
        if (event == Ids.Wheel) handled = 1 + everyui.event.Pointer.wheelLeft
    }
    handled
  }

  // the window `node` is in (a window's root, an embed a key came to, what a pointer is over) acting
  private def acting(node: Long): Unit = {
    val w = QtWindow.at(node).orElse(QtWindow.at(Abi.eui_window_of(node)))
    w.foreach(q => Window.act(q.window))
  }

  // the wheel's turns still gliding, by the node hearing them
  private var glides: Map[Long, WheelGlide] = Map.empty
  /** Whether a turn of the wheel is still gliding (a spec's wait for the last of it). */
  private[qt] def gliding: Boolean = glides.nonEmpty

  /** A wheel's turn told as a glide, most of it at once and less each frame after, as a browser scrolls smoothly; a
    * touchpad's pixels, already smooth, go as they come. A turn that comes while the last still glides joins it
    * (`WheelGlide`): what is left of them all is told once a frame, however fast the wheel is spun. */
  private def glide(node: Long, heard: List[(Double, Double) => Unit], dx: Double, dy: Double): Unit = {
    def tell(x: Double, y: Double): Unit = {
      // (a notch's, however a touchpad's turn came between its frames)
      everyui.event.Pointer.wheelFine = false
      heard.foreach(f => guard("pointer")(f(x, y)))
    }
    val under = glides.get(node)
    val run = under.getOrElse(new WheelGlide)
    val (x, y) = run.turn(dx, dy, everyui.render.Platform.ticks())
    if (under.isEmpty) {
      glides = glides.updated(node, run)
      def step(): Unit = {
        val (x, y) = run.frame(everyui.render.Platform.ticks())
        if (run.done) glides = glides - node else nextFrame(() => step())
        if (x != 0.0 || y != 0.0) tell(x, y)
      }
      nextFrame(() => step())
    }
    tell(x, y)
  }

  /** A site path ("/images/x.png") as a file under the assets; a file URL (`file:/x`, `file:///x`) as the path it names
    * (`FileUri`). */
  def file(uri: String): String =
    if (uri.regionMatches(true, 0, "file:", 0, 5)) FileUri.path(uri) else if (uri.startsWith("/")) assets + uri else assets + "/" + uri
}

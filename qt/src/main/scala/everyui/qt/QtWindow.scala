package everyui.qt

import everyui.Window
import everyui.app.Presence
import everyui.window.WindowFacts

import scala.collection.mutable

/** One of the app's windows on Qt, beside its `everyui.Window` (`Window.platform`): the layer's window, named by its
  * content's node (`root`, the window's root's), its size as the layer last said it, its first paint, what hears its own
  * events (its size, its focus, its closing, its first paint, its being minimised), what guards its closing, and what
  * the desktop keeps of it (`WindowFacts`: its paths, its values, who hears it). `Platform`'s calls are the window
  * acting's (`QtWindow.current`). */
final class QtWindow private (val window: Window, path: String, var width: Double, var height: Double) {
  /** The layer's name for it: its root's node, 0 until its root is made. */
  var root: Long = 0L
  /** When it first painted (the layer's clock), -1 until it has. */
  var firstPaint: Double = -1.0
  val facts: WindowFacts = new WindowFacts(path)
  /** Not shown is away (minimised, or none of it shown by the system: `presenceOf` in everyui_qt.cpp), and shown again
    * is back (`Presence`), each told once. */
  val presence: Presence = new Presence(() => facts.away(), () => facts.resumed())
  /** Asked as it is about to close: whether it is held (the app asks the person first: `Platform.leaveGuard`). */
  var closeAsked: () => Boolean = () => false
  private val heard = mutable.Map.empty[Int, List[(Double, Double, String) => Unit]]

  /** `f` told each of its own `event`s: its size, its focus, its closing, its first paint, its being minimised. */
  def onWindow(event: Int, f: (Double, Double, String) => Unit): Unit = heard(event) = heard.getOrElse(event, Nil) :+ f

  private[qt] def told(event: Int, a: Double, b: Double, text: String): Unit = {
    if (event == Ids.Resize) {
      width = a
      height = b
    }
    if (event == Ids.FirstPaint) firstPaint = a
    heard.getOrElse(event, Nil).foreach(f => f(a, b, text))
  }

  /** What the system says of it: its screen's pixels to each of its own, whether it has the focus, its screen's
    * refresh rate, whether it is minimised and whether it is shown. */
  def facts5: Array[Double] = {
    val out = new Array[Double](5)
    if (root != 0L) Abi.eui_window_facts(root, out)
    out
  }
}

object QtWindow {
  private val byRoot = mutable.LongMap.empty[QtWindow]

  /** The size and path the first window opens with, as the launch says (`QtDesktop.launch`). */
  private[qt] var startWidth: Double = 1920.0
  private[qt] var startHeight: Double = 1080.0
  private[qt] var startPath: String = ""

  /** `w`'s, made as it is first wanted: the first window with the launch's size and path. */
  def of(w: Window): QtWindow = {
    if (w.platform == null) w.platform = new QtWindow(w, startPath, startWidth, startHeight)
    w.platform.asInstanceOf[QtWindow]
  }

  /** The window acting's. */
  def current: QtWindow = of(Window.current)

  /** A window to open at `path`, `width` by `height`: its `everyui.Window` made, acting from now on. */
  private[qt] def made(path: String, width: Double, height: Double): QtWindow = {
    val w = Window.make()
    val q = new QtWindow(w, path, width, height)
    w.platform = q
    q
  }

  /** The window whose root is `root`. */
  def at(root: Long): Option[QtWindow] = byRoot.get(root)

  /** Its root made: named by it from now on. */
  private[everyui] def rooted(q: QtWindow, root: Long): Unit = {
    q.root = root
    byRoot(root) = q
  }

  /** Closed for good: no longer named. */
  private[qt] def forget(q: QtWindow): Unit = byRoot.remove(q.root)

  /** Every window open. */
  def all: List[QtWindow] = Window.all.map(of)
}

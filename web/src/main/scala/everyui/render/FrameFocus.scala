package everyui.render

import org.scalajs.dom

import scala.scalajs.js

/** Which WebView's frame has the keyboard (`WebView.focusedPage`), looked for as the focus may have moved: a browser
  * says so to neither page nor frame, but the frame focused is then its page's `activeElement`.
  *
  * Looked at on the app's window's `focus` and `blur` (the focus gone into a frame is a blur of the window's), on the
  * focus moving among the page's own elements, and as the page is hidden or shown; each on the next turn, since a
  * browser may blur the window before it names the element. The focus going straight from one frame to another, and the
  * browser's window left while a frame has the focus, are told to the frame's own window alone: heard there where the
  * frame is of the app's own origin (`listen`), and of any other only as the pointer next moves over the app's
  * page, which is looked at while a frame has the focus. A page shown again (its tab chosen) is told so before it has the
  * focus back, and not told when that goes to a frame: looked at for two seconds from then, and at no other time by a
  * timer.
  *
  * A frame taken away with the focus in it leaves the browser's window with the focus nowhere: no key reaches the app,
  * and nothing is said of the next frame pressed. The app's window is given it then (`look`). */
object FrameFocus {
  private var frames: List[WebFrame] = Nil
  private var held: Boolean = false
  private var asked: Boolean = false
  private var listening: Boolean = false
  // how many looks more for the focus to come back to the frame that is the focused element, the page shown again
  private var looks: Int = 0

  // (one function, so a window listened on again, as a frame's is with each load, hears it once)
  private val moved: js.Function1[dom.Event, Unit] = (_: dom.Event) => soon()
  private val over: js.Function1[dom.Event, Unit] = (_: dom.Event) => if (held || waiting) soon()
  private val shown: js.Function1[dom.Event, Unit] = (_: dom.Event) => {
    looks = if (dom.document.asInstanceOf[js.Dynamic].hidden.asInstanceOf[Boolean]) 0 else 20
    soon()
  }

  // a frame is the page's focused element, and the browser's window has not the focus
  private def waiting: Boolean = frames.exists(_.frame eq dom.document.activeElement) && !dom.document.hasFocus()

  /** `frame` told to look (`WebFrame.focusLooked`) as the focus may have moved, until `unwatch`. */
  def watch(frame: WebFrame): Unit = if (!frames.exists(_ eq frame)) {
    frames = frame :: frames
    if (!listening) {
      listening = true
      listen(dom.window)
      List("focusin", "focusout").foreach(name => dom.document.addEventListener(name, moved))
      dom.document.addEventListener("visibilitychange", shown)
      dom.document.addEventListener("pointermove", over)
    }
  }

  def unwatch(frame: WebFrame): Unit = {
    frames = frames.filterNot(_ eq frame)
    if (held) soon()
  }

  /** Hear `window`'s focus coming and going: the app's, and a frame's of its own origin. */
  def listen(window: dom.Window): Unit = {
    window.addEventListener("focus", moved)
    window.addEventListener("blur", moved)
  }

  /** A frame was given the focus by the app (`WebFrame.focus`): looked at, whatever the browser says of it. */
  def placed(): Unit = soon()

  private def soon(after: Double = 0.0): Unit = if (!asked && (held || frames.nonEmpty)) {
    asked = true
    dom.window.setTimeout(() => {
      asked = false
      look()
      if (looks > 0) {
        looks -= 1
        if (waiting) soon(100.0)
      }
    }, after)
  }

  // the frame that has it told first, so going from one to another is never none between
  private def look(): Unit = {
    val (has, others) = frames.partition(_.focused)
    val active = dom.document.activeElement
    // (not where the person has left the browser's window: the frame is the focused element still)
    if (held && has.isEmpty && !dom.document.hasFocus() && (active == null || (active eq dom.document.body))) dom.window.focus()
    held = has.nonEmpty
    (has ++ others).foreach(_.focusLooked())
  }
}

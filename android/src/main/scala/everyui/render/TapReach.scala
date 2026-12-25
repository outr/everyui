package everyui.render

import android.graphics.RectF
import android.text.Spanned
import android.text.style.ClickableSpan
import android.view.{MotionEvent, View, ViewGroup}
import android.webkit.WebView
import android.widget.{EditText, TextView}
import everyui.event.TapSlop

/** A finger's tap near a small control taken to it (`everyui.event.TapSlop`), as the web's is: judged where the finger
  * went down, before the views under it have heard it. The touch goes to those views as it always did, so a scroll, a
  * swipe, a drag and a long press are theirs; only the click it ends in, where it ends in one, is the control's instead
  * of theirs. What the finger went down on that answers a click itself (a field, a page, a link, a row, a button) keeps
  * it, unless it holds that control, as a list holds its rows' buttons. A control under a dialog, or scrolled out of
  * its list, is not reached, as its centre is not there to be tapped. A mouse's and a stylus's clicks are left alone,
  * and nothing is kept or looked at where there is no touch screen. */
private[render] object TapReach {
  private lazy val touched: Boolean = Platform.touchSupport() && !Platform.remoteNavigation()
  // the controls a finger reaches, while they last (one can be made off the main thread)
  private val controls = new java.util.WeakHashMap[RenderNode, java.lang.Boolean]
  // the control the touch going on reaches, if any, where it went down in the root's units, whether a node has the
  // touch, and whether it has gone further than a tap may
  private var reached: Option[RenderNode] = None
  private var downX = 0f
  private var downY = 0f
  private var taken = false
  private var strayed = false

  def mark(node: RenderNode, on: Boolean): Unit = if (touched) controls.synchronized {
    if (on) controls.put(node, java.lang.Boolean.TRUE) else controls.remove(node)
  }

  /** A touch at the root, before the views under it hear it. */
  def before(e: MotionEvent): Unit = if (touched) e.getActionMasked match {
    case MotionEvent.ACTION_DOWN =>
      downX = e.getX
      downY = e.getY
      taken = false
      strayed = false
      reached = if (finger(e)) under(downX, downY) else None
    // a second finger: a pinch, not a tap
    case MotionEvent.ACTION_POINTER_DOWN => reached = None
    case MotionEvent.ACTION_MOVE => if (reached.nonEmpty && !strayed) {
      val slop = android.view.ViewConfiguration.get(Host.root.getContext).getScaledTouchSlop / Host.touchScale
      strayed = math.abs(e.getX - downX) > slop || math.abs(e.getY - downY) > slop
    }
    case _ => ()
  }

  // (a touch made by a test says no tool at all, and is a finger's)
  private def finger(e: MotionEvent): Boolean = {
    val tool = e.getToolType(0)
    tool != MotionEvent.TOOL_TYPE_MOUSE && tool != MotionEvent.TOOL_TYPE_STYLUS && tool != MotionEvent.TOOL_TYPE_ERASER
  }

  /** The same touch once they have: whether the root keeps it for the control it reaches, though nothing under the
    * finger took it (Android tells no more of a touch nothing took). Such a touch clicks the control as it lifts, held
    * no longer than a tap is; one a node took clicks it as that would have been clicked (`clicks`). */
  def after(e: MotionEvent): Boolean = reached.nonEmpty && {
    val action = e.getActionMasked
    if (action == MotionEvent.ACTION_UP) {
      if (!taken && !strayed && !RenderNode.heldLong &&
        e.getEventTime - e.getDownTime < android.view.ViewConfiguration.getLongPressTimeout) clicks(e)
      reached = None
    }
    else if (action == MotionEvent.ACTION_CANCEL) reached = None
    true
  }

  /** A node takes the touch going down. */
  def took(): Unit = taken = true

  /** The touch `e` lifts, a click on what has it: clicks the control it reached instead, where it reached one, and says
    * whether it did. */
  def clicks(e: MotionEvent): Boolean = {
    // (none where it has gone from the screen since the finger went down)
    val to = reached.flatMap(c => box(c.view).map(b => (c, b)))
    reached = None
    to.foreach { case (c, b) =>
      // just inside its edge, as a click on it is
      c.reachedAt(e, math.max(b.left + 1f, math.min(b.right - 1f, downX)).toDouble,
        math.max(b.top + 1f, math.min(b.bottom - 1f, downY)).toDouble)
    }
    to.nonEmpty
  }

  // the control a finger at `x`, `y` (the root's units) reaches, where it is not on it already
  private def under(x: Float, y: Float): Option[RenderNode] = {
    var near = Vector.empty[(RenderNode, (Double, Double, Double, Double))]
    val all = controls.synchronized(controls.keySet.toArray(Array.empty[RenderNode]))
    all.foreach { c =>
      if (c != null && c.view.isAttachedToWindow && c.answersFinger) box(c.view).foreach { b =>
        val at = (b.left.toDouble, b.top.toDouble, b.width.toDouble, b.height.toDouble)
        if (TapSlop.pick(x, y, Vector(at)).nonEmpty && reachable(c.view, b)) near = near :+ ((c, at))
      }
    }
    if (near.isEmpty) None
    else {
      val holder = answering(x, y)
      val already = near.indexWhere(n => holder.exists(h => holds(n._1.view, h)))
      TapSlop.retarget(x, y, near.map(_._2), near.map(n => holder.forall(h => holds(h, n._1.view))),
        if (already < 0) None else Some(already)).map(i => near(i)._1)
    }
  }

  // the innermost view at `x`, `y` that answers a click itself, if any
  private def answering(x: Float, y: Float): Option[View] = {
    var at = taker(Host.root, x, y)
    while (at.exists(v => !answers(v))) at = at.flatMap(_.getParent match {
      case v: View if !(v eq Host.root) => Some(v)
      case _ => None
    })
    at
  }
  // (what takes a touch and is no container of ours is the platform's own, and has its own use for a tap)
  private def answers(view: View): Boolean = view match {
    case g: NodeGroup => PressOwner.clicked(g)
    case _ => true
  }

  // whether a finger could tap `view` itself: its middle on the screen and not under anything else that takes touches
  private def reachable(view: View, box: RectF): Boolean =
    taker(Host.root, box.centerX, box.centerY).exists(t => holds(view, t))

  // the view a touch at `x`, `y` in `view`'s own units would go to, found as Android finds it: the last drawn first,
  // inside everything that holds it, and past what lets touches through
  private def taker(view: View, x: Float, y: Float): Option[View] = {
    var found: Option[View] = None
    view match {
      case g: ViewGroup =>
        var children = (0 until g.getChildCount).toVector.map(i => g.getChildAt(i))
        if (children.exists(_.getZ != 0f)) children = children.sortWith(_.getZ < _.getZ)
        var i = children.length - 1
        while (found.isEmpty && i >= 0) {
          val child = children(i)
          if (child.getVisibility == View.VISIBLE) {
            val at = Array(x + g.getScrollX - child.getLeft, y + g.getScrollY - child.getTop)
            val placed = child.getMatrix
            val back = new android.graphics.Matrix
            if (placed.isIdentity || placed.invert(back)) {
              back.mapPoints(at)
              if (at(0) >= 0f && at(1) >= 0f && at(0) < child.getWidth && at(1) < child.getHeight)
                found = taker(child, at(0), at(1))
            }
          }
          i -= 1
        }
      case _ => ()
    }
    if (found.isEmpty && takes(view, x, y)) Some(view) else found
  }

  private def takes(view: View, x: Float, y: Float): Boolean = view match {
    case g: NodeGroup => g.hearer != null && !(g eq Host.root) && g.hearer.ownsPress
    case _: EditText | _: WebView => true
    // words with a link in them take every touch, and answer one only on the link
    case t: TextView => PressOwner.clicked(t) || linked(t, x, y)
    case v => PressOwner.clicked(v) || v.isClickable
  }

  private def linked(t: TextView, x: Float, y: Float): Boolean = t.getText match {
    case s: Spanned =>
      val at = t.getOffsetForPosition(x, y)
      at >= 0 && s.getSpans(at, at, classOf[ClickableSpan]).nonEmpty
    case _ => false
  }

  private def holds(outer: View, inner: View): Boolean = {
    var at: AnyRef = inner
    while (at != null && !(at eq outer)) at = at match {
      case v: View => v.getParent
      case _ => null
    }
    at != null
  }

  // where `view` is in the root's units, where it and all that holds it are shown
  private def box(view: View): Option[RectF] = {
    val r = new RectF(0f, 0f, view.getWidth.toFloat, view.getHeight.toFloat)
    var at = view
    var shown = true
    while (shown && !(at eq Host.root)) {
      shown = at.getVisibility == View.VISIBLE && at.getAlpha > 0f
      if (shown) {
        val placed = at.getMatrix
        if (!placed.isIdentity) placed.mapRect(r)
        r.offset(at.getLeft.toFloat, at.getTop.toFloat)
        at.getParent match {
          case p: View =>
            r.offset(-p.getScrollX.toFloat, -p.getScrollY.toFloat)
            at = p
          // (in no window, or another's)
          case _ => shown = false
        }
      }
    }
    if (shown) Some(r) else None
  }
}

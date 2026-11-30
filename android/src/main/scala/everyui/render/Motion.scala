package everyui.render

import android.animation.ValueAnimator
import android.graphics.RectF
import android.view.{Choreographer, View, ViewGroup, ViewTreeObserver}

/** A node's motion (`Component.motion`): the animators that move its view, repeating, run only while the view is in a
  * window, shown (it and everything it is in visible: `View.isShown`) and in sight (some of it inside every box that
  * clips it, and the window).
  *
  * An animator is the Choreographer's every frame for as long as it runs, whether or not its view is drawn. A spinner
  * taken off the screen without being disposed of (a page's loading spinner removed once the page came) went on
  * turning a view in no window, frame after frame, for as long as the app ran, and each one taken off added another,
  * keeping the main thread busy under a screen with nothing moving on it and no frame drawn; and so did one inside a
  * box that was hidden, its own visibility untouched. Out of a window, hidden, or out of sight (scrolled out of the
  * box that clips it, or off the window), the animators are let go; back in one, shown and in sight, they are made
  * again (`make`) from where the node is then. Stopped, whether taken away, replaced or out of sight, what they moved
  * goes back to the node's own (`still`): an animator let go leaves its property where it stood, and a busy Sync glyph
  * turned into a done tick mid-turn was drawn at the turn's last angle (Voidcraft, on a phone).
  *
  * The animators are not started: one frame callback steps every running motion about 30 times a second
  * (`Motion.gapMillis`), whatever the display's rate, setting each animator's time. A started animator set its view's
  * property on every frame of the display, each frame a traversal and a whole frame drawn: a busy glyph 24 dp across,
  * breathing, kept a 120 Hz phone drawing 120 frames a second, 13% of its main thread, all day. A breath or a turn reads
  * the same at 30. Android cannot run them on its RenderThread for an app (the animator that does is hidden, and
  * refused). Android 15 on is also told the view wants a low frame rate (`setRequestedFrameRate`), so a display that
  * can slow down for it does. While the app is away (another in front, the screen off) nothing is stepped, and a frame
  * asked for that never comes (away, or its surface made again) is asked again rather than waited on (MotionPacer).
  *
  * A box shown or hidden (`RenderNode.setVisible`) looks again at the motions in a window (`Motion.visibilityChanged`),
  * which are few; and a running or waiting motion looks again at whether it is in sight before a frame is drawn after
  * something moved or was laid out (`Motion.moved`), not on the frames its own steps draw.
  *
  * `reach` carries a box in the view (its own, or one in it) to where it may be in its parent over the whole cycle,
  * from the view's own place (`getLeft`, `getTop`): every place its motion takes it, and every turn and scale. */
final class Motion(view: View, make: () => List[ValueAnimator], still: () => Unit,
                   private val reach: RectF => Unit)
    extends View.OnAttachStateChangeListener {
  private var animators: List[ValueAnimator] = Nil
  private[render] var moving = false
  // when the animators began, by the Choreographer's clock (-1 until the first step)
  private var began = -1L
  // the frame rate the view asked for before it moved (Android 15 on)
  private var rate = Float.NaN
  // what was last looked at for whether it is in sight (Motion.generation)
  private[render] var looked = -1L
  /** What the motion is for (`Debug.owner`: its path from its screen), for `Debug`'s events. */
  var owner: () => String = () => ""

  private val beforeDraw: ViewTreeObserver.OnPreDrawListener = () => {
    if (looked != Motion.generation) refresh()
    true
  }
  private val laidOut: ViewTreeObserver.OnGlobalLayoutListener = () => Motion.moved()
  private var watching: ViewTreeObserver = null

  view.addOnAttachStateChangeListener(this)
  if (view.isAttachedToWindow) Motion.inWindow.put(view, this)

  /** Whether the animators run now. */
  def running: Boolean = animators.nonEmpty

  /** The motion is set, or its view moved: made again, and run if the view can be seen. */
  def set(on: Boolean): Unit = {
    moving = on
    stop()
    refresh()
  }

  /** Run while it can be seen, and stop while it cannot. */
  def refresh(): Unit = {
    looked = Motion.generation
    watch(moving && view.isAttachedToWindow)
    if (moving && view.isAttachedToWindow && view.isShown && inSight) run() else stop()
  }

  /** What it is for now, and whether its view is in the window, shown (as the motion reads it: it and everything it is
    * in visible), in sight and under the app's root: for `Debug`'s events. */
  def state: String = owner() + " [attached " + view.isAttachedToWindow.toString + ", shown " + view.isShown.toString +
    ", in sight " + inSight.toString + ", under root " + under(view).toString + "]"

  private def under(v: View): Boolean = v.getParent match {
    case p: View => (p eq Host.root) || under(p)
    case _ => false
  }

  /** Whether some of the view is inside every box it is in that clips (to its outline, its bounds or its children's),
    * and inside the window: its box carried up through each view's transform and place, as the web's
    * IntersectionObserver finds an element in the view. What covers it is not looked at.
    *
    * A view a motion is set on is carried by its motion's reach (`reach`: everywhere its cycle takes it), not by where
    * the motion holds it now: a leaf falling behind a screen, which its motion takes out past the edge and back in at
    * the other, was stopped as it went out, at the first layout after, and nothing it did brought it back (NaboTV's
    * seasonal effects on Android TV: none came in again after the first few seconds). */
  private def inSight: Boolean = {
    val box = Motion.box
    box.set(0f, 0f, view.getWidth.toFloat, view.getHeight.toFloat)
    var v: View = view
    var seen = true
    while (seen && v != null) {
      val clips = !(v eq view) && (v.getClipToOutline || v.getClipBounds != null ||
        (v match {
          case g: ViewGroup => g.getClipChildren
          case _ => false
        }))
      v.getParent match {
        case p: View =>
          if (clips) seen = box.intersect(0f, 0f, v.getWidth.toFloat, v.getHeight.toFloat)
          val carried = Motion.inWindow.get(v)
          if (carried != null && carried.moving) carried.reach(box)
          else if (!v.getMatrix.isIdentity) v.getMatrix.mapRect(box)
          box.offset((v.getLeft - p.getScrollX).toFloat, (v.getTop - p.getScrollY).toFloat)
          v = p
        case _ =>
          // the window's own view: what is outside it is off the screen
          seen = box.intersect(0f, 0f, v.getWidth.toFloat, v.getHeight.toFloat)
          v = null
      }
    }
    seen
  }

  override def onViewAttachedToWindow(v: View): Unit = {
    Motion.inWindow.put(view, this)
    refresh()
  }
  override def onViewDetachedFromWindow(v: View): Unit = {
    Motion.inWindow.remove(view)
    watch(false)
    stop()
  }

  // looking before each frame drawn for whether it came into sight or went out of it, while it is set and in a window
  private def watch(on: Boolean): Unit = if (on != (watching != null)) {
    if (on) {
      watching = view.getViewTreeObserver
      watching.addOnPreDrawListener(beforeDraw)
      watching.addOnGlobalLayoutListener(laidOut)
    }
    else {
      if (watching.isAlive) {
        watching.removeOnPreDrawListener(beforeDraw)
        watching.removeOnGlobalLayoutListener(laidOut)
      }
      watching = null
    }
  }

  private def run(): Unit = if (animators.isEmpty) {
    animators = make()
    if (animators.nonEmpty) {
      began = -1L
      if (android.os.Build.VERSION.SDK_INT >= 35) {
        rate = view.getRequestedFrameRate
        view.setRequestedFrameRate(View.REQUESTED_FRAME_RATE_CATEGORY_LOW)
      }
      Motion.running += 1
      Motion.live.add(this)
      Motion.step()
      DebugProbe.motion(true, owner)
      if (MotionLog.on) MotionLog.say("started: " + state)
    }
  }

  private def stop(): Unit = if (animators.nonEmpty) {
    animators = Nil
    if (android.os.Build.VERSION.SDK_INT >= 35) view.setRequestedFrameRate(rate)
    Motion.running -= 1
    still()
    Motion.live.remove(this)
    DebugProbe.motion(false, owner)
    if (MotionLog.on) MotionLog.say("stopped: " + state)
  }

  /** Each animator set to where it is `now` (the Choreographer's nanoseconds): nothing in its first wait (its start
    * delay), then round its cycle. */
  private def step(now: Long): Unit = {
    if (began < 0L) began = now
    val ms = (now - began) / 1000000L
    animators.foreach { a =>
      val at = ms - a.getStartDelay
      if (at >= 0L) a.setCurrentPlayTime(if (a.getDuration > 0L) at % a.getDuration else 0L)
    }
  }
}

object Motion {
  /** How long after a step the next is asked for, on the frame after that: 33 ms on at 60, 90 or 120 Hz, about 30
    * steps a second. */
  val gapMillis: Long = 25L
  /** How many nodes' motions are running now, for `Debug`'s events. */
  var running: Int = 0
  /** The motions running, for `Debug`'s events to say what each is for and where its view is now. */
  val live: java.util.Set[Motion] = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap[Motion, java.lang.Boolean])
  /** The motions whose views are in a window, by view, which a box shown or hidden may start or stop, and whose reach a
    * motion in one of their views reads: a view out of one is looked at again as it comes back. */
  private val inWindow = new java.util.IdentityHashMap[View, Motion]
  // bumped as anything moves or is laid out: a motion looks again at whether it is in sight before the next frame
  private var generation = 0L
  private val box = new RectF
  private lazy val handler = new android.os.Handler(android.os.Looper.getMainLooper)
  private val stepper: Choreographer.FrameCallback = now => pacer.framed(now)
  /** When the running motions are stepped (MotionPacer): a frame not come 250 ms after it was due is asked again. */
  private lazy val pacer = new MotionPacer(gapMillis, 250L, (r, ms) => handler.postDelayed(r, ms),
    r => handler.removeCallbacks(r), () => Choreographer.getInstance.postFrameCallback(stepper),
    () => Choreographer.getInstance.removeFrameCallback(stepper), () => !live.isEmpty,
    now => {
      if (MotionLog.on) MotionLog.steps += 1
      live.toArray(new Array[Motion](0)).foreach(_.step(now))
    })
  // away (another app in front, the screen off) nothing is stepped, as Android 14 on pauses an endless animator, and
  // nothing asked is left waiting: the steps are asked afresh as the app comes back, and each motion set looks again
  // before the next frame at whether it can be seen (one stopped as its window was hidden, a pre-draw going out as the
  // app went, waited on a move to look again); and the window given the focus while still away is a return too, so no
  // return missed by the lifecycle leaves the motions standing for good (an activity made again as the screen was off,
  // whose own return Android said and EveryUI once did not: ActivityPresence)
  Platform.onAway(() => pacer.away())
  Platform.onResume(() => back())
  Platform.onFocus(() => if (pacer.isAway) back())

  private def back(): Unit = {
    pacer.back()
    moved()
  }

  /** The pacing now, for the motion log. */
  def pacing: String = "asked " + pacer.waiting.toString + ", away " + pacer.isAway.toString + ", running " +
    running.toString + " of " + inWindow.size.toString + " in a window, generation " + generation.toString

  /** What each motion set in a window but not running is for, and why, for the motion log. */
  def waiting: List[String] = inWindow.values.toArray(new Array[Motion](0)).toList.filter(m => m.moving && !m.running)
    .map(m => m.state + " looked " + m.looked.toString)

  /** The next step of the running motions asked for, `gapMillis` on, unless it already is. */
  private def step(): Unit = pacer.ask()

  /** Something moved (a node placed again, a scroll) or was laid out: each motion set looks again, before the next
    * frame, at whether it is in sight. */
  def moved(): Unit = generation += 1L

  /** A view was shown or hidden: each motion in a window looks again at whether it can be seen. */
  def visibilityChanged(): Unit = if (!inWindow.isEmpty) {
    val all = inWindow.values.toArray(new Array[Motion](0))
    all.foreach(_.refresh())
  }
}

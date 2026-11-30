package everyui.debug

import everyui.component.Component
import everyui.perf.FrameLog.tenths
import everyui.render.Platform
import everyui.task.Frames

/** `Debug`'s frames and layout (`DebugCategory.Perf`): each frame of the screen manager's loop timed, its update (the
  * app's own work: what changed, laid out), the layout passes in it (`LayoutPass.flush`, the containers placed), the
  * words fitted and sizes read from the platform ("measure", which may be inside the layout), and the rest the
  * platform's ("draw": drawing it, and whatever else held the thread), with what asked for it: the first wake,
  * request or hold since the frame before (the component whose children changed, or where on the stack a property was
  * set), or the loop's own wants (a hold out, a task running, a screen that needs frames). A frame `Debug.slowMs` or
  * longer is said with all that and the container that took longest to place, and with `gc=<n> in <ms>ms` where a
  * collection ran while it did (`DebugGc`: it stopped the thread that draws, so that much of the frame was the
  * collector's); each window says its frames, and how many a collection held and for how long. */
object DebugPerf {
  // the frame under way: its layout and measure so far, the containers placed and the slowest of them
  private var layoutMs = 0.0
  private var measureMs = 0.0
  private var placed = 0
  private var heaviest: Component = null
  private var heaviestMs = 0.0
  // what asked for the frame running now, and the first to ask since it began, for the next
  private var cause = ""
  private var causeOwner = ""
  private var asking = ""
  private var askingOwner = ""
  // the window's frames
  private var frames = 0
  private var slow = 0
  private var worst = 0.0
  private var updates = 0.0
  private var layouts = 0.0
  private var measures = 0.0
  private var draws = 0.0
  private var collected = 0
  private var collectedMs = 0.0
  private var causes: DebugTally = null

  private[debug] def start(): Unit = {
    causes = new DebugTally
    clearFrame()
    clearWindow()
    asking = ""
    askingOwner = ""
  }

  private[debug] def stop(): Unit = causes = null

  /** The frame loop asked for a frame, for `kind` ("wake", "request", "hold"): where from, for the first since the
    * frame began. */
  private[debug] def asked(kind: String): Unit = if (asking.isEmpty) {
    val from = Debug.caller()
    asking = kind + (if (from.nonEmpty) " from " + from else "")
  }

  /** `c` changed, for `why` ("children changed"): the frame it asks for is owed to it, where no component asked
    * before it (an ask with only a place on the stack gives way to it). */
  private[everyui] def because(c: Component, why: String): Unit = if (askingOwner.isEmpty) {
    asking = why
    askingOwner = Debug.owner(c)
  }

  /** A layout pass took `ms`. */
  private[everyui] def laidOut(ms: Double): Unit = layoutMs += ms

  /** `c` was placed (its layout run) in `ms`. */
  private[everyui] def placedOne(c: Component, ms: Double): Unit = {
    placed += 1
    if (ms > heaviestMs || heaviest == null) {
      heaviest = c
      heaviestMs = ms
    }
  }

  /** Words fitted or a size read from the platform, in `ms`. */
  private[everyui] def measured(ms: Double): Unit = measureMs += ms

  /** A frame begins: what asked for it is the first ask since the last began, or else what the loop wants it for. */
  private[everyui] def began(): Unit = {
    // a collection between frames held none
    DebugGc.look()
    if (asking.nonEmpty) {
      cause = asking
      causeOwner = askingOwner
    }
    else {
      causeOwner = ""
      cause = if (Frames.held > 0) "a hold (Frames.hold) x" + Frames.held.toString
        else if (Frames.wants) "the loop's own: " + wanting()
        else if (Frames.owed > 0) "the frames owed after a change"
        else if (!Frames.onDemand) "every frame (the platform runs each one: a Roku's, an Apple TV's loop)"
        else "the platform"
    }
    asking = ""
    askingOwner = ""
  }

  // what wants the loop's frames: a task, the showing screen
  private def wanting(): String = everyui.app.screen.ScreenManager.running.map { m =>
    val screen = m.active().filter(_.needsFrames).map(s => "screen " + s.getClass.getSimpleName).getOrElse("")
    if (everyui.ui.needsFrames) "ui's tasks" + (if (screen.nonEmpty) ", " + screen else "")
    else if (screen.nonEmpty) screen else "a task of the screen manager's"
  }.getOrElse("a task")

  /** The frame begun last ended: `ms` from its start to the next's, `updateMs` of it the app's update. */
  private[everyui] def frame(ms: Double, updateMs: Double): Unit = {
    DebugGc.look()
    // a gap this long is the app having been away, not a frame it drew
    if (ms < 5000.0 && causes != null) {
      val draw = math.max(0.0, ms - updateMs)
      val gc = DebugGc.found > 0.0
      if (gc) {
        collected += 1
        collectedMs += DebugGc.foundMs
      }
      frames += 1
      updates += updateMs
      layouts += layoutMs
      measures += measureMs
      draws += draw
      if (ms > worst) worst = ms
      causes.add(if (causeOwner.nonEmpty) cause + " of " + causeOwner else cause)
      if (ms >= Debug.slowMs) {
        slow += 1
        // what asked for it, else what took longest to place, else the screen it is of
        val owner = if (causeOwner.nonEmpty) causeOwner else if (heaviest != null) Debug.owner(heaviest)
          else Debug.screenOwner()
        Debug.say(DebugCategory.Perf, if (Debug.slowMs > 0.0) "slow frame" else "frame", owner,
          List("ms" -> tenths(ms), "update" -> tenths(updateMs), "layout" -> tenths(layoutMs),
            "measure" -> tenths(measureMs), "draw" -> tenths(draw), "placed" -> placed.toString, "cause" -> cause) ++
            (if (gc) List("gc" -> DebugGc.foundText) else Nil) ++
            (if (heaviest == null) Nil
            else List("heaviest" -> (Debug.owner(heaviest) + " " + tenths(heaviestMs) + "ms"))))
      }
    }
    clearFrame()
  }

  private def clearFrame(): Unit = {
    layoutMs = 0.0
    measureMs = 0.0
    placed = 0
    heaviest = null
    heaviestMs = 0.0
  }

  private def clearWindow(): Unit = {
    frames = 0
    slow = 0
    worst = 0.0
    updates = 0.0
    layouts = 0.0
    measures = 0.0
    draws = 0.0
    collected = 0
    collectedMs = 0.0
    if (causes != null) causes.clear()
  }

  /** How many frames ran in the window under way, for the summary. */
  private[debug] def framesNow: Int = frames

  /** The window's frames, in a line, `seconds` long; none said where none ran. */
  private[debug] def report(seconds: Double): Unit = {
    if (frames > 0) {
      val n = frames.toDouble
      Debug.say(DebugCategory.Perf, "frames", "", List("frames" -> frames.toString, "fps" -> tenths(n / seconds),
        "slow" -> slow.toString, "worst" -> tenths(worst), "update" -> tenths(updates / n),
        "layout" -> tenths(layouts / n), "measure" -> tenths(measures / n), "draw" -> tenths(draws / n),
        "gc" -> (collected.toString + " frames, " + tenths(collectedMs) + "ms"),
        "causes" -> causes.top(4)))
    }
    clearWindow()
  }

  /** The platform's ms now, for a hook's timing. */
  private[everyui] def now(): Double = Platform.ticks()
}

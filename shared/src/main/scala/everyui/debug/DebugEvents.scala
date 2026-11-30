package everyui.debug

import everyui.component.Component
import everyui.perf.FrameLog.tenths
import everyui.task.Frames

/** `Debug`'s wakeups (`DebugCategory.Events`): what wakes the app while it should rest. Each window says the frame
  * loop woken from idle by where it was woken from, the timers asked (`Platform.after`) and the calls posted to the
  * drawing thread (`Platform.later`) by where they were asked, a second each; the platform's own loop where it can
  * say (Qt's events by what each was for, Android's main-thread messages by who sent them); and each motion running
  * (`Component.motion`) that cannot be seen: in no container under `ui`, hidden, or outside a box that clips it or the
  * window (scrolled out of view). A motion set or stopped is said as it is. */
object DebugEvents {
  private var wakes: DebugTally = null
  private var afters: DebugTally = null
  private var laters: DebugTally = null
  private var stepped = 0

  private[debug] def start(): Unit = {
    wakes = new DebugTally
    afters = new DebugTally
    laters = new DebugTally
    stepped = Frames.stepped
    everyui.render.DebugProbe.loop(true)
  }

  private[debug] def stop(): Unit = {
    everyui.render.DebugProbe.loop(false)
    wakes = null
    afters = null
    laters = null
  }

  /** The frame loop woken from idle, for `kind`. */
  private[debug] def woke(kind: String): Unit = {
    val w = wakes
    if (w != null) {
      val from = Debug.caller()
      w.add(kind + (if (from.nonEmpty) " from " + from else ""))
    }
  }

  /** `Platform.after(seconds)` asked: where from (a timer that asks again for itself shows as a steady count). */
  private[everyui] def after(seconds: Double): Unit = if (!Debug.posting) {
    val a = afters
    if (a != null) {
      val from = Debug.caller()
      a.add((if (from.nonEmpty) from else "?") + " in " + tenths(seconds) + "s")
    }
  }

  /** `Platform.later` asked: where from. */
  private[everyui] def later(): Unit = if (!Debug.posting) {
    val l = laters
    if (l != null) {
      val from = Debug.caller()
      l.add(if (from.nonEmpty) from else "?")
    }
  }

  /** How many wakes, timers and posted calls the window under way has had, for the summary. */
  private[debug] def wakeupsNow: Int =
    (if (wakes != null) wakes.total else 0) + (if (afters != null) afters.total else 0) +
      (if (laters != null) laters.total else 0)

  /** `c`'s motion set to `tracks` (Nil: stopped). */
  private[everyui] def motion(c: Component, tracks: List[everyui.motion.Track]): Unit =
    Debug.say(DebugCategory.Events, if (tracks.isEmpty) "motion stopped" else "motion started", Debug.owner(c),
      if (tracks.isEmpty) Nil else List("tracks" -> tracks.map(_.property).mkString(",")))

  /** The window's wakes, `seconds` long. */
  private[debug] def report(seconds: Double): Unit = if (wakes != null) {
    def rate(n: Int): String = tenths(n.toDouble / seconds)
    Debug.say(DebugCategory.Events, "wakeups", "", List("perSecond" -> rate(wakeupsNow),
      "frameWakes" -> rate(wakes.total), "timers" -> rate(afters.total), "posted" -> rate(laters.total)))
    val ran = Frames.stepped - stepped
    stepped = Frames.stepped
    Debug.say(DebugCategory.Events, "frame loop", "", List("ran" -> ran.toString,
      "now" -> (if (Frames.running) "running for " + Frames.streak.toString + " frames" else "idle"),
      "holds" -> Frames.held.toString, "owed" -> Frames.owed.toString,
      "wants" -> Frames.wants.toString, "lost" -> Frames.lost.toString,
      "failed" -> Frames.failed.toString))
    if (!wakes.isEmpty) Debug.say(DebugCategory.Events, "frame loop woken", "", List("by" -> wakes.top(6)))
    if (!afters.isEmpty) Debug.say(DebugCategory.Events, "timers asked", "", List("by" -> afters.top(8)))
    if (!laters.isEmpty) Debug.say(DebugCategory.Events, "calls posted", "", List("by" -> laters.top(6)))
    everyui.render.DebugProbe.loopReport()
      .foreach(l => Debug.say(DebugCategory.Events, "platform loop", "", List("events" -> l)))
    motions()
    rests(seconds)
    wakes.clear()
    afters.clear()
    laters.clear()
  }

  /** `c` gone to rest (`everyui.component.Activity`): what is written to it from now on waits for it to wake. */
  private[everyui] def wentToRest(c: Component, r: everyui.component.Resting): Unit =
    Debug.say(DebugCategory.Events, "rest", Debug.owner(c), List("why" -> r.causes))

  /** `c` woken: the writes, reads and layouts asked of it while it rested, and the pieces of them it catches up now,
    * once each. */
  private[everyui] def wokeFromRest(c: Component, r: everyui.component.Resting): Unit =
    Debug.say(DebugCategory.Events, "woke", Debug.owner(c), List("deferred" -> r.deferred.toString,
      "writes" -> r.props.size.toString, "reads" -> r.measures.size.toString, "layouts" -> r.layouts.size.toString,
      "after" -> (tenths((everyui.render.Platform.ticks() - r.since) / 1000.0) + "s")))

  /** Each subtree at rest, with what was asked of it in the window (`seconds` long): work for what nobody sees, which a
    * poll or a feed the app left running out of sight keeps asking for. The busiest twenty, and how many in all. */
  private def rests(seconds: Double): Unit = {
    val resting = everyui.component.Activity.restingNow
    if (resting.nonEmpty) {
      var total = 0
      val counted = resting.map { r =>
        val n = r.deferred - r.reported
        r.reported = r.deferred
        total += n
        (r, n)
      }.sortBy(-_._2)
      counted.take(20).foreach { case (r, n) =>
        Debug.say(DebugCategory.Events, "at rest", Debug.owner(r.root), List("why" -> r.causes,
          "deferred" -> n.toString, "perSecond" -> tenths(n.toDouble / seconds), "owed" -> r.owed.toString,
          "since" -> (tenths((everyui.render.Platform.ticks() - r.since) / 1000.0) + "s")))
      }
      Debug.say(DebugCategory.Events, "resting", "", List("subtrees" -> resting.size.toString,
        "deferred" -> total.toString, "perSecond" -> tenths(total.toDouble / seconds)))
    }
  }

  /** Each component under `ui` with a motion of its own, and of those each that cannot be seen, said with why. Walked
    * with a list rather than by recursion (a Roku's stack is small). */
  private def motions(): Unit = {
    var pending: List[Component] = List(everyui.ui)
    var running = 0
    var unseen = 0
    while (pending.nonEmpty) {
      val c = pending.head
      pending = pending.tail
      if (c.hasMotion) {
        running += 1
        val why = hidden(c)
        if (why.nonEmpty) {
          unseen += 1
          if (unseen <= 20) Debug.say(DebugCategory.Events, "motion off-screen", Debug.owner(c), List("why" -> why))
        }
      }
      pending = c.childComponents.toList ++ pending
    }
    if (running > 0) Debug.say(DebugCategory.Events, "motions", "", List("running" -> running.toString,
      "unseen" -> unseen.toString))
  }

  /** Why `c` cannot be seen, or "" where it can: a box it is in (or it) hidden, or it outside a box that clips it, or
    * outside the window. Its box is where its own place puts it, without what its motion moves it by. */
  private[everyui] def hidden(c: Component): String = {
    val left = c.absoluteLeft
    val top = c.absoluteTop
    val right = left + c.size.width()
    val bottom = top + c.size.height()
    var why = ""
    var at: Option[Component] = Some(c)
    var rooted = false
    while (at.nonEmpty && why.isEmpty) {
      val box = at.get
      if (!box.notHidden) why = "hidden: " + (if (box eq c) "itself" else box.getClass.getSimpleName)
      else if ((box ne c) && box.clips) {
        val bl = box.absoluteLeft
        val bt = box.absoluteTop
        if (right <= bl || left >= bl + box.size.width() || bottom <= bt || top >= bt + box.size.height())
          why = "outside " + box.getClass.getSimpleName + ", which clips it (scrolled out of view)"
      }
      if (box eq everyui.ui) rooted = true
      at = box.parent()
    }
    if (why.nonEmpty) why
    else if (!rooted) "in no container under ui (taken out, not disposed of)"
    else if (right <= 0.0 || bottom <= 0.0 || left >= everyui.ui.size.width() || top >= everyui.ui.size.height())
      "outside the window"
    else ""
  }
}

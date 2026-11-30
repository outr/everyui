package everyui.component

import everyui.component.feature.{ContainerFeature, MeasuredFeature}
import everyui.component.types.Prop
import everyui.layout.LayoutPass
import everyui.render.Platform
import everyui.seam.{Policy, Signal}

/** What is shown and what is only kept: a component is active (`Component.isActive`) while it is actually on the
  * screen, and what is kept out of sight rests, its updates waiting to be drawn once, as it comes back.
  *
  * Out of sight are: a tab not in front in its group (`TabGroups`), what is hidden and takes no room (`visible` off
  * with `collapses` on: a closed `SectionCard`'s rows; a folded `StackedPane`'s content), a screen left and kept for
  * Back (`UIScreen`), and everything while the window is away (minimised, the page hidden, another app in front); and,
  * for `isActive`, anything hidden (`visible` off) or in no window too.
  *
  * What rests is neither laid out, measured nor drawn: a property written to it or anything under it (words, colours,
  * a place; not `visible`) is kept as written and not handed to the platform, a container's children changed or asked
  * to be laid out are noted, and a size to be read is noted; each once, however often it changes. As it comes back, before it is
  * drawn, each property is written out once with its latest value, what was noted is measured, and everything is laid
  * out in one pass, so it shows its latest state at once and never a stale frame. What is hidden but takes its room is
  * not put to rest (its size is part of the layout of what is shown), and nor is a player or a web page (`VideoView`,
  * `AudioPlayer`, `WebView`), whose writes are commands. A size read of what rests is as it was when it went to rest:
  * `catchUp` brings it up to date first, where a size or a node is needed.
  *
  * The app follows `isActive` to stop its own work while what it feeds is out of sight:
  * {{{
  *   panel.activeEvery(3.0)(refresh())                // polls every 3 s while shown, at once as it is shown again
  *   panel.whileActive(() => feed.subscribe(update)) // subscribed while shown; what it returns ends it
  *   panel.isActive.attach(on => if (on) refresh())
  * }}}
  *
  * The seams: `defaults.rests` says which causes put things to rest (`Rests`), and `changes` says each subtree going to
  * rest and waking, an app's intercept keeping one live (`Handled.Yes` as it goes to rest). `--debug=events` says each
  * subtree at rest with what was asked of it meanwhile, and what it caught up as it woke. */
object Activity {
  /** The app's values. */
  object defaults {
    /** Which causes put what they hide to rest: every one (`Rests()`). A change applies to what is hidden already. */
    val rests: Policy[Rests] = new Policy[Rests](Rests())
  }

  /** Each subtree going to rest (`RestChange.resting`) and waking. The app's intercept is asked as one goes to rest:
    * `Handled.Yes` keeps it up to date while it is out of sight (it is still not `isActive`). */
  val changes: Signal[RestChange] = new Signal[RestChange]

  // every component out of sight (`hide`), at rest or not, the newest first, and how many have come back since the list
  // was last swept
  private var hiddenRoots: List[Resting] = Nil
  private var cameBack: Int = 0
  // what `catchUp` brings up to date, while it does
  private var lifted: Component = null

  defaults.rests.attach(_ => hiddenRoots.foreach(r => if (!r.gone) settle(r)))

  /** `c`, and all it holds, out of sight for `cause` (`on`), or no longer: what keeps it out of sight for any cause
    * puts it to rest, where `defaults.rests` allows. Said again as it is already, nothing changes. */
  def hide(c: Component, cause: RestCause, on: Boolean): Unit = {
    val r = c.restState
    if (on) {
      if (r == null) {
        if (!c.takenApart) {
          val made = new Resting(c)
          made.set(cause, true)
          c.restState = made
          hiddenRoots = made :: hiddenRoots
          settle(made)
          if (c.activeBelow) recheck(c)
        }
      }
      else if (!r.has(cause)) {
        r.set(cause, true)
        settle(r)
      }
    }
    else if (r != null && r.has(cause)) {
      r.set(cause, false)
      if (r.none) {
        c.restState = null
        if (r.defers) stop(r, cause)
        letGo(r)
        if (c.activeBelow) recheck(c)
      }
      else settle(r)
    }
  }

  /** Whether `c` is out of sight for `cause` (`hide`). */
  def hidden(c: Component, cause: RestCause): Boolean = c.restState != null && c.restState.has(cause)

  /** Whether `c` is at rest now: under something at rest, or at rest itself. */
  def isResting(c: Component): Boolean = restsNow(c)

  /** What under `c` (and `c`) rests brought up to date now, though it stays at rest: what was written to it written
    * out, what it owes measured and laid out, so its sizes and its nodes are as they would be on the screen. What is
    * written to it after waits again. */
  def catchUp(c: Component): Unit =
    if (restsNow(c) || hiddenRoots.exists(r => r.defers && r.root != null && within(r.root, c))) {
      val was = lifted
      lifted = c
      try LayoutPass.batch {
        val inside = hiddenRoots.filter(r => r.defers && r.root != null && (within(r.root, c) || within(c, r.root)))
        inside.foreach(r => place(r, now = true))
      } finally lifted = was
    }

  // ---- what a component asks of it: cheap where nothing rests ----

  /** Whether `c` rests: under something at rest, or at rest itself, so what is written to it waits, and it is neither
    * laid out nor measured. */
  private[everyui] def restsNow(c: Component): Boolean = {
    val r = restOf(c)
    r != null && r.defers && (lifted == null || !within(c, lifted))
  }

  // what `c`'s owed layout and reads go to: its own rest, where it rests itself, else what it is under
  private def restOf(c: Component): Resting =
    if (c.restState != null && c.restState.defers) c.restState else c.restsUnder

  /** `p` written while its owner rests: kept, to be written out as it wakes. */
  private[everyui] def defer(p: Prop[?]): Unit = {
    val r = restOf(p.owner)
    r.deferred += 1
    owePropTo(r, p)
  }

  private def owePropTo(r: Resting, p: Prop[?]): Unit = if (!p.owed) {
    p.markOwed(true)
    r.props = p :: r.props
    owe(r)
  }

  /** `m`'s size to be read once what it is in wakes. */
  private[everyui] def oweMeasure(m: MeasuredFeature): Unit = {
    val r = restOf(m.component)
    r.deferred += 1
    oweMeasureTo(r, m)
  }

  private def oweMeasureTo(r: Resting, m: MeasuredFeature): Unit = if (!m.owedRead) {
    m.owedRead = true
    r.measures = m :: r.measures
    owe(r)
  }

  /** `c` to be laid out once it wakes. */
  private[everyui] def oweLayout(c: Container): Unit = {
    val r = restOf(c)
    r.deferred += 1
    oweLayoutTo(r, c)
  }

  // (marked by the layout pass's own flag: what rests is never in its list)
  private def oweLayoutTo(r: Resting, c: Container): Unit = if (!c.layoutPending) {
    c.layoutPending = true
    r.layouts = c :: r.layouts
    owe(r)
  }

  /** `c`'s children changed while it rests: they are measured, and it is laid out, once it wakes. */
  private[everyui] def oweChildren(c: Component): Unit = c.asContainer.foreach { box =>
    oweLayout(box)
    val r = restOf(box)
    if (!r.regrown.exists(_ eq box)) r.regrown = box :: r.regrown
  }

  // one more owed; past the mark, what is owed to components taken apart since is let go (a panel built again every few
  // seconds out of sight takes apart what it made, and must not be held by what it owed)
  private def owe(r: Resting): Unit = {
    r.owed += 1
    if (r.owed >= r.sweepAt) {
      r.props = r.props.filter(p => !p.owner.takenApart || {
        p.markOwed(false)
        false
      })
      r.measures = r.measures.filter(m => !m.component.takenApart || {
        m.owedRead = false
        false
      })
      r.layouts = r.layouts.filter(c => !c.takenApart || {
        c.layoutPending = false
        false
      })
      r.regrown = r.regrown.filterNot(_.takenApart)
      r.owed = r.props.size + r.measures.size + r.layouts.size
      r.sweepAt = math.max(64, r.owed * 2)
    }
  }

  /** `added` put in `container`: each under what `container` is under from now on, rest or none, and what it owed
    * elsewhere written out or owed here. Nothing where neither rests. */
  private[everyui] def joined(added: Vector[Component], container: Component): Unit = {
    val to = live(restOf(container))
    var i = 0
    while (i < added.length) {
      val k = added(i)
      if (!(k.restsUnder eq to)) {
        val from = k.restsUnder
        k.restsUnder = to
        if (k.restState == null || !k.restState.defers) assignBelow(k, to)
        if (from != null) place(from, now = false)
      }
      i += 1
    }
  }

  /** `c` taken apart: what kept it out of sight, and what it owed, let go, unread and unplaced (what it holds is taken
    * apart after it); only what was written to one taken out of it before, and kept, is written out. */
  private[everyui] def disposed(c: Component): Unit = {
    val r = c.restState
    if (r != null) {
      c.restState = null
      r.defers = false
      val props = r.props.reverse
      r.measures.foreach(_.owedRead = false)
      r.layouts.foreach(_.layoutPending = false)
      r.props = Nil
      r.measures = Nil
      r.layouts = Nil
      r.regrown = Nil
      r.owed = 0
      props.foreach { p =>
        p.markOwed(false)
        if (!p.owner.takenApart && !within(p.owner, c)) p.writeOwed()
      }
      letGo(r)
    }
    c.restsUnder = null
  }

  // ---- going to rest and waking ----

  // `r` at rest where one of its causes puts it there and the app does not keep it live, and woken where none does
  private def settle(r: Resting): Unit = r.restingBy(defaults.rests()) match {
    case Some(cause) => if (!r.defers) changes.emit(RestChange(r.root, cause, true))(_ => start(r))
    case None => if (r.defers) stop(r, r.first)
  }

  private def start(r: Resting): Unit = {
    val root = r.root
    r.defers = true
    r.deferred = 0
    r.reported = 0
    r.since = Platform.ticks()
    assignBelow(root, r)
    // what was owed to something it is under, from what is now under it, owed to it
    if (root.restsUnder != null) place(root.restsUnder, now = false)
    if (everyui.debug.Debug.events) everyui.debug.DebugEvents.wentToRest(root, r)
  }

  private def stop(r: Resting, cause: RestCause): Unit = {
    val root = r.root
    r.defers = false
    assignBelow(root, live(root.restsUnder))
    if (everyui.debug.Debug.events) everyui.debug.DebugEvents.wokeFromRest(root, r)
    place(r, now = false)
    changes @= RestChange(root, cause, false)
  }

  // what is out of sight no more forgotten, and the list swept once many have come back
  private def letGo(r: Resting): Unit = {
    r.gone = true
    r.root = null
    cameBack += 1
    if (cameBack > 64) {
      cameBack = 0
      hiddenRoots = hiddenRoots.filterNot(_.gone)
    }
  }

  /** Every component under `c` (not `c`) under `to` from now on: a rest, or none. Not below what rests itself, whose
    * own holds what is under it. Walked with a list rather than by recursion (a Roku's stack is small). */
  private def assignBelow(c: Component, to: Resting): Unit = {
    var pending: List[Component] = c.childComponents.toList
    while (pending.nonEmpty) {
      val k = pending.head
      pending = pending.tail
      k.restsUnder = to
      if (k.restState == null || !k.restState.defers) pending = k.childComponents.toList ::: pending
    }
  }

  /** What `r` owes, each piece written out, measured or laid out where what it is for no longer rests (now, where
    * `now`, rather than with the turn's reads: `catchUp`), and owed again where it still does; laid out in one pass. */
  private def place(r: Resting, now: Boolean): Unit = if (r.owed > 0 || r.regrown.nonEmpty) LayoutPass.batch {
    val props = r.props.reverse
    val measures = r.measures.reverse
    val layouts = r.layouts.reverse
    val regrown = r.regrown
    r.props = Nil
    r.measures = Nil
    r.layouts = Nil
    r.regrown = Nil
    r.owed = 0
    props.foreach { p =>
      p.markOwed(false)
      if (!p.owner.takenApart) {
        if (restsNow(p.owner)) owePropTo(restOf(p.owner), p) else p.writeOwed()
      }
    }
    measures.foreach { m =>
      m.owedRead = false
      val c = m.component
      if (!c.takenApart) {
        if (restsNow(c)) oweMeasureTo(restOf(c), m) else if (now) m.readNow() else m.refresh()
      }
    }
    // the containers whose children changed first, their children measured (one already waiting for the layout pass
    // is not among `layouts`), then the rest laid out
    regrown.reverse.foreach { box =>
      if (!box.takenApart) {
        if (restsNow(box)) oweChildren(box)
        else {
          ContainerFeature.measureUnder(box.children().toList)
          if (now) box.measured.readNow() else box.measured.refresh()
          box.layoutFor("woke")
        }
      }
    }
    layouts.foreach { box =>
      box.layoutPending = false
      if (!box.takenApart) {
        if (restsNow(box)) oweLayoutTo(restOf(box), box) else box.layoutFor("woke")
      }
    }
  }

  // ---- active ----

  /** Whether `c` is on the screen: in a window, neither it nor anything it is in hidden (`visible`) or out of sight
    * (`hide`), and the window not away. Read without following anything. */
  private[everyui] def activeOf(c: Component): Boolean = {
    var at = c
    var shown = true
    var rooted = false
    while (shown && at != null) {
      if (!at.shownNow || at.restState != null) shown = false
      else {
        if (at.windowRoot) rooted = true
        at = parentOf(at)
      }
    }
    shown && rooted
  }

  /** `c` and each container it is in marked as having something under it that follows `active`, up to one marked. */
  private[everyui] def watchAbove(c: Component): Unit = {
    var at = c
    while (at != null && !at.activeBelow) {
      at.activeBelow = true
      at = parentOf(at)
    }
  }

  /** `active` worked out again for what under `root` (and `root`) follows it, walking only what is marked, and told
    * once the walk is done; the marks of what follows nothing any more let go, the deepest first. */
  private[everyui] def recheck(root: Component): Unit = if (root.activeBelow) {
    var order: List[Component] = Nil
    var changed: List[(Component, Boolean)] = Nil
    var pending: List[Component] = List(root)
    var states: List[Boolean] = List(activeOf(root))
    while (pending.nonEmpty) {
      val c = pending.head
      val on = states.head
      pending = pending.tail
      states = states.tail
      order = c :: order
      if (c.activeNow != null && c.activeNow.get != on) changed = (c, on) :: changed
      c.childComponents.foreach { k =>
        if (k.activeBelow) {
          pending = k :: pending
          states = (on && k.shownNow && k.restState == null) :: states
        }
      }
    }
    order.foreach(c => c.activeBelow = c.activeNow != null || c.childComponents.exists(_.activeBelow))
    changed.reverse.foreach { case (c, on) => if (!c.takenApart) c.activeNow @= on }
  }

  /** `start` run each time `c` becomes active, and from now if it is, and what it returns each time it stops being
    * active, as `c` is taken apart, or as what this returns is called. */
  private[everyui] def whileActive(c: Component, start: () => (() => Unit)): () => Unit = {
    var stop: () => Unit = null
    var ended = false
    def turn(on: Boolean): Unit = if (!ended) {
      if (on && stop == null) stop = start()
      else if (!on && stop != null) {
        val s = stop
        stop = null
        s()
      }
    }
    val heard = c.isActive.attach(on => turn(on))
    turn(c.isActive.get)
    val end = () => if (!ended) {
      turn(false)
      ended = true
      c.isActive.reactions -= heard
    }
    c.onDispose(end)
    end
  }

  /** `f` every `seconds` while `c` is active: the first a period after it starts, and none while it is not; one that
    * fell due while it was not runs as it is active again, and the next a period after it. What it returns stops it. */
  private[everyui] def every(c: Component, seconds: Double, f: () => Unit): () => Unit = {
    val period = seconds * 1000.0
    var last = Platform.ticks()
    whileActive(c, () => {
      var on = true
      def next(wait: Double): Unit = Platform.after(math.max(0.0, wait) / 1000.0, () => if (on && !c.takenApart) {
        last = Platform.ticks()
        f()
        next(period)
      })
      val since = Platform.ticks() - last
      if (since >= period) {
        last = Platform.ticks()
        f()
        next(period)
      }
      else next(period - since)
      () => on = false
    })
  }

  // the container `c` is in, or null, read without following it
  private def parentOf(c: Component): Component = c.parent.get match {
    case Some(p) => p
    case None => null
  }

  // `r` where it is at rest, else null: what is under something that has woken is under nothing
  private def live(r: Resting): Resting = if (r != null && r.defers) r else null

  /** Whether `c` is `root` or in it. */
  private def within(c: Component, root: Component): Boolean = {
    var at = c
    var found = false
    while (!found && at != null) {
      found = at eq root
      at = parentOf(at)
    }
    found
  }

  /** What is at rest now, for `--debug=events`. */
  private[everyui] def restingNow: List[Resting] = hiddenRoots.filter(r => r.defers && !r.gone)
}

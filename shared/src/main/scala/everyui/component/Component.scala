package everyui.component

import reactify.*
import everyui.{Color, Gradient, Shadow}
import everyui.component.feature.{MeasuredFeature, PositionFeature, SizeFeature}
import everyui.component.types.{Live, Plain, Prop, Semantics, WhiteSpace}
import everyui.event.{Events, Key, KeyEvent}
import everyui.focus.Focus
import everyui.motion.Track
import everyui.perf.Quality
import everyui.render.RenderNode

/** youi's `Component`, with the DOM element replaced by a [[RenderNode]] — which each backend supplies — so the
  * same Props and features run over a DOM element or a SceneGraph node. */
class Component(val node: RenderNode) {
  /** For diagnostics (a tree dump): what this is, and what it contains. */
  def kind: String = "Component"
  def childComponents: Vector[Component] = Vector.empty
  /** Done with for good: taken apart, so what it held can be let go. A binding to something that lives on (a theme's
    * colour, the language) holds the component it sets, and through each parent it held everything above it, and so
    * everything below that: a screensaver's scenes, each with its pictures, piled up until a Roku closed the channel
    * for its memory. Taken apart, such a binding holds only its own piece. A container takes its children apart too,
    * and a player lets its player go. Nothing is to be shown again once it is disposed of. */
  def dispose(): Unit = if (!takenApart) {
    takenApart = true
    Component.gone(this)
    if (restState != null || restsUnder != null) Activity.disposed(this)
    val undo = cleanups
    cleanups = Nil
    undo.foreach(f => f())
    // what moves on its own stops: a Roku runs it on the node, which is not coming back
    if (motionRuns) runMotion(false, Nil)
    // each property bound to something (`color := Theme.text()`) stops listening to it, so what it is bound to no
    // longer holds it; and the size, which a screen binds to its host's
    var i = ownedCount
    while (i > 0) {
      i -= 1
      Component.unbind(owned(i))
    }
    size.unbind()
    // taken off the screen as it is taken apart: a focus on it moves on to what is there in its place, and the
    // containers it was in no longer remember the focus on it
    parent().foreach { p =>
      leaves(p, p.childComponents.indexWhere(_ eq this))
      everyui.component.feature.ContainerFeature.forget(p, this)
      parent @= None
      Focus.offScreen()
    }
    // and the backend lets its node go, where something there is the program's alone to free (a widget the Qt
    // backend made); a no-op where the platform's collector frees what is no longer held
    node.dispose()
  }

  /** Whether this has been taken apart (`dispose`): taking it apart again does nothing. */
  private[everyui] var takenApart: Boolean = false
  /** The kind it is counted under in `Component.liveByKind`, "" where it is not counted. */
  private[everyui] var countedAs: String = ""
  /** Whether it is kept out of every container on purpose for a while (`Component.heldAside`): not warned of. */
  private[everyui] var keptAside: Boolean = false
  /** Whether it goes on where what it is in is taken apart and made again (`CarriedOver`), and how often it was parted
    * from a container or asked for since. */
  private[everyui] var carried: Boolean = false
  private[everyui] var carriedParks: Int = 0

  /** What to undo when this is disposed of: a reaction it put on something that lives on, above all. */
  private var cleanups: List[() => Unit] = Nil
  def onDispose(f: () => Unit): Unit = cleanups = f :: cleanups

  /** `f` on each change of `to`, until this is disposed of: `to` usually lives on (the focus, the theme, the clock),
    * and a reaction left on it held this, and everything reachable from it, for as long as the app ran. */
  def follow[T](to: Reactive[T], f: T => Unit): Unit = {
    val reaction = to.attach(f)
    onDispose(() => to.reactions -= reaction)
  }

  /** `view`, one this made, disposed of with this where it is in no container then: one made for a place it may never
    * be put in (shown on one branch alone, held aside while another stands in for it, taken out and kept) is reached by
    * no container's dispose, and a binding of its to something that lives on (`color := Theme.text()`) held it, and
    * through it this and all this holds, for as long as that lived. One in a container then is taken apart with it, and
    * one disposed of already is passed by. */
  def ownView[C <: Component](view: C): C = {
    onDispose(() => if (view.parent().isEmpty) view.dispose())
    view
  }

  /** The properties made for this component so far (a lazy one is made on first use), for `dispose` to unbind: an
    * array grown as it fills, the newest last, where a list cost a cell for each. */
  private var owned: Array[Val[?]] = null
  private var ownedCount: Int = 0
  def own[V <: Val[?]](v: V): V = {
    // a property knows what it is of, to wait while that is at rest (`Activity`): not a player's, whose writes are
    // commands
    v match {
      case p: everyui.component.types.Prop[?] => if (!writesWhileResting) p.owner = this
      case _ => ()
    }
    if (owned == null) owned = new Array[Val[?]](8)
    else if (ownedCount == owned.length) {
      val more = new Array[Val[?]](owned.length * 2)
      var i = 0
      while (i < ownedCount) {
        more(i) = owned(i)
        i += 1
      }
      owned = more
    }
    owned(ownedCount) = v
    ownedCount += 1
    v
  }
  /** Ask for this to be laid out again: a container asks the layout pass (`LayoutPass`); anything else has nothing
    * to lay out. */
  def requestLayout(): Unit = ()

  /** The children of this changed (ContainerFeature): a container follows what came and what went. */
  private[everyui] def childListChanged(added: Vector[Component], removed: Vector[Component]): Unit = ()
  /** Just before the node's size is read (MeasuredFeature): what could not be measured until now (words cut short to
    * fit, made off the page) is made ready to be. */
  private[everyui] def beforeRead(): Unit = ()
  /** Just after the node's size is read (MeasuredFeature): what was put back for the read is drawn as it was (words
    * scrambled in, `everyui.motion.Reveal`, measured as their real words and drawn scrambled again). */
  private[everyui] def afterRead(): Unit = ()
  /** The room `words`, a child of this, have in their box (`TextView.textOverflow`), telling them what to watch to
    * look again (`TextView.watchesRoom`). Only a container holds anything: 0, for no limit. */
  private[everyui] def roomOf(words: TextView): Double = 0.0
  /** This, where it is a container: what holds others (the Roku tells a class by its methods, not its type). */
  private[everyui] def asContainer: Option[Container] = None
  /** Whether it draws a bar of its own down the side its lines end on, which the bar of a scroll it is in stands clear
    * of (`ScrollContainer`): a scroll that goes down, a list, a box of lines, while it has more than shows. */
  private[everyui] def barDown: Boolean = false
  /** This was put in a container, or taken out of one (ContainerFeature), and its width measured again
    * (MeasuredFeature): words look at their box again then. */
  private[everyui] def containerChanged(): Unit = ()
  private[everyui] def widthRemeasured(): Unit = ()
  /** Its width changed (`size.width`, as it is written out), and its size was read again as it was measured
    * (`MeasuredFeature`, as `measure` fires): words fit themselves to it again. */
  private[everyui] def widthHeard(): Unit = ()
  private[everyui] def measureHeard(): Unit = ()
  /** How much narrower this is drawn than it would be whole, for words in it cut short to their box: what comes before
    * it in a row is kept to the room it leaves whole, so the two are not each cut for the other. */
  private[everyui] def boxShrunk: Double = 0.0
  /** What the containers this is in follow of it. */
  private[component] var containerWatches: List[ChildWatch] = Nil
  /** A mark for a pass over lists of components (ContainerFeature), cleared by the pass that set it. */
  private[everyui] var listMark: Boolean = false
  /** The width of the container this was last taken out of, as it was then, while it is out of every container; -1
    * where it is in one, or has never been. Put back where the room is as wide, a kept view is not measured again
    * (ContainerFeature): what it holds measures as it did. */
  private[everyui] var leftWidth: Double = -1.0
  /** Whether a size of this, or of something in it, was read while it was out of the page, since it was last put back
    * (MeasuredFeature.wasRead): what a kept view put back reads again, and nothing else. */
  private[everyui] var readAwayBelow: Boolean = false

  lazy val measure: Trigger = Trigger()
  lazy val measured: MeasuredFeature = new MeasuredFeature(this)
  val size: SizeFeature = new SizeFeature(this)
  // told to the screen being made, if one is (Component.making), so it can take this apart with it
  Component.making().foreach(f => f(this))
  // and to a bound list rendering, if one is (ContainerFeature.bind), so it can take apart what its render made
  if (Component.rendering(0)) Component.rendered(0) = this :: Component.rendered(0)
  // and counted (`Component.live`)
  Component.made(this)
  lazy val position: PositionFeature = new PositionFeature(this)

  // whether it cuts what it holds to a box of its own (`clipTo`, a container's `clipsToBox`): what runs past it is cut,
  // not past the screen (`Access`'s reflow)
  private[everyui] var clips: Boolean = false
  /** What it holds cut to `width` by `height` from its top left, as a scroll's or a list's box is. */
  private[everyui] def clipTo(width: Double, height: Double): Unit = {
    clips = true
    node.setClip(width, height)
  }

  // whether `visible` has been made: one never made is shown, and a look at whether it is need not make it
  private var visibleMade = false
  /** Whether the scroll or the list it is in has it out of its view, and so not drawn, whatever `visible` says
    * (`scrollOut`). Never on the web, where the page hides it (`RenderNode.setCulled`). */
  private[everyui] var scrolledOut: Boolean = false
  /** Whether it is drawn: neither hidden by the app (`visible`) nor out of its scroll's view (`scrolledOut`). */
  private[everyui] def notHidden: Boolean = saidShown && !scrolledOut
  /** Whether it is drawn (`notHidden`), read without following it. */
  private[everyui] def shownNow: Boolean = !scrolledOut && (!visibleMade || visible.get)
  /** Whether the app has it shown (`visible`), in its scroll's view or out of it. */
  private[everyui] def saidShown: Boolean = !visibleMade || visible()
  /** Whether the platform draws this at all. A component that is not shown keeps its place and its size: it is out of
    * sight, not out of the layout. The app's to say: a scroll or a list draws no child out of its view, and leaves this
    * as it is, so what is hidden stays hidden as it comes into view (`isActive` says whether it is on the screen). */
  lazy val visible: Prop[Boolean] = {
    visibleMade = true
    val shown = own(new Prop[Boolean](true, v => {
      // (out of its scroll's view it is not drawn, shown or hidden)
      if (!scrolledOut) node.setVisible(v)
      if (collapsesMade) {
        roomChanged()
        Activity.hide(this, RestCause.Hidden, roomless)
      }
      if (!scrolledOut) {
        shownTurned()
        parent.get.flatMap(_.parent.get).foreach {
          case s: ScrollContainer => s.shownByApp(this, v)
          case _ => ()
        }
      }
    }))
    // written out at once, at rest or not: whether it shows is what puts it to rest, and wakes it (`Activity`)
    shown.owner = null
    shown
  }

  /** Out of the view of the scroll or the list it is in (`out`), and so not drawn though it keeps its place and its
    * size, or back in it: drawn then where the app has it shown. `visible` is left to the app, and not made for it. */
  private[everyui] def scrollOut(out: Boolean): Unit = if (out != scrolledOut) {
    scrolledOut = out
    // (what the app hid is not drawn either way)
    if (!visibleMade || visible.get) {
      node.setVisible(!out)
      shownTurned()
      everyui.task.Frames.wake()
    }
  }

  // drawn now, or no longer, by the app's word or its scroll's: what goes by it told
  private def shownTurned(): Unit = {
    val on = shownNow
    if (showingMade != null && showingMade.get != on) showingMade @= on
    shownChanged()
    if (activeBelow) Activity.recheck(this)
    everyui.access.LiveRegions.changed()
  }
  /** It is drawn now, or no longer (`notHidden`): words look at their box again then. */
  private[everyui] def shownChanged(): Unit = ()

  /** Whether it is drawn (`notHidden`), to be followed (`OnScreen`, a tip): made once something asks. */
  private[everyui] def showingNow: Val[Boolean] = {
    if (showingMade == null) showingMade = own(Plain[Boolean](shownNow))
    showingMade
  }
  private var showingMade: Var[Boolean] = null

  /** Whether, while it is hidden (`visible` false), it is still laid out where the platform would otherwise drop its
    * layout (the web, which lays out nothing under `display: none`): what is hidden only to be measured, and measured
    * again as its words change (a clock's), is then read where it is, rather than laid out afresh for each read and
    * dropped again. It is drawn no more for it, takes no pointer, adds nothing to a scroll and is passed over by a
    * screen reader. Off by default; elsewhere what is hidden is laid out already, and it changes nothing. */
  lazy val laidOutHidden: Prop[Boolean] = own(new Prop[Boolean](false, k => node.setLaidOutHidden(k)))

  private var collapsesMade = false
  /** Whether, while it is hidden (`visible` false), it takes no room either: left out of its column, row or flow and
    * out of its container's size, as a child with no size is, and back in its place as it is shown again. Off by
    * default, so a hidden child keeps its place, as something that comes and goes (a spinner, a badge) wants; on, a
    * form's field shown only later leaves no gap until it is. */
  lazy val collapses: Var[Boolean] = {
    collapsesMade = true
    val v = own(Plain[Boolean](false))
    v.attach { _ =>
      roomChanged()
      Activity.hide(this, RestCause.Hidden, roomless)
    }
    v
  }

  /** Whether it takes no room now: hidden by the app, and collapsing while hidden. Out of its scroll's view alone, it
    * keeps its room. */
  private[everyui] def roomless: Boolean = collapsesMade && collapses() && !saidShown

  // the containers it is in told its room changed, as a change of size tells them
  private def roomChanged(): Unit = containerWatches.foreach(w => w.container.childWatched(w, true))

  // whether `opacity` has been made: one never made is solid, and a look at whether it is need not make it
  private var opacityMade = false
  /** Whether it is drawn too faint to see or to take a touch (a platform's hit test passes it by), as the drive
    * reads the screen (Drive.hit). */
  private[everyui] def tooFaint: Boolean = opacityMade && opacity() < 0.01
  /** How opaque it is drawn, with all it holds: 1.0 is solid, 0.0 unseen (but still there, unlike `visible`). */
  lazy val opacity: Prop[Double] = {
    opacityMade = true
    own(new Prop[Double](1.0, o => node.setOpacity(o)))
  }
  /** Whether anything listens to the pointer on it (PointerEvents), as a platform's hit test asks of a view. */
  private[everyui] var hearsPointer: Boolean = false

  /** Drawn larger or smaller about its own centre, its place and its size unchanged — what a card does under the
    * focus. 1.0 is its own size. */
  lazy val scale: Prop[Double] = own(new Prop[Double](1.0, s => node.setScale(s)))

  /** Drawn once into a picture of its own and reused while it does not change: what sits over something that moves
    * (particles) is then not drawn again every frame. Where the platform keeps no such pictures, nothing changes. */
  lazy val cached: Prop[Boolean] = own(new Prop[Boolean](false, c => node.setCached(c)))

  /** Properties moving on their own, run by the platform (see everyui.motion.Track): setting them replaces what was
    * moving, and Nil stops it. What a motion taken away or replaced moved is drawn as the component has it again (its
    * own `rotation`, `scale`, `opacity` and place), wherever in its cycle it stood, on every platform. The platform runs
    * it only while the component is in a window (`Component.inWindow`): one set on a component not yet put there (a
    * spinner in a row a list builds) starts as it is put there, and one taken out stops with it, to start again as it
    * comes back. */
  lazy val motion: Prop[List[Track]] = own(new Prop[List[Track]](Nil, t => {
    ownMotion = t.nonEmpty
    // (the containers it is in walked as a motion is set, which a value's function making it does: none of them a
    // dependency of the value)
    Val.untracked {
      if (ownMotion) Component.motionAbove(this)
      runMotion(Component.inWindow(this), t)
    }
  }))
  private var ownMotion = false
  // whether the platform runs its motion now
  private var motionRuns = false
  /** Whether it, or something under it, has had a motion of its own: what a container walks as what it holds comes into
    * a window or leaves it (`Component.showMotions`), and only that. */
  private[everyui] var motionBelow = false
  /** Whether it is the top of a window: the root (`everyui.ui`), a tray's popover. What is under one is in a window,
    * and what is under none is detached. */
  private[everyui] var windowRoot = false
  /** Whether it is laid out to the window's edge, past the screen the app is laid out in (`ScreenManager.backdrop` on a
    * phone, behind its bars), so that it runs past the screen is no fault (`Access`). */
  private[everyui] var pastScreen = false

  /** Whether it is on the screen now: in a window, neither it nor anything it is in hidden (`visible`) or kept out of
    * sight (a tab not in front, a closed card's rows, a folded pane, a screen left for another: `Activity`), and the
    * window not away (minimised, the page hidden). Worked out once something asks, and from then on only as one of
    * those changes. An app's polls and timers for what this shows follow it (`whileActive`, `activeEvery`). */
  def isActive: Val[Boolean] = {
    if (activeNow == null) {
      activeNow = own(Plain[Boolean](Activity.activeOf(this)))
      Activity.watchAbove(this)
    }
    activeNow
  }
  // `isActive`, once made (a field of its own rather than a lazy one, which cost another)
  private[everyui] var activeNow: Var[Boolean] = null
  /** Whether it, or something under it, follows `isActive`: what is walked as what may change it changes. */
  private[everyui] var activeBelow: Boolean = false
  /** Where it is kept out of sight itself (`Activity.hide`), why, and what it owes while it rests; null where it is
    * not. */
  private[everyui] var restState: Resting = null
  /** The nearest component above it at rest (`Activity`), whose rest holds what is written to it meanwhile; null where
    * there is none. */
  private[everyui] var restsUnder: Resting = null
  /** Whether what is written to its properties goes to the platform at once, at rest or not: a player's and a web
    * page's, whose writes are commands (play, pause, load). */
  private[everyui] def writesWhileResting: Boolean = false

  /** `start` run each time this becomes active (`isActive`), and at once if it is, and what it returns run each time
    * it stops being active, and as it is taken apart: a feed subscribed to while what it feeds shows. What this returns
    * ends it.
    * {{{
    *   panel.whileActive(() => feed.subscribe(update))
    * }}} */
  def whileActive(start: () => (() => Unit)): () => Unit = Activity.whileActive(this, start)

  /** `f` every `seconds` while this is active (`isActive`), the first a period after it starts, and none while it is
    * not: a poll, which, shown again with one overdue, runs at once, then a period on. Until it is taken apart, or what
    * this returns is called.
    * {{{
    *   clients.activeEvery(3.0)(reload())
    * }}} */
  def activeEvery(seconds: Double)(f: => Unit): () => Unit = Activity.every(this, seconds, () => f)

  /** Whether it has a motion of its own (`motion`): for what looks at it without making it. */
  private[everyui] def hasMotion: Boolean = ownMotion
  // `tracks` run by the platform where it is in a window and things move at the quality level (none at Minimal:
  // `everyui.perf.Quality`), else stopped there; nothing asked of the platform for a motion neither running nor to run
  private def runMotion(shown: Boolean, tracks: List[Track]): Unit = {
    val run = if (shown && Quality.moves) tracks else Nil
    if (run.nonEmpty || motionRuns) {
      if (run.nonEmpty) node.setMotionOwner(() => everyui.debug.Debug.owner(this))
      if (everyui.debug.Debug.events) everyui.debug.DebugEvents.motion(this, run)
      node.setMotion(run)
      motionRuns = run.nonEmpty
    }
  }
  /** Its motion run, or stopped, as it is now in a window or out of it (`shown`), where that changes what runs. */
  private[everyui] def showMotion(shown: Boolean): Unit =
    if (ownMotion && shown != motionRuns && (!shown || Quality.moves)) runMotion(shown, motion())
  // whether it has had a shadow or a blur, which a change of `Quality.level` draws again (`requality`)
  private var shadowed = false
  private var blurred = false

  // whether it draws a box: a background, a gradient over it, an edge (`Container.clipsToBox`)
  private var filled = false
  private var graded = false
  private var edged = false
  private[everyui] def drawsBox: Boolean = filled || graded || edged
  lazy val color: Prop[Color] = own(new Prop[Color](Component.unsetColour, c => {
    node.setColor(c.toHex)
    colored = true
  }))
  // whether its colour was set, rather than taken from what holds it (`everyui.access.Access`)
  private[everyui] var colored = false
  // whether it draws a background colour, or a gradient (`everyui.access.Access`: what is behind words)
  private[everyui] def drawsFill: Boolean = filled
  private[everyui] def drawsGradient: Boolean = graded
  lazy val backgroundColor: Prop[Color] =
    own(new Prop[Color](Color.Clear, c => {
      node.setBackgroundColor(Component.css(fillOf(c)))
      filled = c.alphaInt > 0
      boxDrawn()
    }))
  /** A gradient over the whole box, on top of the background colour, linear or radial (`Gradient.radial`, drawn again
    * as the box changes size); a backend that draws none fills with its first stop. */
  lazy val gradient: Prop[Option[Gradient]] = own(new Prop[Option[Gradient]](None, g => {
    if (g.exists(_.radial.nonEmpty)) sized()
    drawGradient()
    graded = g.nonEmpty
    boxDrawn()
  }))
  private def drawGradient(): Unit = gradient() match {
    case Some(value) => value.radial match {
      case Some(r) =>
        val (x, y, radius) = Component.circle(r, size.width(), size.height())
        node.setRadialGradient(x, y, radius, size.width(), size.height(), value.encoded)
      case None => node.setGradient(value.angle, value.encoded)
    }
    case None => node.setGradient(0.0, "")
  }
  /** How much of it shows, by the alpha of a gradient over it (`Gradient`, linear or radial): where the gradient is
    * opaque it is drawn, where it is clear nothing is, the box's children with it (CSS's `mask-image`): a field of
    * dots fading out from a point. The web and Apple devices mask; elsewhere it is drawn whole. */
  lazy val mask: Prop[Option[Gradient]] = own(new Prop[Option[Gradient]](None, g => {
    if (g.exists(_.radial.nonEmpty)) sized()
    drawMask()
  }))
  private def drawMask(): Unit = mask() match {
    case Some(value) => value.radial match {
      case Some(r) =>
        val (x, y, radius) = Component.circle(r, size.width(), size.height())
        node.setMask(0.0, x, y, radius, value.encoded)
      case None => node.setMask(value.angle, 0.0, 0.0, -1.0, value.encoded)
    }
    case None => node.setMask(0.0, 0.0, 0.0, -1.0, "")
  }
  // a radial gradient or mask is drawn in pixels: drawn again as the box changes size, once one is set
  private var sizing = false
  private def sized(): Unit = if (!sizing) {
    sizing = true
    val again = () => {
      if (gradient().exists(_.radial.nonEmpty)) drawGradient()
      if (mask().exists(_.radial.nonEmpty)) drawMask()
    }
    size.width.attach(_ => again())
    size.height.attach(_ => again())
  }
  /** What shows through it blurred, a gaussian's deviation in pixels, while its own content stays sharp: a pane of
    * frosted glass over what is behind it (CSS's `backdrop-filter`, Flutter's `BackdropFilter`). Its background should
    * be translucent for anything to show. The web and Apple devices blur behind; elsewhere what is behind shows sharp, so a design
    * that needs the glass to read gives the pane a fill that reads without it. None below Full
    * (`everyui.perf.Quality`). */
  lazy val backdropBlur: Prop[Double] = own(new Prop[Double](0.0, _ => {
    blurred = true
    drawBlur()
  }))
  /** How far it is blurred: a gaussian's deviation in pixels, as the web's `filter: blur()` takes it; 0 is sharp. The
    * web, the desktop, Android (before Android 12 only on a container or a picture) and Apple devices draw
    * it; a Roku draws it sharp. */
  lazy val blur: Prop[Double] = own(new Prop[Double](0.0, r => {
    blurred = true
    drawBlur()
  }))
  /** A soft shadow under the box (Android's is its elevation; a Roku draws none). */
  lazy val shadow: Prop[Option[Shadow]] = own(new Prop[Option[Shadow]](None, _ => {
    shadowed = true
    drawShadow()
  }))
  /** More shadows under the box, layered under `shadow` (the first on top, as CSS lists them): a card's tight shadow
    * and its wide soft one, each with its own spread. The web and Apple devices draw every layer; elsewhere the
    * first of `shadow` and these is drawn, as `Shadow` says. */
  lazy val shadows: Prop[List[Shadow]] = own(new Prop[List[Shadow]](Nil, _ => {
    shadowed = true
    drawShadow()
  }))
  // none below Full (`everyui.perf.Quality`): a blurred one drawn darker in its place (`Quality.blurDarkens`), the
  // look of a blurred picture behind words kept for one pass of its colours, and frosted glass given a fill nearly
  // solid (`Quality.frostedFill`), as the glass would have read
  private def drawBlur(): Unit = {
    val drawn = Quality.effects
    node.setBlur(if (drawn) blur() else 0.0)
    node.setDarken(if (drawn || blur() <= 0.0) 0.0 else Quality.blurDarkens)
    if (backdropBlur() > 0.0 || backdropBlurred) {
      backdropBlurred = true
      node.setBackdropBlur(if (drawn) backdropBlur() else 0.0)
      node.setBackgroundColor(Component.css(fillOf(backgroundColor())))
    }
  }
  private var backdropBlurred = false
  /** The fill `c` is drawn with: as it is, but on a pane of frosted glass whose blur is not drawn, where it is made
    * nearly solid. */
  private def fillOf(c: Color): Color =
    if (!backdropBlurred || Quality.effects || backdropBlur() <= 0.0 || c.alphaInt == 0) c
    else c.withAlpha(math.max(c.alpha, Quality.frostedFill))
  private def drawShadow(): Unit = {
    val all = if (Quality.effects) shadow().toList ++ shadows() else Nil
    all.headOption match {
      case Some(value) => node.setShadow(value.x, value.y, value.blur, Component.css(value.color))
      case None => node.setShadow(0.0, 0.0, 0.0, "")
    }
    // layers, or a spread: what the web and Apple devices draw, in place of the first
    if (all.size > 1 || all.exists(_.spread != 0.0)) node.setShadowLayers(Shadow.encode(all))
  }
  /** The change of `Quality.level` it was last drawn at: one made before a change and put on the screen after it is
    * drawn again as it goes on (ContainerFeature). */
  private[everyui] var drawnAt: Int = Quality.changes
  /** Its shadow, blur and motion drawn again as `Quality.level` now has them (`Component.requality`). */
  private[everyui] def requality(): Unit = {
    if (blurred) drawBlur()
    if (shadowed) drawShadow()
    if (ownMotion) runMotion(Component.inWindow(this), motion())
  }
  /** An edge `borderWidth` pixels wide in `borderColor`, drawn inside the box and following its corners, so a border
    * never changes a size. (A Roku Rectangle has no edge to draw.) */
  lazy val borderColor: Prop[Color] =
    own(new Prop[Color](Color.Clear, c => paintEdge(borderWidth(), c)))
  lazy val borderWidth: Prop[Double] = own(new Prop[Double](0.0, w => paintEdge(w, borderColor())))
  private def paintEdge(width: Double, color: Color): Unit = {
    node.setBorder(width, Component.css(color))
    edged = width > 0.0 && color.alphaInt > 0
    boxDrawn()
  }
  /** It has drawn a box, or stopped: a container clips what it holds to one (`Container.clipsToBox`). */
  private[everyui] def boxDrawn(): Unit = ()
  /** Rounded corners, in pixels: a box's, and a picture cut to them (an `ImageView`), but on a Roku, whose pictures
    * are drawn square. */
  lazy val radius: Prop[Double] = own(new Prop[Double](0.0, r => node.setRadius(r)))
  /** In turns, as youi has it (1.0 is a full revolution). */
  lazy val rotation: Prop[Double] = own(new Prop[Double](0.0, turns => node.setRotation(turns * 2.0 * math.Pi)))
  // whether `whiteSpace` has been made, and what it is, read without making it: most words keep to one line
  private var whiteSpaceMade = false
  lazy val whiteSpace: Prop[WhiteSpace] = {
    whiteSpaceMade = true
    own(new Prop[WhiteSpace](WhiteSpace.NoWrap, ws => node.setWhiteSpace(ws.value), () => measure.trigger()))
  }
  private[everyui] def whiteSpaceNow: WhiteSpace = if (whiteSpaceMade) whiteSpace() else WhiteSpace.NoWrap
  /** How many columns of its face apart a tab's stops are in its words (code's 4): left as the platform has them,
    * a browser's and the desktop's 8, until set. A Roku draws a tab as its font does. */
  lazy val tabSize: Prop[Int] = own(new Prop[Int](8, n => node.setTabSize(n), () => measure.trigger()))

  // whether `flex` has been made: one never made is 0, and a layout looking at every child's need not make it
  private var flexMade = false
  /** Its share of the room left in the row or column it is in (`HorizontalLayout`, `VerticalLayout`). At 0, the
    * default, it keeps its own size. Above 0, where the row's width or the column's height is its own (set, or bound to
    * what it sits in, rather than following what it holds), the others keep their sizes and this is given what they
    * leave, less the padding and the gaps: a body under a header, as tall as the panel has room for below it, that
    * shrinks as the header grows. Children with a `flex` share the room in proportion (1 and 2 take a third and two
    * thirds), and none is made smaller than nothing: where the others leave no room, it has none. Where the row or
    * column is sized to what it holds, there is nothing left over, and this keeps the size it has. The layout sets its
    * size along the row or column, replacing what it was bound to; across it, its size is its own as before. */
  lazy val flex: Var[Double] = {
    flexMade = true
    val share = own(Plain[Double](0.0))
    share.attach(_ => parent().flatMap(_.asContainer).foreach(_.layoutFor("flex")))
    share
  }
  /** Its `flex`, 0 where it has none, without making one. */
  private[everyui] def flexShare: Double = if (flexMade) flex() else 0.0
  /** Whether it is meant to lie over what is beside it (`everyui.layout.Overlaps.allow`): a dialog's sheet, a badge. */
  private[everyui] var overlays: Boolean = false
  /** Whether it draws its focus in a way of its own, where the focus layer would draw a ring round it
    * (`everyui.focus.Focus.ownRing`). */
  private[everyui] var drawsOwnFocus: Boolean = false
  /** Whether Tab reaches it before everything else in its tree, wherever it is (`everyui.kit.SkipLink`). */
  private[everyui] var tabFirst: Boolean = false
  /** Whether a click on it is heard (`event.click`). */
  private[everyui] var clickHeard: Boolean = false
  /** The rules it is marked as meeting in its own way (`everyui.access.Access.allow`). */
  private[everyui] var accessAllowed: List[everyui.access.AccessRule] = Nil

  lazy val effectiveWidth: Val[Double] = own(Val(size.width()))
  lazy val effectiveHeight: Val[Double] = own(Val(size.height()))

  /** The container this is in, kept by ContainerFeature. */
  val parent: Var[Option[Component]] = own(Plain[Option[Component]](None))
  /** The container this was last taken out of, and where in it: where the focus goes when it was on this as it went
    * (`Focus.successor`), to what took its place. */
  private[everyui] var leftParent: Option[Component] = None
  private[everyui] var leftIndex: Int = -1

  /** Taken out of `from`, where it was at `index`. */
  private[everyui] def leaves(from: Component, index: Int): Unit = {
    leftParent = Some(from)
    leftIndex = index
  }
  /** The position in the render root: the parents' positions added up. */
  def absoluteLeft: Double = position.left() + parent().map(_.absoluteLeft).getOrElse(0.0)
  def absoluteTop: Double = position.top() + parent().map(_.absoluteTop).getOrElse(0.0)

  /** What a pointer resting here says; nothing where there is no pointer. With a `tipView`, what a screen reader hears
    * of the tip (its description) and what is drawn in its place where the app's own cannot be (a Roku). */
  lazy val tooltip: Prop[String] = own(new Prop[String]("", _ => tipWords()))
  /** A tip the app draws (`everyui.tooltip.Tooltip`): styled words over several lines, pictures, a small chart, or a
    * `RichTip`. Made each time it opens, as the pointer rests here, the keys bring the focus here (`Tooltip.onFocus`)
    * or a finger is held on it, and taken apart as it closes, so nothing of it lives while it is hidden. In its place,
    * the platform's own plain tip (`tooltip`) is not shown; its words are what a screen reader hears.
    * {{{
    *   tile.tooltip @= "Sigil: 5 unread, working"
    *   tile.tipView @= Some(tip => RichTip("Sigil", lines = List(RichTipLine(MaterialIcon.Mail, "5 unread"))))
    * }}} */
  lazy val tipView: Var[Option[everyui.tooltip.TipContext => Component]] = {
    val made = own(Plain[Option[everyui.tooltip.TipContext => Component]](None))
    tipMade = true
    made.attach { view =>
      if (view.nonEmpty && !tipWatched) {
        tipWatched = true
        everyui.tooltip.Tooltip.watch(this)
      }
      if (view.isEmpty) everyui.tooltip.Tooltip.hideFor(this)
      tipWords()
    }
    made
  }
  /** Whether the tip (`tipView`) stays open as the pointer moves from here into it, and what is in it can be focused and
    * clicked (a workspace's tip with an "Open" link, which closes it through `TipContext.close`). */
  lazy val tipInteractive: Var[Boolean] = own(Plain[Boolean](false))
  /** `tipView` made by `make` each time it opens, as it is or `interactive`. */
  def tipViewOf(make: () => Component, interactive: Boolean = false): Unit = {
    tipInteractive @= interactive
    tipView @= Some(_ => make())
  }
  // whether `tipView` has been made, and the tip host told of it
  private var tipMade = false
  private var tipWatched = false
  /** Whether the app draws this one's tip (`tipView`), without making it. */
  private[everyui] def tipDrawn: Boolean = tipMade && tipView().nonEmpty
  // the platform's own tip, where the app draws none, else its words described
  private def tipWords(): Unit = {
    node.setTooltip(if (tipDrawn) "" else tooltip())
    if (tipMade) describe()
    saysAnew()
  }
  /** What whatever reads the page hears of it after its name (a list row's tip): the web's `aria-describedby`, TalkBack's
    * hint; nothing where the platform has no reader of descriptions. */
  lazy val accessibleDescription: Prop[String] = {
    describedMade = true
    own(new Prop[String]("", _ => describe()))
  }
  // whether `accessibleDescription` has been made: one never made is empty, and a look at it need not make it
  private var describedMade = false
  /** Its description as it stands (`accessibleDescription`), without making it. */
  private[everyui] def describedNow: String = if (describedMade) accessibleDescription() else ""
  /** What shows its name on the screen, where something does (a field's label drawn beside it): whatever reads the page
    * hears that it labels this one (the web's `aria-labelledby`, AT-SPI's labelled-by and label-for relations, Android's
    * `labelFor`, JavaFX's `LABELED_BY`; a Roku's Audio Guide and tvOS's VoiceOver are told its words as the focus
    * lands, where it has no name of its own). Its name is still its own (`semantics`' label), so a platform with no such
    * relation reads the same. */
  lazy val labelledBy: Prop[Option[Component]] =
    own(new Prop[Option[Component]](None, l => node.setLabelledBy(l.map(_.node))))
  /** What shows its description on the screen, where something does (a hint under a button): whatever reads the page
    * hears that it describes this one (the web's `aria-describedby`, AT-SPI's described-by and description-for
    * relations; JavaFX's help text, a Roku's Audio Guide and tvOS's VoiceOver hint, after its own). Its own description
    * (`accessibleDescription`) is still said, so a platform with no such relation reads the same. */
  lazy val describedBy: Prop[Option[Component]] =
    own(new Prop[Option[Component]](None, d => node.setDescribedBy(d.map(_.node))))
  // its description and, after it, what is wrong with it (`invalid`)
  private def describe(): Unit = {
    node.setDescription(List(accessibleDescription(), if (tipDrawn) tooltip() else "", invalid()).filter(_.nonEmpty)
      .mkString(". "))
    saysAnew()
  }
  /** The pointer's shape over it, by its CSS name ("col-resize", "row-resize", "pointer", "text"), where there is a
    * pointer to shape; "" leaves the platform's own. */
  lazy val cursor: Prop[String] = own(new Prop[String]("", c => node.setCursor(c)))
  /** Whether a finger dragged on it is its own to follow (a slider, a colour area), rather than scrolling or zooming the
    * page under it, which on the web would take the drag away part-way. */
  lazy val touchDrags: Prop[Boolean] = own(new Prop[Boolean](false, d => node.setTouchDrags(d)))
  /** Whether a finger's tap a little outside it is still its own, where it is smaller than a fingertip
    * (`everyui.event.TapSlop`): a glyph button, a check box, a chip. It is drawn and laid out at its own size, a
    * mouse's clicks land where they did, and where two such reaches overlap the nearer centre takes the tap. On
    * the web, Android, an iPhone and an iPad; elsewhere there is no finger, or it is heard as a mouse. */
  lazy val tapSlop: Prop[Boolean] = own(new Prop[Boolean](false, s => everyui.render.Gestures.slop(node, s)))
  /** Whether its words, and those of everything in it, are there to be read and copied: a drag across them selects
    * them (across lines and on into the next such component, as a chat's messages), Ctrl or Command+C copies them, and
    * a press there is not a list's row dragged (`Pointer.onText`). What answers a click inside it (a button, a chip)
    * stays unselectable, and a plain click does what it did. On an iPhone and an iPad a word is selected by a finger held
    * on it, where the app has no menu of its own there, or by two taps, and carried on by its handles. Where the platform
    * lets people select text (the web, the desktop, an iPhone and an iPad, `Platform.selectsText`); elsewhere it changes
    * nothing. */
  lazy val selectable: Prop[Boolean] = own(new Prop[Boolean](false, s => node.setSelectable(s)))
  /** What this is when words selected across it are copied: an HTML block's tag — "p", "h1" to "h6", "pre",
    * "blockquote", "ul", "ol" ("ol 3" numbered from 3), "li", "hr", "table", "tr", "th" or "td" — or "none" to be left
    * out (a list's bullet, a code block's Copy button). Where a selection touches such components, the web, the
    * desktop, an iPhone and an iPad copy it as clean HTML of those blocks, with the bold, slant, code and links of their
    * words and nothing of their look, and as plain prose (`Clipboard.selection`), in place of the page's own styled copy;
    * "" (the default) is a component with nothing to say, whose words go as a paragraph of their own. Elsewhere no text
    * is selected, and it changes nothing. */
  lazy val copyAs: Prop[String] = own(new Prop[String]("", tag => node.setCopyAs(tag)))
  /** What this is to whatever reads the page rather than looking at it (`Semantics`): a heading, the main content, a
    * set of links. On the web it is the element's ARIA role, level and label, with a slider's value and a switch's
    * state; elsewhere, where the platform has one, its accessibility role. */
  lazy val semantics: Prop[Semantics] = own(new Prop[Semantics](Semantics.Plain, s => said(s)))
  private def said(s: Semantics): Unit = {
    node.setSemantics(if (s.role.isEmpty) impliedRole else s.role, s.level, s.label)
    node.setSemanticState(s.range, s.checked, s.expanded, s.selected, s.sort, s.current, s.description)
    saysAnew()
  }
  /** The role it has with no `semantics` of its own: a button, where it is an app's own (a plain `Container`, or a
    * kind of the app's), takes the focus, hears a click and takes no typing. EveryUI's own kinds say what they are. */
  private[everyui] def impliedRole: String =
    if (clickHeard && focusable() && !takesTyping && Component.appMade(this)) "button" else ""
  /** Its role said to the platform as it is now: for a kind whose role it has without being given one (a list). */
  private[everyui] def sayRole(): Unit = said(semantics())
  // whether the role is followed as `focusable` changes: once a click is heard
  private var implying = false
  /** A click is heard on it (`event.click`): it may be a button now, and is told again as it takes the focus or no
    * longer does. */
  private[everyui] def heardClick(): Unit = {
    clickHeard = true
    saysAnew()
    if (!implying && Component.appMade(this)) {
      implying = true
      focusable.attach(_ => said(semantics()))
      said(semantics())
    }
  }
  /** Out of use for now: whatever reads the page hears so (the web's `aria-disabled`, TalkBack for a field), and the
    * platform's own field takes no typing, though the focus still reaches it. How it looks is the component's to say. */
  lazy val disabled: Prop[Boolean] = own(new Prop[Boolean](false, d => node.setDisabled(d)))
  /** Passed over, with all it holds, by whatever reads the screen (the web's `aria-hidden`, TalkBack, AT-SPI and JavaFX
    * leaving it out of the tree, VoiceOver's hidden elements), though still drawn: what an open dialog's sheet covers
    * (Modal), so a screen reader hears the top dialog alone. */
  private[everyui] lazy val readerHidden: Prop[Boolean] = own(new Prop[Boolean](false, h => {
    hiddenAsked = h
    sayHidden()
  }))
  private var hiddenAsked = false
  /** Whether it has nothing to say to whatever reads the screen, and is passed over though nothing asked for it: an icon
    * beside words (`MaterialIconView`). */
  private[everyui] def wordless: Boolean = false
  private[everyui] def sayHidden(): Unit = node.setReaderHidden(hiddenAsked || wordless)
  /** What it says to a reader may have changed (its semantics, its tip, its description, a click it answers): heard by
    * a kind that is passed over while it says nothing. */
  private[everyui] def saysAnew(): Unit = ()
  /** What is wrong with what it holds ("Enter an email address"), "" while nothing is: whatever reads the page hears
    * that it is invalid, and why (the web's `aria-invalid` and its description, TalkBack's error, the desktop's help
    * text), and the words are read out at once as they come while the focus is in it. How it looks is the
    * component's to say (a `TextInput` draws its edge and its label in the theme's danger), and the words are to be
    * shown too, for those who see the screen: a `Notice` beside it, which reads them out wherever the focus is. */
  lazy val invalid: Prop[String] = own(new Prop[String]("", m => {
    node.setInvalid(m.nonEmpty)
    describe()
    if (m.nonEmpty && window.focus.focused().exists(f => Focus.within(f, this)))
      everyui.access.LiveRegions.say(m, Live.Assertive)
  }))
  /** Being updated (a list being filled, a result being worked out): whatever reads the page is told it is not done
    * (the web's `aria-busy`, TalkBack's and the desktop's "busy"), and what it says as a live part (`liveRegion`) is
    * held until it is. */
  lazy val updating: Prop[Boolean] = own(new Prop[Boolean](false, u => {
    node.setUpdating(u)
    everyui.access.LiveRegions.changed()
  }))
  /** Whether what it says is read out as it changes, as a status line, a count of results or an error is (`Live`): its
    * name to a screen reader (its label, else the words inside it) as it comes on the screen with something to say,
    * and again each time that changes. Off by default. */
  lazy val liveRegion: Prop[Live] = own(new Prop[Live](Live.Off, l => everyui.access.LiveRegions.watch(this, l)))
  // what it said last as a live part (`LiveRegions`)
  private[everyui] var liveSaid: String = ""

  lazy val event: Events = new Events(this)
  /** Whether the focus can land here: by `focus()`, the arrows from a neighbour or Tab (everyui.focus.Focus), and a
    * click where a remote moves the focus or this takes it from a click (`clickFocus`). */
  lazy val focusable: Var[Boolean] = own(Plain[Boolean](false))
  /** Whether the focus is here: set by the focus layer as it moves (`Focus.listen`). */
  lazy val focused: Val[Boolean] = focusedNow
  private[everyui] lazy val focusedNow: Var[Boolean] = {
    val here = Var(false)
    here @= window.focus.focused.get.exists(_ eq this) // read once, untracked: it follows the focus layer, not the focus
    here
  }
  /** Whether the focus here is to be drawn: always, where a remote moves it; elsewhere only while the keys are moving
    * it (`Focus.visible`), as a browser draws `:focus-visible`, so a button clicked is not left lit. A ring, a border
    * or a fill that shows the focus follows this; a field, whose caret shows however it was focused, follows
    * `focused`. */
  lazy val focusShown: Val[Boolean] = if (everyui.render.Platform.remoteNavigation()) focused else focusShownNow
  // set by the focus layer as the focus or the keys' use of it changes, once something has asked for it
  private[everyui] var showsFocus: Boolean = false
  private[everyui] lazy val focusShownNow: Var[Boolean] = {
    val here = Var(false)
    val f = window.focus
    here @= f.focused.get.exists(_ eq this) && f.visible.get // read once, untracked, as `focusedNow` is
    showsFocus = true
    here
  }
  /** Whether a click or a tap gives this the focus where a pointer moves it (no remote): set by what is typed into or
    * worked by the keys (a field, an editor, a list, a table, a slider, a map). A button, a chip, a tab or a panel
    * clicked takes no focus, and the click takes it from where it was. A remote's platform focuses whatever is
    * clicked, as ever. */
  lazy val clickFocus: Var[Boolean] = own(Plain[Boolean](false))
  // whether a click on it leaves the focus where it is, rather than letting it go: a split's handle, clicked beside a
  // field being typed in, takes nothing from it
  private[everyui] var clickLeavesFocus: Boolean = false
  /** Whether this is typed into: a field, an editor. Where a pointer moves the focus, a screen starts with the focus
    * on its `defaultFocus` only when that is typed into, and keys pressed in it are not the keys moving the focus. */
  def takesTyping: Boolean = false
  /** Take the focus — unless a dialog is up and this is not in it: a screen that finishes loading behind a dialog, or
    * a reply that lands late, must not pull the focus out from under the question being asked. Nor where the focus is
    * confined and this is outside the region (`Focus.confine`), nor in a dialog waiting under a cover (Modal.covered),
    * which nobody can see. Asked again where it has the focus already, it takes the platform's focus again too
    * (`refocus`). */
  def focus(): Unit = {
    val f = window.focus
    if (f.admits(this) && !Modal.hides(this)) {
      if (f.focused().exists(_ eq this)) refocus() else f.focused @= Some(this)
    }
  }

  /** The window it is in (`everyui.Window`): the one whose root it is under; one in no window yet is the window
    * acting's (`Window.current`). */
  def window: everyui.Window = {
    var at: Component = this
    while (at.parent.get.nonEmpty) at = at.parent.get.get
    at match {
      case r: everyui.WindowRoot => r.window
      case _ => everyui.Window.current
    }
  }

  /** The platform's own focus put back on this, which has the focus layer's (`Focus.focused`): a field's caret, lost
    * as its node was taken off the page and put back, or asked for again by `focus()`. Nothing, where the platform
    * keeps no focus of its own on it. */
  private[everyui] def refocus(): Unit = ()

  /** Whether this handles `key` itself while focused, so the focus layer leaves it be: a text field keeps Enter and
    * the arrows along its line. */
  def keepsKey(key: Key): Boolean = false

  /** `keepsKey` with the whole press to go on: the platform's name for the key (Home, End, a letter) and the modifiers
    * held with it, as a list needs for Shift+Down or Ctrl+A. Asked just before the press reaches `event.key.down`. A
    * key its keys take (`keysFor`) it keeps. */
  def keepsEvent(e: KeyEvent): Boolean = keysFor(e).nonEmpty || keepsKey(e.key)

  /** What `e` does here by this kind's keys as commands (`everyui.seam.Keys`): asked before `keepsEvent` while this
    * has the focus, and, where nothing in what has the focus takes a key, of each component it is in, the nearest
    * first. None by default; a kind with keys gives `keys.find(e, this)`. What it gives is run and the key is taken. */
  def keysFor(e: KeyEvent): Option[() => Unit] = None

  /** What `e` does here by this kind's keys while the focus is on something in this, which took nothing (the keys of
    * what the focused component is in): `keysFor` by default, so a strip's, a screen's or a panel's keys are heard from
    * within it. A kind whose keys are its own alone (a list's arrows, not those of a button in one of its rows) gives
    * None. */
  def keysWithin(e: KeyEvent): Option[() => Unit] = keysFor(e)

  /** This kind's keys as keymap commands run here, for a list of shortcuts (`Keymap.listed` lists the focused
    * component's and those of what it is in): `keys.listed(ctx)` where a kind has keys, none by default. */
  def keysListed: List[everyui.keymap.Command] = Nil

  /** Whether `e` is a key the platform's own field under this types with or moves its caret by (Enter in a box of
    * lines, the arrows, Backspace), while it is being edited: it reaches `event.key.down` and then the platform, untouched,
    * and the focus layer makes no use of it. Where `keepsEvent` keeps a key, the platform never sees it. */
  def typesEvent(e: KeyEvent): Boolean = false
}

object Component {
  // a colour not yet set: black to whatever reads it, but not `Color.Black`, so setting black is a change and is drawn
  // (where the words would otherwise keep the colour they take from what holds them)
  private[everyui] val unsetColour: Color = new Color(0, 0, 0, 254)

  /** Whether `c` is an app's own: a plain `Container` it made, or a kind of its own; not one of EveryUI's kinds, which
    * say for themselves what they are. */
  def appMade(c: Component): Boolean = {
    val name = c.getClass.getName
    name == "everyui.component.Container" || !name.startsWith("everyui.")
  }

  /** A component and those it sits in, as class names from it outward (`Spinner < Container < LoadingOverlay`), six at
    * most: what a platform's diagnostics name a node by. */
  def lineage(c: Component): String = {
    // (a window's root named `ui`, as it was while it was an object)
    def named(x: Component): String = if (x.isInstanceOf[everyui.WindowRoot]) "ui" else x.getClass.getSimpleName
    var names = List(named(c))
    var at = c.parent()
    while (at.nonEmpty && names.size < 6) {
      names = names :+ named(at.get)
      at = at.get.parent()
    }
    names.mkString(" < ")
  }

  /** While a screen is being made (its constructor's turn), what to tell of each component made: the screen keeps
    * them, so one it holds but never put on the screen (an episode box on a film's page) is taken apart with it. */
  val making: Var[Option[Component => Unit]] = Var(None)

  // while a bound list renders (ContainerFeature.bind): the components made meanwhile, newest first. Arrays of one, not
  // a Var, whose previous value would hold what was made, nor a `var` here, which a Roku may not be able to set
  private[everyui] val rendering: Array[Boolean] = Array(false)
  private[everyui] val rendered: Array[List[Component]] = Array(Nil)

  // how many are made and not yet disposed of; whether `live` follows that, a turn's end is due to settle it, and kinds
  // are counted; those made this turn whose kind is not counted yet, and the count by kind (arrays of one, as above)
  private val counted: Array[Int] = Array(0)
  private val following: Array[Boolean] = Array(false)
  private val settling: Array[Boolean] = Array(false)
  private val kinds: Array[Boolean] = Array(false)
  private val uncounted: Array[List[Component]] = Array(Nil)
  private val byKind: Array[Map[String, Int]] = Array(Map.empty)
  private val liveCount: Var[Int] = Var(0)

  /** How many components are made and not yet disposed of (`dispose`), on every platform: what a check holds to a
    * number, as a screen left and taken apart brings it back to where it was. One let go without being disposed of is
    * counted for good, as what it was bound to (the theme, the language) may hold it still. It follows the count from
    * its first use, settling once at the end of each turn the count changed in (`Platform.later`), so until something
    * asks, making a component costs a count and nothing else; `liveNow` is the count at this moment.
    * {{{
    *   Component.live.attach(n => status.content @= n.toString + " components")
    * }}} */
  lazy val live: Val[Int] = {
    following(0) = true
    liveCount @= counted(0)
    liveCount
  }

  /** How many components are made and not yet disposed of, at this moment (`live`, without waiting for the turn). */
  def liveNow: Int = counted(0)

  /** Count the components made from now on by their kind, for `liveByKind`. Off until asked: then each one made is kept
    * until its turn ends, when it is whole and can say what it is. */
  def countKinds(): Unit = {
    kinds(0) = true
    settleLater()
  }

  /** No more counted by kind from now on (`Debug`'s memory turned off): those counted are still taken off as they are
    * disposed of, so a count begun again goes on from them. */
  /** Whether kinds are counted now (`countKinds`). */
  private[everyui] def countingKinds: Boolean = kinds(0)

  private[everyui] def uncountKinds(): Unit = {
    kinds(0) = false
    uncounted(0) = Nil
  }

  /** The components made since `countKinds` and not yet disposed of, counted by `kind` up to any "(" (each
    * `Slider(Volume)` a "Slider"); empty where kinds are not counted. */
  def liveByKind(): Map[String, Int] = {
    settleKinds()
    byKind(0).filter(_._2 != 0)
  }

  // counted on the drawing thread, whose alone the count is: one made or disposed of on a worker (`Hop`) is counted
  // there, as two threads at the count lost what one of them added
  private[component] def made(c: Component): Unit =
    if (everyui.render.Platform.onDrawingThread()) count(c) else everyui.render.Platform.later(() => count(c))

  private[component] def gone(c: Component): Unit =
    if (everyui.render.Platform.onDrawingThread()) uncount(c) else everyui.render.Platform.later(() => uncount(c))

  private def count(c: Component): Unit = {
    counted(0) += 1
    if (everyui.debug.Debug.memory) everyui.debug.DebugMemory.madeOne()
    if (kinds(0)) uncounted(0) = c :: uncounted(0)
    if (following(0) || kinds(0)) settleLater()
  }

  private def uncount(c: Component): Unit = {
    counted(0) -= 1
    if (everyui.debug.Debug.memory) everyui.debug.DebugMemory.disposedOne()
    if (c.countedAs.nonEmpty) {
      byKind(0) = byKind(0).updated(c.countedAs, byKind(0).getOrElse(c.countedAs, 0) - 1)
      c.countedAs = ""
    }
    if (following(0)) settleLater()
  }

  // `live` and the kinds brought up to date once the turn is done
  private def settleLater(): Unit = if (!settling(0)) {
    settling(0) = true
    everyui.render.Platform.later(() => {
      settling(0) = false
      settleKinds()
      if (following(0)) liveCount @= counted(0)
    })
  }

  private def settleKinds(): Unit = if (uncounted(0).nonEmpty) {
    val made = uncounted(0)
    uncounted(0) = Nil
    made.foreach { c =>
      if (!c.takenApart) {
        val named = c.kind
        val cut = named.indexOf("(")
        val kind = if (cut < 0) named else named.substring(0, cut)
        c.countedAs = kind
        byKind(0) = byKind(0).updated(kind, byKind(0).getOrElse(kind, 0) + 1)
      }
    }
  }

  /** Whether a component taken out of its container (`children -= c`, left out of a list set with `@=`, `clear()`)
    * that by the end of that turn is neither disposed of nor in a container again is warned of (`scribe.warn`), with
    * its kind and what it was taken out of:
    * {{{
    *   Component.warnUndisposed @= true
    *   // WARN undisposed: Column taken out of Container < ProvidersPanel < Container < ui$; dispose() it, or mark it
    *   // Component.heldAside where it is kept to be put back
    * }}}
    * One left so stays bound to what it follows that lives on (the theme, the language), and is held, with all it
    * holds, for as long as that is. What is kept off the screen on purpose for a while (a view kept to be put back) is
    * marked `heldAside`, and is not warned of. A check for while an app is being made: off, as it is by default, it
    * costs a test of a flag as a child is taken out, and keeps nothing. */
  val warnUndisposed: Var[Boolean] = Var(false)
  // read as a child is taken out, without the cost of a Var's read, and those taken out this turn, with where from
  private val warning: Array[Boolean] = Array(false)
  private val takenThisTurn: Array[List[(Component, String)]] = Array(Nil)
  warnUndisposed.attach(w => warning(0) = w)

  /** `c`, marked as kept out of every container on purpose for a while (a view kept to be put back): `warnUndisposed`
    * passes it by. */
  def heldAside[C <: Component](c: C): C = {
    c.keptAside = true
    c
  }

  /** Whether children taken out are looked at again at the turn's end (`warnUndisposed`). */
  private[everyui] def watchesTakenOut: Boolean = warning(0) || everyui.debug.Debug.memory

  /** `c` was taken out of `from`, and is in no container: looked at again once the turn is done. What is taken out on
    * a worker is listed from the drawing thread, the only one that lists or looks. */
  private[everyui] def takenOut(c: Component, from: Component): Unit =
    if ((warning(0) || everyui.debug.Debug.memory) && !c.keptAside) {
      // where it was taken out of: its path from its screen where `Debug` says it (memory), else its lineage
      val line = if (everyui.debug.Debug.memory) everyui.debug.Debug.owner(from) else lineage(from)
      if (everyui.render.Platform.onDrawingThread()) listTaken(c, line)
      else everyui.render.Platform.later(() => listTaken(c, line))
    }

  private def listTaken(c: Component, from: String): Unit = {
    if (takenThisTurn(0).isEmpty) everyui.render.Platform.later(() => lookAgain())
    takenThisTurn(0) = (c, from) :: takenThisTurn(0)
  }

  private def lookAgain(): Unit = {
    val taken = takenThisTurn(0).reverse
    takenThisTurn(0) = Nil
    var told: List[Component] = Nil
    taken.foreach { case (c, from) =>
      if (!c.takenApart && c.parent().isEmpty && !c.keptAside && !told.exists(_ eq c)) {
        told = c :: told
        if (warning(0)) everyui.scribe.warn("undisposed: " + c.kind + " taken out of " + from + "; dispose() it, or mark " +
          "it Component.heldAside where it is kept to be put back")
        if (everyui.debug.Debug.memory) everyui.debug.DebugMemory.undisposed(c, from)
      }
    }
  }

  /** What is under `root` (and `root` itself) drawn again as `Quality.level` now has it: its shadows, blurs and motion.
    * What was drawn at this level already is passed over, with what is under it. Walked with a list rather than by
    * recursion (a Roku's stack is small). */
  def requality(root: Component): Unit = {
    val now = Quality.changes
    var pending: List[Component] = List(root)
    while (pending.nonEmpty) {
      val at = pending.head
      pending = pending.tail
      if (at.drawnAt != now) {
        at.drawnAt = now
        at.requality()
        pending = at.childComponents.toList ::: pending
      }
    }
  }

  /** Whether `c` is in a window: it, or a container it is in, the top of one (`windowRoot`). */
  def inWindow(c: Component): Boolean = {
    var at: Option[Component] = Some(c)
    var found = false
    while (!found && at.nonEmpty) {
      found = at.get.windowRoot
      at = at.get.parent()
    }
    found
  }

  /** `c` and each container it is in marked as having a motion under it (`motionBelow`), up to one marked already. */
  private[everyui] def motionAbove(c: Component): Unit = {
    var at: Option[Component] = Some(c)
    while (at.nonEmpty && !at.get.motionBelow) {
      at.get.motionBelow = true
      at = at.get.parent()
    }
  }

  /** Every motion under `root` (and its own) run where `shown` (`root` put in a window) and stopped where not (taken out
    * of it), walking only what has had a motion under it; and the marks of what has none any more let go, the deepest
    * first, so it is not walked again. Walked with a list rather than by recursion (a Roku's stack is small). */
  def showMotions(root: Component, shown: Boolean): Unit = if (root.motionBelow) {
    var order: List[Component] = Nil
    var pending: List[Component] = List(root)
    while (pending.nonEmpty) {
      val c = pending.head
      pending = pending.tail
      order = c :: order
      c.showMotion(shown)
      c.childComponents.foreach(k => if (k.motionBelow) pending = k :: pending)
    }
    order.foreach(c => c.motionBelow = c.ownMotion || c.childComponents.exists(_.motionBelow))
  }

  /** `root` made the top of a window of its own that is not under `everyui.ui` (a tray's popover): what is in it is in
    * a window, and every motion under it runs. */
  def showsWindow(root: Component): Unit = {
    root.windowRoot = true
    showMotions(root, true)
    Activity.recheck(root)
  }

  /** `v` kept at its value and no longer listening to what it was bound to. */
  def unbind[T](v: Val[T]): Unit = v.option.foreach(x => v.static(x))

  /** How long a turn of `disposeGradually` takes apart components for, in milliseconds, before it leaves the rest for
    * the next turn. */
  val disposeSliceMs: Double = 12.0

  /** Take `roots` and everything under them apart (`dispose`), what is deepest first, a slice of about
    * `disposeSliceMs` a turn (`Platform.later`), then run `done`. A screen of thousands of components taken apart in
    * one turn could outlast a Roku's watchdog (Execution timeout), which stopped it part of the way through and left
    * the rest bound to the theme for good. One that fails is logged and the rest are taken apart all the same. `what`
    * names it on the console as it finishes: `[dispose] <what> taken apart: <n> components in <ms> ms`, the time its
    * slices took, and where it took more than a turn, `over <turns> turns, <ms> ms from start to end`, the turns between
    * them (whatever ran meanwhile) with them; and a line as it starts when it will take more than a turn.
    * {{{
    *   Component.disposeGradually(List(page), () => Platform.collect(), "SettingsPage")
    * }}} */
  def disposeGradually(roots: List[Component], done: () => Unit = () => (), what: String = ""): Unit = {
    // every component under the roots, once (a screen's parts are mostly under its container too), each before those
    // under it (an array grown as it fills: a list built a component at a time is a copy per component on a Roku)
    var order = new Array[Component](64)
    var count = 0
    var pending: List[Component] = roots.filterNot(c => CarriedOver.parks(c))
    while (pending.nonEmpty) {
      val c = pending.head
      pending = pending.tail
      if (!c.takenApart && !c.listMark) {
        c.listMark = true
        if (count == order.length) {
          val bigger = new Array[Component](order.length * 2)
          var i = 0
          while (i < count) {
            bigger(i) = order(i)
            i += 1
          }
          order = bigger
        }
        order(count) = c
        count += 1
        // (one carried over is kept for a moment as its container goes, with all it holds: `CarriedOver`)
        c.childComponents.foreach(child => if (!child.carried) pending = child :: pending)
      }
    }
    // (the marks are this pass's alone: a container reads them as it places its children)
    var i = 0
    while (i < count) {
      order(i).listMark = false
      i += 1
    }
    val named = if (what.nonEmpty) what else roots.headOption.map(_.kind).getOrElse("nothing")
    disposeSlice(order, count, done, Disposal(named, count, everyui.render.Platform.ticks(), 0, 0.0))
  }

  // the last `left` of `all` taken apart, from the end, for a slice of a turn; the rest on the next
  private def disposeSlice(all: Array[Component], left: Int, done: () => Unit, run: Disposal): Unit = {
    val started = everyui.render.Platform.ticks()
    val turn = run.turns + 1
    var at = left
    while (at > 0 && everyui.render.Platform.ticks() - started < disposeSliceMs) {
      at -= 1
      val c = all(at)
      try c.dispose()
      catch {
        case t: Throwable => everyui.render.Platform.log("[dispose] " + c.kind + " failed to be taken apart: " + t.toString)
      }
    }
    // (the first slice from the walk over them before it)
    val worked = run.busy + everyui.render.Platform.ticks() - (if (turn == 1) run.started else started)
    val rest = at
    if (rest > 0) {
      if (turn == 1) everyui.render.Platform.log("[dispose] " + run.what + " being taken apart: " + run.count.toString +
        " components, a slice a turn")
      val next = run.copy(turns = turn, busy = worked)
      everyui.render.Platform.later(() => disposeSlice(all, rest, done, next))
    }
    else {
      everyui.render.Platform.log("[dispose] " + run.what + " taken apart: " + run.count.toString + " components in " +
        math.round(worked).toString + " ms" + (if (turn == 1) "" else " over " + turn.toString + " turns, " +
        math.round(everyui.render.Platform.ticks() - run.started).toString + " ms from start to end"))
      // and, once the focus has moved on from any of them (it looks where they were, on a turn of its own), each forgets
      // where it was: one kept by something (the focus last on it) held, through its last containers, all it was in
      everyui.render.Platform.later(() => {
        var i = 0
        while (i < run.count) {
          all(i).leftParent = None
          all(i) = null
          i += 1
        }
      })
      done()
    }
  }

  /** A colour as the seam takes it: `"#rrggbb"`, `"#rrggbbaa"` when translucent, or `""` for none. */
  /** A radial shape in a box `width` by `height`: its centre and its radius, in pixels. */
  def circle(r: everyui.RadialShape, width: Double, height: Double): (Double, Double, Double) =
    (r.x * width, r.y * height, r.radius * math.min(width, height))

  def css(c: Color): String = if (c.alphaInt == 0) "" else if (c.alphaInt < 255) c.toHexAlpha else c.toHex
}

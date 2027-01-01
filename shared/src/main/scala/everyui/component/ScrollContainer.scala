package everyui.component

import everyui.easing.Easing
import everyui.event.{DragAxis, Flick, Gliding, Key, Pointer, PointerEvent, ScrollPress, Stretch}
import everyui.focus.Focus
import everyui.i18n.Direction
import everyui.Color
import everyui.component.feature.ContainerFeature
import everyui.component.types.{Plain, Prop}
import everyui.render.Platform
import everyui.seam.Policy
import everyui.theme.{Palette, Theme}
import everyui.task.*
import reactify.*
import reactify.reaction.Reaction

import scala.concurrent.duration.*

/** A viewport over `content`, which may be larger than it: what fits shows, and the wheel, a drag, the arrows and
  * the page keys (while focused) bring the rest into view, and the focus moving onto something out of view scrolls to
  * it (a remote has no other way to see it). Add to `content.children`, not to this.
  *
  * Down the page by default; `horizontal` makes it a rail, scrolled along its length instead. A rail in a
  * right-to-left language runs from the right: it opens at its right end, on its first items, and Left goes on along it.
  * Without `followsDirection` it runs from its left in every language, as a timeline does.
  *
  * The web scrolls the node itself (its own scrollbar, momentum and keys); every other backend clips the node and
  * this shifts the content. */
class ScrollContainer(val horizontal: Boolean = false, val followsDirection: Boolean = true) extends Container {
  override def kind: String = "ScrollContainer"

  val content: Container = new Container {
    // where the page scrolls the node itself (the web) the content stays put in it, and is where it is on the screen
    // only less how far it has scrolled, as it is where this shifts it: a pointer on something in it is found there
    override def absoluteLeft: Double = super.absoluteLeft - natively(true)
    override def absoluteTop: Double = super.absoluteTop - natively(false)
  }
  /** How far the content is scrolled from its start, in pixels: a rail's start is its right end in a right-to-left
    * language, so it stays on its first items at 0 however it grows or narrows. Set, it scrolls there at once, as
    * `scrollTo` does, on every platform (the web's own scroll too), and holds as far as it could go. */
  val offset: Var[Double] = own(Plain[Double](0.0))
  // a rail in a right-to-left language, which runs from the right unless it runs from its left in every language
  private val fromRight: Val[Boolean] = own(Val(horizontal && followsDirection && Direction.rtl()))
  // how far the page's own scroll has moved the content on the screen, across or down: back along a rail from the right
  private def natively(across: Boolean): Double =
    if (across != horizontal || !Platform.nativeScroll()) 0.0 else if (fromRight()) -offset() else offset()
  // as far as the content's length, which is what it holds unless it is given more (room left at its end)
  private val furthest: Val[Double] =
    Val(math.max(0.0, (if (horizontal) content.size.width() - size.width() else content.size.height() - size.height())))
  // the glide under way, and where it is headed: a second press while one glides goes on from where the first was
  // going, not from where it has got to, so pressing quickly never comes up short
  private var glideRun: Option[TaskInstance] = None
  private var glideAim: Double = 0.0
  private var glideAt: Double = 0.0
  // the content following a finger, and gliding on once it lifts
  private val flick = new Flick((d: Double) => {
    val was = offset()
    offset @= math.max(0.0, math.min(furthest(), was + d))
    offset() - was
  })
  // and given past its ends as it is dragged, or flicked into one, where the platform's own scrolls do so (an iPhone's,
  // an iPad's: `Stretch`): how much further than the offset the content is drawn
  private val pulled: Option[Var[Double]] = if (Stretch.on()) Some(own(Plain[Double](0.0))) else None
  private val stretch: Option[Stretch] = pulled.map(p => new Stretch(
    () => if (horizontal) size.width() else size.height(), () => pullTo(p), v => flick.go(v)))
  private val past: () => Double = pulled match {
    case Some(p) => () => p()
    case None => () => 0.0
  }
  private def pullTo(p: Var[Double]): Unit = stretch.foreach { s =>
    p @= s.pulled
    told()
  }
  stretch.foreach { s =>
    flick.edge = v => s.hit(v)
    Gliding.follow(node, flick, s)
  }

  /** How much room `reveal` leaves around what it brings into view: enough for whatever sits beside it and should be
    * seen with it (a rail's name, above its titles). */
  val revealMargin: Var[Double] = own(Plain[Double](16.0))
  /** How far a mouse wheel's notch scrolls it, as a multiple of the platform's own distance for one (Qt: Chrome's on
    * the same platform, 120 pixels on Linux, 100 on Windows, times the system's lines over three; JavaFX's 40; Android's
    * 40): the app's (`ScrollContainer.defaults.wheelSpeed`, 1) until it is given its own, which takes the app's place
    * rather than multiplying it. Read as each turn comes, so a change goes for the next notch. The web scrolls it
    * itself, at the browser's pace, and this does nothing there. */
  val wheelSpeed: Policy[Double] = own(Policy.follow(ScrollContainer.defaults.wheelSpeed))
  /** How far a touchpad's turn scrolls it, as a multiple of the pixels the platform gives for it: the app's
    * (`ScrollContainer.defaults.touchpadSpeed`, 1) until it is given its own, as `wheelSpeed`. Only where the platform
    * tells a touchpad's turn from a wheel's (`PointerEvent.fine`: Qt, and JavaFX where it says fingers turned it);
    * elsewhere every turn goes by `wheelSpeed`. */
  val touchpadSpeed: Policy[Double] = own(Policy.follow(ScrollContainer.defaults.touchpadSpeed))
  // its thin bar on the desktop (`placeThumb`, a ScrollBar): a rail's made as the rail is, one down the side of what
  // scrolls down as it is first wanted, since most of those never scroll
  private var thumbBar: Option[ScrollBar] = None

  /** The scrollbar's colour, where the platform draws one (the web: a thin one, on a clear track). */
  lazy val scrollbar: Prop[Color] = own(new Prop[Color](
    // (the theme's as it is, not followed: FontFeature.family)
    Theme.palette.option.getOrElse(Palette.dark).border, c => node.setScrollbarColor(Component.css(c))))

  /** Whether its scrollbar shows, where there is one: the web's own, and on the desktop (Qt and JavaFX) a thin one over
    * the content (`ScrollBar`), along a rail's foot or down the side of one that scrolls down (its left in a
    * right-to-left language), while there is more than shows and the pointer is over it, a moment after it scrolls, and
    * while it is dragged; a press beside the handle down the side pages. Off, there is none and no room is kept for one
    * (`scrollbarRoom` is 0), and the wheel, a finger, the keys, `offset`, `scrollTo` and `reveal` scroll it as before.
    * For a strip too narrow to give a bar its room (a rail of tiles down a window's edge). An iPhone and an iPad show
    * their own thin mark of where it is as it scrolls, gone a moment after. The other backends draw no scrollbar. */
  val bar: Var[Boolean] = own(Plain[Boolean](true))

  /** Whether a wheel turned down over a rail scrolls it along (off by default: only a sideways turn, or one with Shift,
    * does, and a turn down goes on to what it is in). For a strip with nothing to scroll down past it (a bar of tabs),
    * since most mice have no sideways wheel; what it cannot take, at its ends, still goes on. */
  val wheelAlong: Var[Boolean] = own(Plain[Boolean](false))

  /** How long a fade is at each end that has more beyond it, in pixels (0, the default: none): the content goes to
    * clear over that length, showing what is behind it, at the start once it has scrolled from there and at the end
    * while there is more to come, following the scroll and the viewport's size, never more than half the viewport.
    * The web masks the node (`mask-image`), the desktop clips it to a gradient, and Android fades its edges as its own
    * scrolling views do; Apple devices mask theirs; a Roku draws no fade. */
  val edgeFade: Var[Double] = own(Plain[Double](0.0))

  /** The room a rail's own scrollbar takes along its foot while it has more than shows, which what holds it adds to
    * its height so the scrollbar is under the content rather than over it: where the page draws one (the web,
    * but for a touch screen alone: `ScrollContainer.barRoom`) and `bar` is on, else 0 (a phone's lies over the
    * content and fades, and the other backends draw none). The content is that much shorter than the viewport, so a
    * rail never scrolls up and down. */
  val scrollbarRoom: Val[Double] = own(Val(ScrollContainer.room(horizontal, bar(), ScrollContainer.drawsBar,
    content.size.width() > size.width() + 0.5)))

  node.setScrollable(!horizontal, horizontal)
  node.setScrollbarColor(Component.css(scrollbar()))
  bar.attach(shown => node.setScrollbarShown(shown))
  wheelAlong.attach(on => if (horizontal) node.setWheelAlong(on))
  // across, the content is the viewport's size; along, as long as what it holds reaches, unless it is given a length (a
  // content with no length draws nothing on Android, which clips a view to its box)
  if (horizontal) {
    content.size.height := math.max(0.0, size.height() - scrollbarRoom())
    content.size.width := content.contentWidth()
    // and a row laid out in it runs the length of what it holds: mirrored for a right-to-left language within its
    // width instead, which is itself the reach of the children just mirrored, it shrank to its first child
    content.widthFollowsContent = true
    // what it holds runs on past the viewport, to be scrolled to: its words are not cut to the viewport
    content.textRunsOn = true
    // its start at the viewport's: in a right-to-left language the content's right end at the viewport's right, which
    // is also where a browser's own scroll starts (content overhanging the right of a right-to-left page's scroll could
    // not be scrolled to at all)
    val shifted = !Platform.nativeScroll()
    content.position.left := {
      val by = (if (shifted) offset() else 0.0) + past()
      if (fromRight()) size.width() - content.size.width() + by else 0.0 - by
    }
    // and a change of direction starts it again at its start, as a browser does; one run from its left stays put, and
    // the browser counts it from its left too
    if (followsDirection) follow(Direction.rtl, (_: Boolean) => scrollTo(0.0))
    else node.setLeftToRight()
  }
  else {
    content.size.width := size.width
    content.size.height := content.contentHeight()
  }
  children += content
  /** How long the fade is at each end now (`edgeFade`), as (start, end) along it: the start once it has scrolled from
    * there, the end while there is more to come, nothing where it all shows. */
  val fades: Val[(Double, Double)] = own(Val(ScrollContainer.ends(edgeFade(), offset(), furthest(),
    if (horizontal) size.width() else size.height())))
  // drawn by the node from its left or top: a rail from the right starts at its right
  private val faded: Val[(Double, Double)] = own(Val {
    val (start, end) = fades()
    if (fromRight()) (end, start) else (start, end)
  })
  faded.attach(f => node.setEdgeFade(horizontal, f._1, f._2))
  // the web scrolls the node itself (a wheel, a finger, the scrollbar, a smooth scroll): the offset follows it there
  // and the offset set (by the app, as anywhere else) scrolls the node there, as far as it goes: an offset the node
  // cannot reach is what it reached, so it never reads as where the page is not
  if (Platform.nativeScroll()) {
    node.onScrolled(() => offset @= node.scrolled(horizontal))
    offset.attach { at =>
      if (math.abs(at - node.scrolled(horizontal)) >= 0.5) {
        if (horizontal) node.setScrollLeft(at) else node.setScrollTop(at)
        val reached = node.scrolled(horizontal)
        if (math.abs(at - reached) >= 0.5) offset @= reached
      }
    }
  }

  // a focus moved by the keys, a remote or the app is brought into view; on the web one a pointer just moved is not,
  // since it lands where it was clicked or hovered, which is already in view
  // (what it is in drawn first, where it was out of view: the focus is never on something not drawn)
  follow(Focus.focused, (f: Option[Component]) => f.foreach { c =>
    if (holds(c)) showAll()
    if (holds(c) && (!Platform.nativeScroll() || Platform.remoteNavigation() || !Pointer.recent)) reveal(c)
  })
  // and a field being typed into in it kept in sight as the view grows shorter: the keyboard coming up, a rotation,
  // a fold (a browser scrolls a field into view itself; elsewhere nothing would)
  size.height.attach(_ => Focus.focused().filter(c => c.takesTyping && holds(c)).foreach(reveal), Priority.Low)
  // what comes into the content is culled, and what leaves it is let go: a child followed on after it had gone held it, and
  // all it held, for as long as this scroll lived
  content.children.attach(_ => recull())
  // and drawn or not as the viewport moves over it, or changes its length (on the web too, where the page scrolls it)
  offset.attach(_ => showAll())
  (if (horizontal) size.width else size.height).attach(_ => showAll())
  if (horizontal) {
    content.size.width.attach(_ => if (fromRight()) showAll())
    fromRight.attach(_ => showAll())
  }
  if (!Platform.nativeScroll()) {
    size.width.attach(_ => clip())
    size.height.attach(_ => clip())
    if (!horizontal) content.position.top := -offset() - past()
    furthest.attach { most =>
      if (offset() > most) offset @= most
      told()
    }
    // anything else setting the offset takes over from a glide
    offset.attach { at =>
      if (glideRun.nonEmpty && at != glideAt) stopGlide()
      told()
    }
    if (horizontal) fromRight.attach(_ => told())
    told()
    // the wheel moves it along its length, back along a rail from the right: a rail only by a sideways turn (or Shift
    // with the wheel, the desktops' way to turn it sideways), so a wheel turned down over it goes on to scroll what it
    // is in, as a browser's does; and what it cannot go the way of is left to what it is in (`Pointer.leaveWheel`): a
    // page down, holding a table that scrolls sideways, scrolls by a turn down over the table
    event.pointer.wheel.attach { e =>
      // as fast as it is told to go (`wheelSpeed`, `touchpadSpeed`), its own or the app's
      val k = ScrollContainer.speed(e, wheelSpeed(), touchpadSpeed())
      val across = (if (e.x != 0.0) e.x else if (e.shift || (horizontal && wheelAlong() && !e.ctrl)) e.y else 0.0) * k
      if (!horizontal) {
        val down = (if (e.x == 0.0 && e.shift) 0.0 else e.y) * k
        val took = goes(down)
        if (took) scrollBy(down)
        Pointer.leaveWheel(across = true, down = !took)
      }
      else {
        val by = if (fromRight()) -across else across
        val took = goes(by)
        if (took) scrollBy(by)
        Pointer.leaveWheel(across = !took || e.x == 0.0, down = !took || e.x != 0.0)
      }
    }
    if (horizontal && ScrollContainer.drawsThumb) {
      // its thin bar, while the pointer is over it, a moment after it scrolls, and while it is dragged (`placeThumb`)
      val b = new ScrollBar(this, vertical = false, to => scrollTo(to))
      b.standing = () => stand(b)
      thumbBar = Some(b)
      offset.attach(_ => placeThumb())
      furthest.attach(_ => placeThumb())
      size.width.attach(_ => placeThumb())
      size.height.attach(_ => placeThumb())
      bar.attach(_ => placeThumb())
      fromRight.attach(_ => placeThumb())
    }
    else if (!horizontal && ScrollContainer.drawsThumb) {
      // one down its side the same, made as it is first wanted: the pointer coming over what has more than shows, or it
      // scrolling (once made, it follows the pointer itself)
      event.pointer.over.attach(on => if (on && thumbBar.isEmpty) placeThumb())
      offset.attach(_ => placeThumb(scrolled = true))
      furthest.attach(_ => placeThumb())
      size.width.attach(_ => placeThumb())
      size.height.attach(_ => placeThumb())
      bar.attach(_ => placeThumb())
      follow(Direction.rtl, (_: Boolean) => placeThumb())
    }
    // a drag moves the content as it goes, from its first move, until it settles across the scroll (DragAxis): then
    // the content goes back to where the press found it and the drag is left to what it is in, or what is in it, a
    // rail in a list to the list. It follows at once rather than from the slop on, which held the content still for a
    // finger's first few pixels and then jumped it by them, a hitch at the start of every flick on a phone
    var dragFrom: Option[Double] = None
    var dragOffset = 0.0
    val axis = new DragAxis(!horizontal)
    // and a finger's flick carries on once it lifts, slowing as a phone's own scrolling does: whether it is a finger
    // is each press's own (`PointerEvent.finger`), so a touch laptop's finger flicks and its mouse drags
    var finger = false
    // where the pointer is along the drag, the way the offset runs against it (back along a rail from the right)
    def along(e: PointerEvent): Double = if (!horizontal) e.y else if (fromRight()) -e.x else e.x
    event.pointer.down.attach { e =>
      finger = e.finger
      // a finger put down stops whatever is moving the content; a press of the mouse, a glide it flicked
      if (finger) stopGlide() else flick.stop()
      dragFrom = Some(along(e))
      // (caught as it gives past an end, from as far past it as the finger would have been)
      dragOffset = offset() + (if (finger) stretch.map(_.hold()).getOrElse(0.0) else 0.0)
      axis.down(e.x, e.y)
      flick.down(along(e))
    }
    event.pointer.move.attach { e =>
      dragFrom.foreach { from =>
        val was = axis.across
        axis.move(e.x, e.y)
        if (!axis.across) {
          val to = dragOffset - (along(e) - from)
          scrollTo(to)
          // past an end: once the drag is known to be this scroll's, and only where it has anything to scroll
          if (finger) stretch.foreach(s => s.pull(
            if ((axis.along || s.pulled != 0.0) && furthest() > 0.5) to - offset() else 0.0))
          flick.at(along(e))
          // dragged further than a tap may, and the content moved: a scroll, whose release clicks nothing in it
          if (math.abs(along(e) - from) > ScrollPress.slop && offset() != dragOffset) ScrollPress.scrolled()
        }
        else if (!was) {
          scrollTo(dragOffset)
          stretch.foreach(s => if (s.pulled != 0.0) s.pull(dragOffset - offset()))
        }
      }
    }
    event.pointer.up.attach { _ =>
      if (finger && dragFrom.nonEmpty) {
        if (stretch.exists(_.pulled != 0.0)) stretch.foreach(_.release(if (axis.across) 0.0 else flick.thrown))
        else if (!axis.across) flick.lift()
      }
      dragFrom = None
    }
    // its keys (`ScrollContainer.keys`) are heard, not kept: an arrow scrolls it and goes on to the focus layer
    event.key.down.attach(k => keys.find(k, this).foreach(f => f()))
  }

  /** Its keys (`ScrollContainer.keys`), to rebind, unbind or add to here alone: heard as they come to it, and left to go
    * on (an arrow scrolls it, and the focus moves as ever). */
  lazy val keys: everyui.seam.Keys[ScrollContainer] = ScrollContainer.keys.derive()
  // (heard only where it has the focus itself)
  override def keysListed: List[everyui.keymap.Command] = if (focused()) keys.listed(this) else Nil

  // what the arrow `k` (or a page key) does to it, as it lies: along it a step, a page 0.9 of the view
  private[component] def keyed(k: Key): Option[() => Unit] = {
    val on = if (fromRight()) Key.ArrowLeft else if (horizontal) Key.ArrowRight else Key.ArrowDown
    val back = if (fromRight()) Key.ArrowRight else if (horizontal) Key.ArrowLeft else Key.ArrowUp
    if (k == on) Some(() => stride(step()))
    else if (k == back) Some(() => stride(-step()))
    else if (k == Key.PageDown) Some(() => page(1))
    else if (k == Key.PageUp) Some(() => page(-1))
    else None
  }

  /** How far an arrow moves it, and over how long, in seconds (0: at once). A page of text read with a remote wants a
    * long stride that glides, so the eye can follow where the words went. */
  val step: Var[Double] = own(Plain[Double](40.0))
  val glide: Var[Double] = own(Plain[Double](0.0))

  private def stride(delta: Double): Unit = glideTo((if (glideRun.nonEmpty) glideAim else offset()) + delta, glide())

  /** A page on (`by` 1) or back (-1), as the page keys move it: nine tenths of what shows, so a line of what showed
    * still shows. */
  def page(by: Int): Unit = scrollBy(by * (if (horizontal) size.width() else size.height()) * 0.9)
  def scrollBy(delta: Double): Unit = scrollTo(offset() + delta)
  def scrollTo(to: Double): Unit = {
    if (Platform.nativeScroll()) {
      if (horizontal) node.setScrollLeft(to) else node.setScrollTop(to)
    }
    else {
      stopGlide()
      offset @= math.max(0.0, math.min(furthest(), to))
    }
  }

  /** Scroll to `to` over `seconds`, easing out as it arrives (0: at once). The web glides as its browser does. Half as
    * long at Reduced, and at once at Minimal (`everyui.perf.Quality`). */
  def glideTo(to: Double, seconds: Double): Unit =
    if (seconds <= 0.0 || !everyui.perf.Quality.glides) scrollTo(to)
    else if (Platform.nativeScroll()) node.scrollSmoothly(to, horizontal)
    else {
      stopGlide()
      val aim = math.max(0.0, math.min(furthest(), to))
      if (math.abs(aim - offset()) >= 0.5) {
        glideAim = aim
        val move = PartialAnimate(() => offset(), (d: Double) => { glideAt = d; offset @= d }, () => aim)
          .in((seconds * 1000.0).toLong.millis).easing(Easing.cubicOut)
        glideRun = Some(sequential(move, synchronous { glideRun = None }).start())
      }
      else offset @= aim
    }

  private def stopGlide(): Unit = {
    glideRun.foreach(_.cancel())
    glideRun = None
    flick.stop()
  }

  // how far it has scrolled from its top or its left on the screen, and how far it can, told to the platform where this
  // moves the content (`RenderNode.setScrolled`): a finger's drag along it on Android is left to the scroll it is in
  // where it cannot go the way the drag would take it (a table's rows as tall as they are, in a chat's message)
  // (with what it is drawn past an end, where it gives there: the platform's mark of where it is shortens)
  private def told(): Unit = {
    val at = offset() + (if (stretch.isEmpty) 0.0 else stretch.get.pulled)
    node.setScrolled(if (fromRight()) furthest() - at else at, furthest())
  }

  /** Where `reveal` puts what it brings into view, as a share of the room the viewport has around it: 0 at the start,
    * 0.5 in the middle (as a television's focus is followed), 1 at the end. None scrolls the least that shows it.
    * Unless set, what `ScrollContainer.revealAlignDefault` says. */
  val revealAlign: Var[Option[Double]] = own(Var(ScrollContainer.revealAlignDefault()))

  /** How long `reveal` glides for, in seconds (0: it jumps). Unless set, what `ScrollContainer.revealGlideDefault`
    * says. */
  val revealGlide: Var[Double] = own(Var(ScrollContainer.revealGlideDefault()))

  /** Bring `c` (a component under `content`) into view: where `revealAlign` says, else by the least that shows all of
    * it, with a margin. Either way no further than the content goes, so the first and the last are shown at the ends
    * rather than in the middle, and something longer than the viewport shows from its start.
    *
    * It glides for `revealGlide`, unless the way is more than twice the viewport: a glide that long is a blur of what
    * is passed (and on a television, a great deal to draw), so it jumps. */
  def reveal(c: Component): Unit = {
    val length = if (horizontal) c.size.width() else c.size.height()
    // from the content's start, which is its right end in a rail running from the right
    val left = c.absoluteLeft - content.absoluteLeft
    val start =
      if (fromRight()) content.size.width() - left - length
      else if (horizontal) left
      else c.absoluteTop - content.absoluteTop
    val along = if (horizontal) size.width() else size.height()
    val at = if (Platform.nativeScroll()) node.scrolled(horizontal) else if (glideRun.nonEmpty) glideAim else offset()
    val margin = revealMargin()
    val to = revealAlign() match {
      // the margin is left at the start whatever the alignment: at 0, what sits above it (a rail's name) shows too
      case Some(share) if length + margin < along => start - margin - (along - length - margin) * share
      case Some(_) => start - margin
      case None =>
        // (a margin cut to what is left where it and the whole of `c` do not both fit, so all of `c` shows where it can)
        if (length + margin >= along) start - math.max(0.0, math.min(margin, (along - length) / 2.0))
        else if (start < at + margin) start - margin
        else if (start + length > at + along) start + length - along + 16.0
        else at
    }
    val far = math.abs(to - at) > along * 2.0
    if (math.abs(to - at) >= 0.5) glideTo(to, if (far) 0.0 else revealGlide())
  }

  /** The span from `from` (on the screen, as `absoluteTop`, or `absoluteLeft` along a rail), `length` long, of what it
    * holds brought into view by the least that shows it, at once, in whole pixels outward: nothing moves where it shows
    * already, and one longer than the viewport shows from its start. As a field's caret is followed after an edit
    * (`InputView`), where `reveal` would leave a margin and glide. Where it has to move, the wider span `around` (holding it)
    * is shown in its place if it fits: a field's edge beside its first or last line. */
  private[everyui] def revealSpan(from: Double, length: Double, around: Option[(Double, Double)] = None): Unit = {
    val along = if (horizontal) size.width() else size.height()
    if (along > 0.0) {
      val at = if (Platform.nativeScroll()) node.scrolled(horizontal) else if (glideRun.nonEmpty) glideAim else offset()
      def aim(from: Double, length: Double): Double = {
        val left = from - (if (horizontal) content.absoluteLeft else content.absoluteTop)
        val start = if (fromRight()) content.size.width() - left - length else left
        val a = math.floor(start)
        val b = math.ceil(start + length)
        if (a < at) a else if (b > at + along) math.min(a, b - along) else at
      }
      val line = aim(from, length)
      if (math.abs(line - at) >= 0.5) {
        val to = around match {
          case Some((f, l)) if l <= along => aim(f, l)
          case _ => line
        }
        scrollTo(to)
      }
    }
  }

  /** What is out of sight is not drawn: a rail of a hundred cards would otherwise be a hundred nodes for the platform
    * to draw every frame, which a television has no time for. A child keeps its place and its size either way, and
    * half a screen of slack on each side means one is drawn before it can be seen (a whole screen each way was two
    * more screens of cards for a Roku to draw); a quarter at Reduced and a tenth at Minimal (`everyui.perf.Quality`).
    *
    * Worked out for every child in one pass as the viewport moves, rather than each child's `visible` bound to the
    * offset: a glide moves the offset every frame, and a rail of cards each working out its own (a reactive value apiece,
    * its reads followed) cost a Roku more than the rest of the frame.
    *
    * A child's own `visible` is left to the app: out of sight it is marked so (`Component.scrollOut`), and what the app
    * hid stays hidden, in view and out of it. On the web, where the page scrolls the node itself, a child out of sight is
    * hidden from the page instead (`RenderNode.setCulled`: laid out and drawn no more), and found again by the browser's
    * find in page, which brings it into view. Either way its pictures are let go until it comes back. Whatever holds the
    * focus is drawn wherever it is. */
  private def cull(c: Component): Unit = if (!culls(c)) {
    // looked at again as its place or its length along changes
    val placed = (if (horizontal) c.position.left else c.position.top).attach(_ => show(c))
    val length = (if (horizontal) c.size.width else c.size.height).attach(_ => show(c))
    culling = culling.updated(c, () => {
      (if (horizontal) c.position.left else c.position.top).reactions -= placed
      (if (horizontal) c.size.width else c.size.height).reactions -= length
    })
    show(c)
  }

  /** Whether `c` is drawn, for where the viewport is now. */
  private def show(c: Component): Unit = {
    val along = if (horizontal) size.width() else size.height()
    showIn(c, along, viewAt(along), everyui.perf.Quality.slack, keeper())
  }

  // the child of the content the focus is in, if it is in one: drawn wherever it is
  private def keeper(): Option[Component] = Focus.focused().flatMap { f =>
    var at: Option[Component] = Some(f)
    var found: Option[Component] = None
    while (found.isEmpty && at.nonEmpty) {
      if (at.get.parent().exists(_ eq content)) found = at
      at = at.flatMap(_.parent())
    }
    found
  }

  // where the viewport is over the content, `along` long, from its left in a rail running from the right
  private def viewAt(along: Double): Double = if (fromRight()) content.size.width() - along - offset() else offset()

  private def showIn(c: Component, along: Double, at: Double, slack: Double, kept: Option[Component]): Unit = {
    val start = if (horizontal) c.position.left() else c.position.top()
    val end = start + (if (horizontal) c.size.width() else c.size.height())
    val on = (end > at - along * slack && start < at + along * (1.0 + slack)) || kept.exists(_ eq c)
    // (on the web, nothing hidden before the viewport has a length: what it holds is still being laid out)
    if (Platform.nativeScroll()) {
      if (outOfPage.contains(c) == (on || along <= 0.0)) seen(c, on || along <= 0.0)
    }
    else if (c.scrolledOut == on) {
      c.scrollOut(!on)
      // (what the app hid takes its pictures up as the app shows it: `shownByApp`)
      if (!on || c.notHidden) ImageView.showing(c, on)
    }
  }

  // on the web, `c` hidden from the page or shown in it again, with its pictures, unless the app hid it itself; found
  // by the browser's find in page, it is shown, and the page scrolls to it
  private def seen(c: Component, on: Boolean): Unit = {
    outOfPage = if (on) outOfPage - c else outOfPage + c
    c.node.setCulled(!on, () => if (outOfPage.contains(c)) seen(c, true))
    if (c.notHidden) ImageView.showing(c, on)
  }
  /** `c`, one of what it holds, shown or hidden by the app (`visible`) while in its view: its pictures drawn again, or,
    * off the web, let go until it is shown. */
  private[everyui] def shownByApp(c: Component, on: Boolean): Unit =
    if (culls(c) && (if (on) !outOfPage.contains(c) else !Platform.nativeScroll())) ImageView.showing(c, on)
  // the children hidden from the page (the web)
  private var outOfPage: Set[Component] = Set.empty

  /** Every child culled, for where the viewport is now (each of the content's children is). */
  private def showAll(): Unit = {
    val all = culled
    val along = if (horizontal) size.width() else size.height()
    val at = viewAt(along)
    val slack = everyui.perf.Quality.slack
    val kept = keeper()
    var i = 0
    while (i < all.length) {
      showIn(all(i), along, at, slack, kept)
      i += 1
    }
  }

  // the children culled, each with what stops it following the viewport
  private var culling: Map[Component, () => Unit] = Map.empty
  /** Whether `c` is one of what it holds, culled as the viewport moves. */
  private[everyui] def culls(c: Component): Boolean = culling.contains(c)
  /** Whether `c`, one of what it holds, is out of sight now for being out of its view, whatever the app says of it: its
    * pictures drawn again as it comes back into it (`ImageView.showing`). */
  private[everyui] def outOfView(c: Component): Boolean = culls(c) && (c.scrolledOut || outOfPage.contains(c))
  // the content's children as they were last culled
  private var culled: Vector[Component] = Vector.empty

  /** The content's children culled as they are now: worked out from what was culled last, not from a change's own previous
    * value, which need not be what was there (a change made deep in a chain of changes is heard late, or is dropped for a
    * later one, whose previous value is then a list that never was). */
  private def recull(): Unit = {
    val now = content.children()
    if (!(now eq culled)) {
      val was = culled
      culled = now
      ContainerFeature.missing(was, now).foreach(uncull)
      ContainerFeature.missing(now, was).foreach(cull)
    }
  }

  /** A child taken out of the content is no longer culled: drawn wherever it goes, where the app has it shown, and no
    * longer following the viewport (which would otherwise hold it for as long as this lived). */
  private def uncull(c: Component): Unit = culling.get(c).foreach { stop =>
    culling = culling - c
    stop()
    // (its pictures come back as it comes on the screen: `ImageView.holding`. What is taken apart with this is left)
    if (!c.takenApart && !content.takenApart) c.scrollOut(false)
    // (on the web, shown in the page again wherever it goes)
    if (outOfPage.contains(c)) {
      outOfPage = outOfPage - c
      c.node.setCulled(false, () => ())
      if (c.notHidden) ImageView.showing(c, true)
    }
  }

  /** Whether `c` is somewhere under `content`. */
  private def holds(c: Component): Boolean = {
    var at: Option[Component] = Some(c)
    var found = false
    while (!found && at.nonEmpty) {
      if (at.exists(_ eq content)) found = true
      at = at.flatMap(_.parent())
    }
    found
  }

  private def clip(): Unit = clipTo(size.width(), size.height())

  // whether moving it by `by` moves it at all: not past either end, nor a turn of nothing
  private def goes(by: Double): Boolean = (by > 0.0 && offset() < furthest() - 0.5) || (by < 0.0 && offset() > 0.5)

  // Its thin bar where the platform draws no scrollbar of its own (the desktop's Qt and JavaFX, `drawsThumb`): the
  // ScrollBar any scroll of its own draws, along a rail's foot or down the side of one that scrolls down, shown while
  // there is more than shows and `bar` is on, as long as the pointer is over it, a moment after it scrolls (as a box of
  // lines' thin bar lingers, EuiThinBar on Qt), and while it is dragged, which scrolls it, back from the right in a rail
  // from the right. It lies over the content, beside it among the viewport's children: no part of what scrolls.
  /** Its thin bar's handle, while the desktop shows it (`placeThumb`): None until first shown. */
  private[everyui] def thumbShown: Option[Container] = thumbBar.flatMap(_.thumbShown)

  /** Its thin bar's track, beside the handle, while it shows: only down the side. */
  private[everyui] def trackShown: Option[Container] = thumbBar.flatMap(_.trackShown)

  private def placeThumb(scrolled: Boolean = false): Unit = {
    if (!horizontal && thumbBar.isEmpty && bar() && furthest() > 0.5 && (scrolled || event.pointer.over())) {
      val b = new ScrollBar(this, vertical = true, to => scrollTo(to), Some(way => scrollBy(way * size.height())))
      b.standing = () => stand(b)
      thumbBar = Some(b)
    }
    thumbBar.foreach { b =>
      val along = if (horizontal) size.width() else size.height()
      b.place(offset(), along + furthest(), along, bar(), fromRight())
    }
  }

  // where the bar stands: one down its side, in from its edge, clear of the bar of anything it holds that lies along the
  // same edge (a list as wide as it); and either, short of the corner it would share with the bar of a scroll the other
  // way that it is in (a rail as wide as its page, with the page's bar down its side)
  private def stand(b: ScrollBar): Unit = {
    val rtl = Direction.rtl()
    if (!horizontal) b.aside = content.children().foldLeft(0.0)((most, c) => math.max(most, taken(c, rtl)))
    val corner = if (cornered(rtl)) ScrollBar.breadth else 0.0
    b.inset = if (horizontal && rtl) 0.0 else corner
    b.lead = if (horizontal && rtl) corner else 0.0
  }

  // whether a scroll the other way that this is in has its bar along the edge the end of this one's runs into
  private def cornered(rtl: Boolean): Boolean = {
    var at = parent()
    var found = false
    while (!found && at.nonEmpty) {
      found = at.get match {
        case s: ScrollContainer if s.horizontal != horizontal && s.bar() && s.furthest() > 0.5 =>
          val apart =
            if (!horizontal) s.absoluteTop + s.size.height() - absoluteTop - size.height()
            else if (rtl) absoluteLeft - s.absoluteLeft
            else s.absoluteLeft + s.size.width() - absoluteLeft - size.width()
          math.abs(apart) < ScrollBar.breadth
        case _ => false
      }
      at = at.get.parent()
    }
    found
  }

  // how far in from this one's edge the bars down the sides of `c` and what it holds reach (0: none there)
  private def taken(c: Component, atLeft: Boolean): Double = if (!c.saidShown) 0.0 else {
    val in =
      if (atLeft) c.absoluteLeft - absoluteLeft
      else absoluteLeft + size.width() - c.absoluteLeft - c.size.width()
    if (in >= ScrollBar.breadth) 0.0
    else {
      val within = c.asContainer match {
        case Some(box) => box.children().foldLeft(0.0)((most, one) => math.max(most, taken(one, atLeft)))
        case None => 0.0
      }
      if (c.barDown && in > -ScrollBar.breadth) math.max(within, in) + ScrollBar.breadth else within
    }
  }

  override private[everyui] def barDown: Boolean = !horizontal && bar() && furthest() > 0.5
}

object ScrollContainer {
  private def command(id: String, word: String, key: Key, chord: String): everyui.seam.KeyCommand[ScrollContainer] =
    new everyui.seam.KeyCommand[ScrollContainer](id, () => everyui.i18n.Words(word),
      List(everyui.keymap.Chord.parse(chord)), _.keyed(key))

  /** Every scroll's keys (`everyui.seam.Keys`), heard as they come to it and left to go on: the arrows along it a step
    * (`step`, over `glide`), the way its content runs ("scroll.down", "scroll.up", "scroll.right", "scroll.left"), and
    * Page Down and Up 0.9 of the view ("scroll.pageDown", "scroll.pageUp"). */
  val keys: everyui.seam.Keys[ScrollContainer] = everyui.seam.Keys[ScrollContainer](
    command("scroll.down", "keys.down", Key.ArrowDown, "ArrowDown"),
    command("scroll.up", "keys.up", Key.ArrowUp, "ArrowUp"),
    command("scroll.right", "keys.scrollRight", Key.ArrowRight, "ArrowRight"),
    command("scroll.left", "keys.scrollLeft", Key.ArrowLeft, "ArrowLeft"),
    command("scroll.pageDown", "keys.pageDown", Key.PageDown, "PageDown"),
    command("scroll.pageUp", "keys.pageUp", Key.PageUp, "PageUp"))

  /** The app's values every scroll follows until it is given its own: a ScrollContainer, a VirtualList (and the tables
    * and logs over one), a PdfView's pages. */
  object defaults {
    /** How far a mouse wheel's notch scrolls, as a multiple of the platform's own distance for one (1: Chrome's on the
      * same platform under Qt, 120 pixels on Linux, 100 on Windows, times the system's lines over three; 40 on JavaFX and
      * Android). A scroll's own `wheelSpeed`, once set, takes its place. */
    val wheelSpeed: Policy[Double] = new Policy[Double](1.0)
    /** How far a touchpad's turn scrolls, as a multiple of the pixels the platform gives for it (1: as they come). A
      * scroll's own `touchpadSpeed`, once set, takes its place. */
    val touchpadSpeed: Policy[Double] = new Policy[Double](1.0)
  }

  /** What a wheel's turn `e` is multiplied by in a scroll going at `wheel` and `touchpad` (its `wheelSpeed` and
    * `touchpadSpeed`): the one for a touchpad where the platform says it is one (`PointerEvent.fine`), else the wheel's. */
  def speed(e: PointerEvent, wheel: Double, touchpad: Double): Double = if (e.fine) touchpad else wheel

  /** Where a ScrollContainer's `reveal` puts the focus unless it says otherwise, for an app to set once before it
    * builds any: a television's wants 0.5, the focus followed down the middle of the screen. */
  val revealAlignDefault: Var[Option[Double]] = Var(None)

  /** How long a ScrollContainer's `reveal` glides unless it says otherwise, in seconds (0: it jumps). */
  val revealGlideDefault: Var[Double] = Var(0.0)

  /** How much room a rail keeps under its content for the page's scrollbar where it draws one: the web's thin one is
    * 8 to 11 pixels. */
  val barRoom: Double = 12.0

  /** The room a rail keeps for its scrollbar (`scrollbarRoom`): `barRoom` where it is a rail, its bar shows, the
    * platform draws one and the content runs past it; else none. */
  def room(horizontal: Boolean, bar: Boolean, draws: Boolean, over: Boolean): Double =
    if (horizontal && bar && draws && over) barRoom else 0.0

  /** The fades at the start and the end of a scroll `offset` along, as far as `furthest`, `along` long, that fades
    * `fade` at an end with more beyond it: none at all where everything shows, and never more than half its length. */
  def ends(fade: Double, offset: Double, furthest: Double, along: Double): (Double, Double) =
    if (fade <= 0.0 || furthest <= 0.5) (0.0, 0.0)
    else {
      val length = math.max(0.0, math.min(fade, along / 2.0))
      (if (offset > 0.5) length else 0.0, if (offset < furthest - 0.5) length else 0.0)
    }

  // whether a scroll draws its own thin bar (`placeThumb`): on the desktop, whose platforms draw none for it
  private[component] def drawsThumb: Boolean = Platform.kind == everyui.PlatformKind.Desktop && !Platform.nativeScroll()

  // whether the platform draws a scrollbar a rail must keep room for: the web's, but where only a finger points (a
  // phone's lies over the content and fades)
  private[component] def drawsBar: Boolean = Platform.nativeScroll() && !(Platform.touchSupport() && !Platform.pointerSupport())
}

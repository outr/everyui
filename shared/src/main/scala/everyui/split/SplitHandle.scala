package everyui.split

import everyui.Color
import everyui.component.Container
import everyui.component.types.{SemanticRange, Semantics}
import everyui.event.{Key, PointerEvent}
import everyui.i18n.{Direction, Words}
import everyui.keymap.Chord
import everyui.render.Platform
import everyui.seam.{KeyCommand, Keys}
import everyui.theme.{FocusLook, Theme}
import everyui.ui
import reactify.*

/** What a pointer drags to share room out between two parts (`SplitPane`, `StackedPanes`): a rule down its middle, lit
  * in the accent while the pointer is over it, it is focused or it is held, and the resize cursor. Pressed, it tells
  * `pressed`; dragged, it tells `dragged` how far it has gone from where it was pressed (once past a couple of pixels,
  * mirrored across in a right-to-left language), over the whole screen, since a browser tells only what is under the
  * pointer that it moved; `clicked` hears each click on it, `moved` saying whether the press before it dragged, and
  * `doubleClicked` two that dragged nothing close together. The keys reach it (Tab, in reading order between the parts
  * it divides), except where a remote moves the focus: the arrows along it tell `nudged` the way (1 on, to the reading
  * direction's end or down, -1 back), four times as far with Shift or as Page Up and Page Down; Home and End tell
  * `ended` (-1 as far back as it goes, 1 as far on); and Enter tells `entered`. A screen reader hears it as a divider,
  * where its owner says it stands (`value`). Its owner sizes and places it. */
class SplitHandle(val vertical: Boolean) extends Container {
  /** Whether a pointer has hold of it. */
  val grabbed: Var[Boolean] = own(Var(false))
  /** Whether the rule shows at rest, in the border's colour; without it, it shows only while lit. */
  val ruled: Var[Boolean] = own(Var(true))
  /** Where the rule lies across it, from its top (or its start): in its middle where this is less than 0. */
  val ruleAt: Var[Double] = own(Var(-1.0))
  val lit: Val[Boolean] = own(Val(focusShown() || event.pointer.over() || grabbed()))
  /** A press on it, before any drag. */
  val pressed: Channel[PointerEvent] = Channel[PointerEvent]
  /** How far it has been dragged from where it was pressed, in pixels along the way it moves. */
  val dragged: Channel[Double] = Channel[Double]
  val clicked: Channel[PointerEvent] = Channel[PointerEvent]
  val doubleClicked: Channel[PointerEvent] = Channel[PointerEvent]
  val nudged: Channel[Double] = Channel[Double]
  val entered: Channel[Unit] = Channel[Unit]
  /** Home (-1) or End (1): as far back, or on, as it goes. */
  val ended: Channel[Double] = Channel[Double]
  /** Where it stands, for a screen reader: its owner's to say (a split's first side as a percentage). */
  val value: Var[Option[SemanticRange]] = own(Var(None))
  private var from: Double = 0.0
  private var dragging: Boolean = false
  private var lastClick: Double = -1000.0
  private var tappedAt: Double = -1000.0

  // the rule drawn down the middle, heavier while it is lit, and in the app's focus look's ring while its focus is
  // shown (`Theme.focusLook`)
  private val line: Container = new Container {
    backgroundColor := (if (SplitHandle.this.focusShown()) FocusLook.ringOf(Theme.accent())
      else if (lit()) Theme.accent() else if (ruled()) Theme.border() else Color.Clear)
  }
  cursor @= (if (vertical) "row-resize" else "col-resize")
  touchDrags @= true
  focusable @= !Platform.remoteNavigation()
  // a click on it (to fold a side) leaves the focus in the side it was in
  clickLeavesFocus = true
  semantics := Semantics("separator", label = Words.divider, range = value())
  if (vertical) {
    line.size.width := size.width()
    line.size.height := (if (focusShown()) FocusLook.widthOf(2.0) else if (lit()) 2.0 else 1.0)
    line.position.top := (if (ruleAt() >= 0.0) ruleAt() else size.height() / 2.0) - line.size.height() / 2.0
  }
  else {
    line.size.height := size.height()
    line.size.width := (if (focusShown()) FocusLook.widthOf(2.0) else if (lit()) 2.0 else 1.0)
    line.position.left := (if (ruleAt() >= 0.0) ruleAt() else size.width() / 2.0) - line.size.width() / 2.0
  }
  children += line

  // what catches the pointer while it drags, over the whole screen
  private val catcher: Container = new Container {
    size.width := window.root.size.width()
    size.height := window.root.size.height()
    cursor @= (if (vertical) "row-resize" else "col-resize")
  }

  /** Its keys (`SplitHandle.keys`): the arrows along it, the page keys, Home, End and Enter, where it takes the focus.
    * To rebind, unbind or add to here alone. */
  val keys: Keys[SplitHandle.KeyCtx] = SplitHandle.keys.derive()
  override def keysFor(e: everyui.event.KeyEvent): Option[() => Unit] = keys.find(e, new SplitHandle.KeyCtx(this, e))
  override def keysListed: List[everyui.keymap.Command] =
    keys.listed(new SplitHandle.KeyCtx(this, everyui.event.KeyEvent(Key.Other, "")))

  /** Whether the press before the last click dragged it. */
  def moved: Boolean = dragging

  event.pointer.down.attach { e =>
    e.consume()
    from = at(e)
    grabbed @= true
    dragging = false
    window.root.children += catcher
    pressed @= e
  }
  event.pointer.move.attach(drag)
  catcher.event.pointer.move.attach(drag)
  event.pointer.up.attach(e => release(Some(e)))
  catcher.event.pointer.up.attach(e => release(Some(e)))
  // a press let go without a drag is a click, told as it lets go: a browser sends its own click to what holds both the
  // handle and the catcher the press put over it, never to the handle; where the platform's own click comes too, just
  // after, it is the same one
  event.click.attach { e =>
    e.consume()
    if (Platform.ticks() - tappedAt > SplitHandle.sameClick) tap(e)
  }
  // (a press given straight to it: through the focus layer, a command runs where `keysFor` finds it)
  event.key.down.attach(k => keysFor(k).foreach(f => f()))
  // let go of, should it be taken apart while it is held
  onDispose(() => {
    release(None)
    catcher.dispose()
  })

  private def at(e: PointerEvent): Double = if (vertical) e.y else e.x

  private def drag(e: PointerEvent): Unit = if (grabbed()) {
    e.consume()
    val delta = (at(e) - from) * (if (!vertical && Direction.rtl()) -1.0 else 1.0)
    if (math.abs(delta) > 2.0) dragging = true
    if (dragging) dragged @= delta
  }

  private def release(up: Option[PointerEvent]): Unit = if (grabbed()) {
    grabbed @= false
    window.root.children -= catcher
    up.filter(_ => !dragging).foreach { e =>
      tappedAt = Platform.ticks()
      tap(e)
    }
  }

  private def tap(e: PointerEvent): Unit = {
    clicked @= e
    val now = Platform.ticks()
    if (!dragging && now - lastClick < SplitPane.doubleClick) {
      lastClick = -1000.0
      doubleClicked @= e
    }
    else lastClick = now
  }

  override def kind: String = "SplitHandle"
}

object SplitHandle {
  /** What a handle's key commands act on: the handle, and the press (Shift moving it four times as far). */
  final class KeyCtx(val handle: SplitHandle, val event: everyui.event.KeyEvent)

  private def command(id: String, word: String, chords: String*)(run: KeyCtx => Option[() => Unit]): KeyCommand[KeyCtx] =
    new KeyCommand[KeyCtx](id, () => Words(word), chords.toList.map(Chord.parse), run)
  // a step along it, four with Shift, where it lies `vertical` (Up and Down along it) or not (across)
  private def nudge(c: KeyCtx, vertical: Boolean, by: Double): Option[() => Unit] =
    if (c.handle.vertical != vertical) None else Some(() => c.handle.nudged @= by * (if (c.event.shift) 4.0 else 1.0))

  /** Every handle's keys (`everyui.seam.Keys`): Enter folds the side it gives ("split.fold"), Home and End move it to
    * its ends ("split.start", "split.end"), Page Up and Down four steps ("split.pageBack", "split.pageOn"), and the
    * arrows along it a step, four with Shift: Up and Down for one between a top and a bottom ("split.up",
    * "split.down"), the arrow the words run towards and the other for one between sides ("split.on", "split.back"). */
  val keys: Keys[KeyCtx] = Keys[KeyCtx](
    command("split.fold", "keys.fold", "Enter")(c => Some(() => c.handle.entered @= (()))),
    command("split.start", "keys.first", "Home")(c => Some(() => c.handle.ended @= -1.0)),
    command("split.end", "keys.last", "End")(c => Some(() => c.handle.ended @= 1.0)),
    command("split.pageBack", "keys.pageUp", "PageUp")(c => Some(() => c.handle.nudged @= -4.0)),
    command("split.pageOn", "keys.pageDown", "PageDown")(c => Some(() => c.handle.nudged @= 4.0)),
    command("split.up", "keys.up", "ArrowUp", "Shift+ArrowUp")(c => nudge(c, vertical = true, -1.0)),
    command("split.down", "keys.down", "ArrowDown", "Shift+ArrowDown")(c => nudge(c, vertical = true, 1.0)),
    command("split.back", "keys.previous", "Backward", "Shift+Backward")(c => nudge(c, vertical = false, -1.0)),
    command("split.on", "keys.next", "Onward", "Shift+Onward")(c => nudge(c, vertical = false, 1.0)))

  /** How soon after a press let go the platform's own click for it comes, in milliseconds: one sooner is the same. */
  val sameClick: Double = 250.0
}

package everyui.chat

import everyui.Color
import everyui.component.{Container, IconButton}
import everyui.component.types.Semantics
import everyui.event.{Key, KeyEvent}
import everyui.focus.Focus
import everyui.i18n.{Direction, Words}
import everyui.keymap.Chord
import everyui.layout.HorizontalLayout
import everyui.list.VirtualList
import everyui.render.Platform
import everyui.seam.{KeyCommand, Keys}
import everyui.theme.{Icons, Theme}
import reactify.*

/** The small row of buttons a `Transcript` shows beside one message at a time (`Transcript.messageActions`): one of
  * them for the whole transcript, moved to the message the pointer is over or the cursor is on, and drawn over the rows
  * rather than among them, so nothing moves or changes height as it comes and goes. It sits beside the bubble on the
  * side away from the edge it is at (after everybody else's, before one's own, mirrored right to left), and where there
  * is no room there, on the bubble's corner, above its words. It stays in view while any of the bubble shows.
  *
  * The arrows move along it, and on out of either end, up or down, Escape or Back go back to the transcript. An action
  * that says what it has `done` shows a tick for a moment, with the words as its tooltip, and has them read out.
  * `pressed` is told as a press goes down on one of the buttons, before its click lets the focus go. One that cannot be
  * done for now (`MessageAction.unavailable`) stays in its place drawn out of use (`Theme.dim`), says why in its
  * tooltip and its name, and shows the reason when pressed; it changes where it is as that does, the focus kept on
  * it. */
class MessageActions(list: VirtualList[ChatEntry], changed: () => Unit, away: () => Unit,
                     pressed: () => Unit = () => ()) extends Container {
  /** The message the actions are for, while they show. */
  val message: Var[Option[ChatEntry.Message]] = own(Var(None))
  // the row showing it, where it is made
  private val row: Var[Option[ChatRow]] = own(Var(None))
  private var shown: List[MessageAction] = Nil
  private var buttons: Vector[IconButton] = Vector.empty
  // the acknowledgement showing, if any, by its turn: a later one, or a move, puts it away
  private var turn: Int = 0
  // its room from the bubble and the transcript's edges, how far down it is nudged beside a bubble, the room in a
  // bubble over its words (`Theme.density`, `Transcript.defaults.look`), and its tick (`Icons.done`), read as made
  private val gap: Double = Theme.density().of(MessageActions.gap)
  private val edge: Double = Theme.density().of(MessageActions.edge)
  private val nudge: Double = Theme.density().of(4.0)
  private val bubblePadY: Double = Transcript.defaults.look().padY
  private val tick = Icons.done()
  // how faint a button out of use is (`Theme.dim`), read as it is made
  private val outOfUse: Double = Theme.dim().of(Theme.dim().disabled, 0.38)

  // where it goes, against the bubble of the row, in the transcript (the list's box): None where none of it shows
  private val after: Val[Boolean] = own(Val(message().exists(_.self) == Direction.rtl()))
  private def beside(left: Double, width: Double): Double =
    if (after()) left + width + gap else left - gap - size.width()
  private def fits(left: Double, width: Double): Boolean = {
    val at = beside(left, width)
    at >= edge && at + size.width() <= list.size.width() - edge
  }
  // how far `c` is from the start (`top`: the top) of the row `r` it is drawn in, through whatever holds it there (the
  // message's view, and around it what an app's decorators drew)
  private def inRow(c: everyui.component.Component, r: ChatRow, top: Boolean): Double = {
    var at = 0.0
    var on: Option[everyui.component.Component] = Some(c)
    while (on.exists(x => !(x eq r))) {
      val x = on.get
      at += (if (top) x.position.top() else x.position.left())
      on = x.parent()
    }
    at
  }
  private val across: Val[Double] = own(Val(row().flatMap(r => r.message.map(v => (r, v))).map { case (r, v) =>
    val b = v.bubble
    // (the message drawn after the room a transcript keeps for its rails)
    val left = inRow(b, r, top = false)
    val width = b.size.width()
    if (fits(left, width)) beside(left, width)
    else if (after()) math.max(edge, left + width - size.width())
    else math.min(list.size.width() - size.width() - edge, left)
  }.getOrElse(0.0)))
  private val down: Val[Option[Double]] = own(Val(row().flatMap(r => r.message.flatMap { v =>
    val b = v.bubble
    val top = r.position.top() + inRow(b, r, top = true)
    val height = b.size.height()
    val h = size.height()
    if (top + height <= 0.0 || top >= list.size.height()) None
    else {
      val fitting = fits(inRow(b, r, top = false), b.size.width())
      val wanted = if (fitting) top + math.max(0.0, math.min(nudge, (height - h) / 2.0))
        else top - h + bubblePadY
      Some(math.max(edge, math.min(list.size.height() - h - edge, wanted)))
    }
  })))
  private val buttonsMade: Var[Boolean] = own(Var(false))
  /** Whether it shows. */
  val showing: Val[Boolean] = own(Val(down().nonEmpty && buttonsMade()))

  position.left := across()
  position.top := down().getOrElse(0.0)
  visible := showing()
  layout @= Some(HorizontalLayout(Theme.density().of(2.0), middle = true))
  padding @= Theme.density().of(2.0)
  radius @= Theme.shape().corner(Theme.shape().overlay, 18.0)
  backgroundColor := Theme.raised()
  borderWidth @= 1.0
  borderColor := Theme.border()
  shadow @= Some(Theme.elevation().of(everyui.Shadow(0.0, 1.0, 4.0, Color.Black.withAlpha(0.18))))
  semantics := Semantics("toolbar", label = ChatWords.messageActions)
  // out of either end, up or down: back to the message
  List(Key.ArrowLeft, Key.ArrowRight, Key.ArrowUp, Key.ArrowDown).foreach(k => exitFocus(k, list))
  // (made now: the pointer going from the row onto these is still on the message)
  event.pointer.over.attach(on => if (!on) away())
  follow(Focus.focused, (_: Option[everyui.component.Component]) => changed())

  /** Whether the focus is on one of the buttons. */
  def holdsFocus: Boolean = Focus.focused().exists(f => Focus.within(f, this))

  /** Shown for `target` with `actions` (None: put away). */
  def show(target: Option[ChatEntry.Message], actions: List[MessageAction]): Unit = {
    val moved = target.map(_.id) != message().map(_.id)
    // moved by the pointer from under the focus: the focus goes back to the transcript, not on with the buttons
    if (moved && holdsFocus) list.focus()
    if (!same(actions, shown)) {
      buttons.foreach { b =>
        children -= b
        b.dispose()
      }
      buttons = actions.zipWithIndex.map { case (a, i) => button(a, i) }.toVector
      children ++= buttons
    } else {
      if (moved) settle()
      // the same buttons: one now out of use, or back in use, changed where it is (the focus stays on it)
      var i = 0
      while (i < buttons.length) {
        if (shown(i).unavailable != actions(i).unavailable) look(buttons(i), actions(i))
        i += 1
      }
    }
    shown = actions
    buttonsMade @= buttons.nonEmpty
    message @= target
    row @= target.flatMap(m => list.rowAt(list.indexOf(m.id)) match {
      case Some(r: ChatRow) if r.item().exists(_.id == m.id) => Some(r)
      case _ => None
    })
  }

  /** `r` handed another entry as the list scrolls: it shows the message, or no longer does. */
  def rowMoved(r: ChatRow): Unit = message().foreach { m =>
    if (r.item().exists(_.id == m.id)) {
      if (!row().exists(_ eq r)) row @= Some(r)
    } else if (row().exists(_ eq r)) row @= None
  }

  /** The action at `index` done, for the message they show for, and acknowledged where it says what it has done. */
  def run(index: Int): Unit = if (index >= 0 && index < shown.length) {
    val a = shown(index)
    // out of use: the reason shown, nothing done
    if (a.unavailable.nonEmpty) a.unavailable.foreach(why => Transcript.refuse(why))
    else {
      a.action()
      acknowledge(index, a)
    }
  }

  // `a`, at `index`, acknowledged where it says what it has done
  private def acknowledge(index: Int, a: MessageAction): Unit = {
    if (a.done.nonEmpty) buttons.lift(index).foreach { b =>
      turn += 1
      val mine = turn
      b.icon.icon @= tick
      b.tooltip @= a.done
      b.semantics @= Semantics.button(a.done)
      Platform.announce(a.done)
      Platform.after(MessageActions.acknowledged, () => if (mine == turn) settle())
    }
  }

  /** The buttons, in order. */
  def actionButtons: Vector[IconButton] = buttons

  // every button as its action has it, no acknowledgement showing
  private def settle(): Unit = {
    turn += 1
    buttons.zip(shown).foreach { case (b, a) =>
      b.icon.icon @= a.icon
      worded(b, a)
    }
  }

  private def same(a: List[MessageAction], b: List[MessageAction]): Boolean = a.length == b.length &&
    a.zip(b).forall { case (x, y) => x.icon == y.icon && x.said == y.said && x.done == y.done }

  // its tooltip and its name to a screen reader, `a`'s words as they read, following the language where they do, and
  // the reason after them where it cannot be done (`MessageAction.offered`)
  private def worded(b: IconButton, a: MessageAction): Unit = {
    b.tooltip := a.offered
    b.semantics := Semantics.button(a.offered)
  }

  // `b` drawn as `a` stands: out of use, faint and saying so to whatever reads the screen (the focus still reaches it,
  // and a press shows why), or in use
  private def look(b: IconButton, a: MessageAction): Unit = {
    b.opacity @= (if (a.unavailable.nonEmpty) outOfUse else 1.0)
    b.disabled @= a.unavailable.nonEmpty
    worded(b, a)
  }

  private def button(a: MessageAction, index: Int): IconButton = {
    val b = new IconButton(a.icon, a.said, () => run(index))
    if (a.unavailable.nonEmpty) look(b, a)
    else if (a.words.nonEmpty) worded(b, a)
    b.focusable := showing()
    b.event.pointer.down.attach(_ => pressed())
    b
  }

  /** Its keys (`MessageActions.keys`), heard from the button with the focus, to rebind, unbind or add to here alone. */
  lazy val keys: Keys[MessageActions] = MessageActions.keys.derive()
  override def keysFor(e: KeyEvent): Option[() => Unit] = keys.find(e, this)
  override def keysListed: List[everyui.keymap.Command] = keys.listed(this)
  // back to the transcript
  private[chat] def leave(): Unit = list.focus()

  override def kind: String = "MessageActions"
}

object MessageActions {
  /** Every message's row of actions' keys (`everyui.seam.Keys`): Escape or Back from one of its buttons goes back to the
    * transcript ("messageActions.out"). */
  val keys: Keys[MessageActions] = Keys[MessageActions](
    new KeyCommand[MessageActions]("messageActions.out", () => Words("keys.close"), Chord("Escape") :: Chord.back,
      a => Some(() => a.leave())))

  /** Space between the bubble and the buttons, and kept from the transcript's edges. */
  val gap: Double = 6.0
  val edge: Double = 4.0
  /** How long an acknowledgement ("Copied") shows, in seconds. */
  val acknowledged: Double = 1.5
}

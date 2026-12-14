package everyui.chat

import everyui.component.{Button, ButtonStyle, Component, Container, IconButton, Row, ScrollContainer, TextView}
import everyui.event.{Key, KeyEvent}
import everyui.focus.Focus
import everyui.font.MaterialIcon
import everyui.kit.Mirror
import everyui.menu.{Menu, MenuItem}
import everyui.i18n.Words
import everyui.keymap.Chord
import everyui.render.Platform
import everyui.seam.{Action, KeyCommand}
import everyui.theme.{Icons, Theme}
import reactify.*

/** A [[Composer]]'s queue as it shows over its field: a line saying how many messages wait (and, while the queue is
  * paused, that it is, with its actions), then what is drawn for each (`Composer.queueChip`: by default a [[QueueChip]]),
  * the app's own first (`Composer.held`), then the composer's, in the order they will go, which scrolls past
  * `queueMaxHeight`. One of the composer's is dragged by its handle into another place, or moved with Alt+Up and
  * Alt+Down; the arrows go from chip to chip, and Down from the last (or Escape from any) to `field`. What a chip asks
  * for, an edit or a removal, is its actions' (`Composer.draftActions`); a move it makes itself, on the queue.
  *
  * Paused, the line ends in Resume and the composer's `pausedActions` (by default Send next, while the composer can
  * send it, and Clear queue, then the app's `queueActions`), in that order; where they do not all fit beside the words,
  * Resume stays and those after it that do not fit go, in order, into a ⋮ menu at the end. Left and Right go along
  * them, Down to the first chip and Up from it to Resume. */
class DraftQueue(composer: Composer, plainField: Component) extends Container {
  // the field written in now: the plain one, or the rich one while the composer's `rich` is on
  private def field: Component = composer.input.stop
  private val queue: Var[List[Draft]] = composer.queue
  private val paused: Val[Boolean] = composer.queuePaused
  private val held: Val[List[HeldDraft]] = composer.held
  // its sizes (`Theme.density`, `Theme.typeScale`), its chips' (`QueueChip.defaults.look`) and its glyphs (`Icons`),
  // read as it is made
  private val chipLook: QueueChipLook = QueueChip.defaults.look()
  private val spacing: Double = Theme.density().of(DraftQueue.spacing)
  private val apart: Double = Theme.density().of(8.0)
  private val headerTall: Double = Theme.density().of(26.0)
  private val linePoints: Double = Theme.typeScale().size(Theme.typeScale().small, 12.0)
  private val actionPoints: Double = Theme.typeScale().size(Theme.typeScale().caption, 11.5)
  private val header = new Container
  private val said: Val[String] = own(Val(if (paused()) ChatWords.queuePaused + " · " +
    ChatWords.queued(queue().length + held().length) else ChatWords.queued(queue().length + held().length)))
  private val label = TextView.bound(said(), linePoints, if (paused()) Theme.text() else Theme.muted())
  // the same words whole and out of sight: the room they ask, by which the actions that fit are chosen, whatever the
  // line is cut to
  private val whole = TextView.bound(said(), linePoints)
  // the actions on the line after Resume, as they stand, and those placed in its ⋮ alone (`Placement.Menu`)
  private val offered: Val[List[Action]] = own(Val(composer.pausedActions.shown(composer)))
  private val tucked: Val[List[Action]] = own(Val(composer.pausedActions.menuGroups(composer).flatten))
  /** What sends the queue on again while it is paused. */
  val resumeButton: Button = action(ChatWords.resume, Some(MaterialIcon.PlayArrow), () => composer.resume())
  /** What sends the queue's next message while it is paused, the rest still waiting ("queue.sendNext"). */
  val sendNextButton: Button =
    action(ChatWords.sendNext, Some(Icons.send()), () => current("queue.sendNext").foreach(_.perform()))
  /** What takes every message off the queue ("queue.clear"). */
  val clearButton: Button =
    action(ChatWords.clearQueue, Some(MaterialIcon.ClearAll), () => current("queue.clear").foreach(_.perform()))
  /** The actions after Resume that do not fit beside the words, as a menu. */
  val moreButton: IconButton =
    Component.heldAside(new IconButton(Icons.more(), ChatWords.queueMore, () => more()) {
      size.width @= headerTall
      size.height @= headerTall
      radius @= headerTall / 2.0
      icon.position.left @= Theme.density().of(2.0)
      icon.position.top @= Theme.density().of(2.0)
    })
  // the actions as buttons (Send next and Clear queue as their own), made again as they change
  private val appButtons: Var[List[Button]] = own(Var(Nil))
  /** Every action after Resume, in order: by default Send next, Clear queue, and the app's. */
  val rest: Val[List[Button]] = own(Val(appButtons()))
  /** How many of `rest` show beside Resume: as many as fit, in order, with room for the ⋮ where any do not or any are
    * placed in it alone (`Placement.Menu`). */
  val fitting: Val[Int] = own(Val {
    val widths = rest().map(_.size.width() + spacing)
    val room = size.width() - whole.size.width() - apart - resumeButton.size.width()
    if (tucked().isEmpty && widths.sum <= room) widths.length
    else {
      val left = room - spacing - moreButton.size.width()
      var n = 0
      var used = 0.0
      while (n < widths.length && used + widths(n) <= left) {
        used += widths(n)
        n += 1
      }
      n
    }
  })
  private val bar = Component.heldAside(Row(spacing, middle = true)())
  /** The chips, scrolled past `maxHeight`. */
  val list: ScrollContainer = new ScrollContainer
  private val divider = new Container
  // the composer's messages in the queue's order, what is drawn for each and its chip, each kept while its draft is
  // queued so the focus stays on it as the queue changes; and the app's, by id
  private var drafts: List[(QueuedCtx, Component)] = Nil
  private var helds: List[(HeldDraft, QueuedCtx, Component)] = Nil
  private var chips: List[QueueChip] = Nil
  // a chip being dragged: where it was, where its top is in the list, and where the pointer took hold of it
  private var dragged: Option[QueueChip] = None
  private var dragFrom = 0
  private var dragTop = 0.0
  private var grabbed = 0.0
  private val pitch = chipLook.height + chipLook.gap
  // how far down the composer's messages start: under the app's, each as tall as it is drawn
  private val heldRoom: Var[Double] = own(Var(0.0))
  private val lastHeight: Var[Double] = own(Var(0.0))

  header.size.width := size.width()
  header.size.height @= headerTall
  label.position.middle := header.size.middle()
  label.maxWidth := math.max(40.0, size.width() - (if (paused()) bar.size.width() + apart else 0.0))
  Mirror.place(label, () => header.size.width(), () => spacing)
  whole.visible @= false
  sendNextButton.enabled := composer.nextReady()
  bar.position.middle := header.size.middle()
  Mirror.place(bar, () => header.size.width(), () => header.size.width() - bar.size.width())
  header.children ++= List(label, whole)
  offered.attach(_ => made())
  made()
  rest.attach(_ => arrange())
  fitting.attach(_ => arrange())
  tucked.attach(_ => arrange())
  arrange()
  paused.attach { on =>
    if (on) header.children += bar else header.children -= bar
    build()
  }
  if (paused()) header.children += bar

  list.position.top @= headerTall + spacing
  list.size.width := size.width()
  list.size.height := math.max(0.0, math.min(composer.queueMaxHeight(), heldRoom() +
    (if (queue().isEmpty) -chipLook.gap else queue().length * pitch - chipLook.gap + lastHeight())))
  divider.size.width := size.width()
  divider.size.height @= 1.0
  divider.backgroundColor := Theme.border()
  divider.position.top := list.position.top() + list.size.height() + apart
  size.height := divider.position.top() + 1.0
  children ++= List(header, list, divider)

  queue.attach(_ => build())
  held.attach(_ => build())
  build()

  /** The chip of each of the composer's queued messages, in order. */
  def all: List[QueueChip] = chips

  /** What is drawn for each of the app's messages (`Composer.held`), in order. */
  def heldDrawn: List[Component] = helds.map(_._3)

  /** The focus on the last chip: Up from the start of the field. */
  def focusLast(): Unit = stops.lastOption.foreach(_.focus())

  /** The chip at `index` given the focus, else the one before it, else the field: where it goes once one leaves. */
  def focusAt(index: Int): Unit =
    if (chips.isEmpty) field.focus()
    else chips(math.max(0, math.min(index, chips.length - 1))).focus()

  // what the focus stops on in the list, in order: the app's messages', then the composer's
  private def stops: List[Component] = helds.flatMap(h => stopOf(h._2, h._3).toList) ++
    drafts.flatMap(d => stopOf(d._1, d._2).toList)

  // a message's stop: its chip where one was made, else the first stop in what was drawn for it
  private def stopOf(q: QueuedCtx, drawn: Component): Option[Component] =
    q.made.orElse(Focus.candidates(drawn).headOption)

  // what is drawn for each message made to match the queue: kept for each still in it, made for each new one
  private def build(): Unit = {
    var spareHeld = helds
    val madeHeld = held().map { h =>
      spareHeld.find(o => o._1 eq h).orElse(spareHeld.find(o => o._1 == h)) match {
        case Some(o) =>
          spareHeld = spareHeld.filterNot(_ eq o)
          o
        case None =>
          val q = new QueuedCtx(h.draft, Some(h), composer)
          q.maker = c => heldChip(c)
          q.taker = () => composer.held @= composer.held().filterNot(_.id == h.id)
          (h, q, composer.queueChip(q))
      }
    }
    var spare = drafts
    val made = queue().map { d =>
      spare.find(_._1.draft eq d) match {
        case Some(o) =>
          spare = spare.filterNot(_ eq o)
          o
        case None =>
          val q = new QueuedCtx(d, None, composer)
          q.maker = c => chip(c)
          q.taker = () => removed(d)
          (q, composer.queueChip(q))
      }
    }
    // (the focus, where it was on one of the app's that went, on the field)
    val lost = spareHeld.exists(o => Focus.focused().exists(f => Focus.within(f, o._3)))
    spareHeld.foreach { o =>
      list.content.children -= o._3
      o._3.dispose()
    }
    spare.foreach { o =>
      list.content.children -= o._2
      o._2.dispose()
    }
    helds = madeHeld
    drafts = made
    chips = made.flatMap(_._1.made.toList)
    (madeHeld.map(_._3) ++ made.map(_._2)).foreach(c =>
      if (!list.content.children().exists(_ eq c)) list.content.children += c)
    var i = 0
    made.foreach { case (q, drawn) =>
      q.made.foreach { c =>
        c.index @= i + madeHeld.length
        c.count @= made.length + madeHeld.length
      }
      i += 1
    }
    madeHeld.zipWithIndex.foreach { case (h, k) =>
      h._2.made.foreach { c =>
        c.index @= k
        c.count @= made.length + madeHeld.length
      }
    }
    // the arrows from stop to stop, Up from the first to Resume (paused) and Down from the last to the field
    val all = stops
    var k = 0
    all.foreach { s =>
      s match {
        case c: Container =>
          if (k > 0) c.exitFocus(Key.ArrowUp, all(k - 1))
          else if (paused()) c.exitFocus(Key.ArrowUp, resumeButton)
          else c.dropExit(Key.ArrowUp)
          c.exitFocus(Key.ArrowDown, if (k < all.length - 1) all(k + 1) else field)
        case _ => ()
      }
      k += 1
    }
    all.headOption.foreach(c => header.exitFocus(Key.ArrowDown, c))
    heldRoom @= madeHeld.foldLeft(0.0)((h, o) => h + o._3.size.height() + chipLook.gap)
    lastHeight @= made.lastOption.map(_._2.size.height() - chipLook.height).getOrElse(0.0)
    place()
    if (lost) field.focus()
  }

  // the chip of one of the composer's messages, its keys, drag and drop the queue's
  private def chip(q: QueuedCtx): QueueChip = {
    var made: Option[QueueChip] = None
    val c = new QueueChip(q.draft, e => made.foreach(m => key(m, e)), y => made.foreach(m => drag(m, y)),
      () => made.foreach(m => drop(m)), () => composer.draftActions(q))
    made = Some(c)
    c.keysOf = Some(e => keys.find(e, new DraftQueue.KeyCtx(this, c)))
    c.size.width := list.size.width()
    c
  }

  // the chip of one of the app's messages: never moved, its keys its actions'
  private def heldChip(q: QueuedCtx): QueueChip = {
    var made: Option[QueueChip] = None
    val c = new QueueChip(q.draft, e => made.foreach(m => key(m, e)), _ => (), () => (),
      () => composer.draftActions(q), q.held)
    made = Some(c)
    c.keysOf = Some(e => keys.find(e, new DraftQueue.KeyCtx(this, c)))
    c.size.width := list.size.width()
    c
  }

  // each in its place: the app's first, as tall as each is drawn, then the composer's in order, but for one being
  // dragged, which follows the pointer, the rest making room for it
  private def place(): Unit = {
    var top = 0.0
    helds.foreach { h =>
      h._3.position.top @= top
      top += h._3.size.height() + chipLook.gap
    }
    val to = target()
    var i = 0
    drafts.foreach { case (q, c) =>
      val mine = q.made.exists(m => dragged.exists(_ eq m))
      val slot = dragged match {
        case Some(_) if mine => -1
        case Some(_) if dragFrom < to && i > dragFrom && i <= to => i - 1
        case Some(_) if to < dragFrom && i >= to && i < dragFrom => i + 1
        case _ => i
      }
      c.position.top @= (if (slot < 0) top + dragTop else top + slot * pitch)
      i += 1
    }
  }

  // where the chip being dragged would go, by where its middle is
  private def target(): Int =
    if (dragged.isEmpty) dragFrom
    else math.max(0, math.min(drafts.length - 1, math.floor((dragTop + chipLook.height / 2.0) / pitch).toInt))

  // the drawn place of chip `c`, where it is one of the composer's
  private def drawnOf(c: QueueChip): Option[Component] = drafts.find(_._1.made.exists(_ eq c)).map(_._2)

  // the pointer at `y` on the screen, holding chip `c`
  private def drag(c: QueueChip, y: Double): Unit = {
    val at = y - list.content.absoluteTop - heldRoom()
    if (dragged.isEmpty) {
      dragged = Some(c)
      dragFrom = drafts.indexWhere(_._1.made.exists(_ eq c))
      grabbed = at - (drawnOf(c).map(_.position.top()).getOrElse(0.0) - heldRoom())
      // drawn over the others as it passes them
      drawnOf(c).foreach(d => list.content.children @= list.content.children().filterNot(_ eq d) :+ d)
    }
    dragTop = math.max(0.0, math.min((drafts.length - 1) * pitch, at - grabbed))
    place()
  }

  private def drop(c: QueueChip): Unit = if (dragged.exists(_ eq c)) {
    val to = target()
    dragged = None
    if (to != dragFrom) move(c, to) else place()
  }

  /** This queue's keys (`DraftQueue.keys`), on its chips, to rebind, unbind or add to here alone. */
  val keys: everyui.seam.Keys[DraftQueue.KeyCtx] = DraftQueue.keys.derive()
  private[chat] def chipMove(c: QueueChip, by: Int): Unit = {
    val at = chips.indexWhere(_ eq c)
    if (at >= 0) move(c, at + by)
  }
  private[chat] def toField(): Unit = field.focus()
  // its actions' Remove and Edit, whoever gives them (EveryUI's for the composer's own, the app's for its own)
  private[chat] def chipRemoved(c: QueueChip): Unit = c.perform("queue.remove")
  // a turn later, once the key is done with: the letter typed with it is the chip's, not the field's it goes to
  private[chat] def chipEdit(c: QueueChip): Unit = Platform.later(() => c.perform("queue.edit"))

  // a chip's keys: Delete or Backspace takes it off, E edits it, Alt+Up and Alt+Down move it (one of the composer's),
  // Escape goes to the field
  private def key(c: QueueChip, e: KeyEvent): Unit = {
    val at = chips.indexWhere(_ eq c)
    if (e.alt && e.key == Key.ArrowUp) { if (at >= 0) move(c, at - 1) }
    else if (e.alt && e.key == Key.ArrowDown) { if (at >= 0) move(c, at + 1) }
    else if (e.key == Key.Escape) field.focus()
    else if (e.key == Key.Backspace || e.name == "Delete") c.perform("queue.remove")
    // a turn later, once the key is done with: the letter typed with it is the chip's, not the field's it goes to
    else Platform.later(() => c.perform("queue.edit"))
  }

  // a message taken off: the focus, where it was on the queue, on the chip that took its place
  private def removed(d: Draft): Unit = {
    val at = chips.indexWhere(_.draft eq d)
    val inside = Focus.focused().exists(f => chips.exists(c => Focus.within(f, c)))
    composer.unqueue(d)
    if (inside) focusAt(at)
  }

  /** The message of chip `c` moved to `to` in the queue, the focus kept on it, and said. */
  def move(c: QueueChip, to: Int): Unit = {
    val q = queue()
    val from = q.indexWhere(_ eq c.draft)
    if (from >= 0 && to >= 0 && to < q.length && to != from) {
      val rest = q.filterNot(_ eq c.draft)
      queue @= rest.take(to) ++ (c.draft :: rest.drop(to))
      Platform.announce(ChatWords.moved(to + 1, q.length))
    }
    else place()
  }

  /** What shows on the line now: Resume, those of `rest` that fit, and the ⋮ where any do not. */
  def shown: List[Component] = bar.children().toList

  // the line's action `id` as it is offered now
  private def current(id: String): Option[Action] = (offered() ++ tucked()).find(_.id == id)

  // an action on the line: the focus, if it was on the line and the action took that away (the queue resumed, sent or
  // cleared), back to the field
  private def action(words: => String, glyph: Option[MaterialIcon], run: () => Unit): Button = {
    val b = Component.heldAside(new Button(words, () => acted(run), ButtonStyle.Text, glyph, actionPoints))
    // its words as they read, following the language where they are words to read again (`Action.said`)
    b.label := words
    b
  }

  private def acted(run: () => Unit): Unit = {
    val inside = Focus.focused().exists(f => (moreButton :: resumeButton :: rest()).exists(_ eq f))
    run()
    if (inside && !Focus.focused().exists(f => Focus.showing(f))) field.focus()
  }

  // the line's actions made into buttons (Send next and Clear queue as their own), the last ones let go
  private def made(): Unit = {
    val was = appButtons()
    appButtons @= offered().map { a =>
      if (a.id == "queue.sendNext") sendNextButton
      else if (a.id == "queue.clear") clearButton
      else action(a.said, if (a.icon == MaterialIcon.Empty) None else Some(a.icon), () => a.perform())
    }
    was.foreach { b =>
      if (!(b eq sendNextButton) && !(b eq clearButton)) {
        bar.children -= b
        b.dispose()
      }
    }
  }

  // the line's actions as many as fit, in order, the ⋮ after them where any do not
  private def arrange(): Unit = {
    val all = rest()
    val n = fitting()
    bar.children @= ((resumeButton :: all.take(n)) ++ (if (n < all.length || tucked().nonEmpty) List(moreButton) else Nil))
      .toVector
  }

  // the actions that did not fit, as a menu under the ⋮, in their order, then those placed in it alone
  private def more(): Unit = {
    def item(a: Action): MenuItem = MenuItem(a.said, () => acted(() => a.perform()), a.icon,
      if (a.id == "queue.sendNext") composer.nextReady() else a.enabled)
    Menu.below(moreButton, offered().drop(fitting()).map(item) ++ tucked().map(item))
  }

  // the line's actions and the line itself, put in and taken out as it changes and kept while out (held aside): taken
  // apart with it whether they show or not
  onDispose(() => (bar :: moreButton :: resumeButton :: sendNextButton :: clearButton ::
    appButtons().filterNot(b => (b eq sendNextButton) || (b eq clearButton))).foreach(_.dispose()))

  override def kind: String = "DraftQueue"
}

object DraftQueue {
  /** What a queue's key commands act on: the queue, and the chip the keys are on. */
  final class KeyCtx(val queue: DraftQueue, val chip: QueueChip)

  private def command(id: String, word: String, chords: String*)(run: KeyCtx => Unit): KeyCommand[KeyCtx] =
    new KeyCommand[KeyCtx](id, () => Words(word), chords.toList.map(Chord.parse), c => Some(() => run(c)))

  /** Every queue's keys (`everyui.seam.Keys`), on its chips: Alt+Up and Alt+Down move a chip ("queue.moveUp",
    * "queue.moveDown"), Escape goes back to the field ("queue.back"), Delete or Backspace takes it off
    * ("queue.remove"), and E edits it, as Enter does ("queue.edit"). */
  val keys: everyui.seam.Keys[KeyCtx] = everyui.seam.Keys[KeyCtx](
    command("queue.moveUp", "keys.moveUp", "Alt+ArrowUp")(c => c.queue.chipMove(c.chip, -1)),
    command("queue.moveDown", "keys.moveDown", "Alt+ArrowDown")(c => c.queue.chipMove(c.chip, 1)),
    command("queue.back", "keys.close", "Escape")(_.queue.toField()),
    command("queue.remove", "delete", "Delete", "Backspace")(c => c.queue.chipRemoved(c.chip)),
    command("queue.edit", "keys.edit", "E", "Shift+E")(c => c.queue.chipEdit(c.chip)))

  /** The room between two of the line's actions. */
  val spacing: Double = 2.0
}

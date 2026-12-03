package everyui.chat

import everyui.component.{Container, MaterialIconView, TextView}
import everyui.component.types.{Semantics, TextDirection}
import everyui.event.{Key, KeyEvent, PointerDrag}
import everyui.font.MaterialIcon
import everyui.i18n.Direction
import everyui.kit.Mirror
import everyui.seam.{Action, Policy}
import everyui.theme.{FocusLook, Theme}
import everyui.Color
import reactify.*

/** A message waiting in a [[Composer]]'s queue ([[DraftQueue]]): a handle to drag it by, the first line of its words
  * (cut short to fit), how many files go with it, and what can be done to it (`actions`, `Composer.draftActions`: by
  * default the app's own, then Edit and Remove). It is one stop for the focus, its keys handed to `keys`
  * (`QueueChip.keeps` says which), and a press on it, or Enter, edits it (the action "queue.edit"); Edit and Remove
  * ("queue.edit" and "queue.remove") are for a pointer or a finger. The app's actions are stops of their own before
  * them, the forward arrow going onto them and along them, back, Up, Down or Escape back to the chip; while one has not
  * said it has finished (`Action.run`), the chip is dimmed and takes no other. `index` and `count` are where it stands, for a screen reader.
  *
  * A message the app holds (`held`, `HeldDraft`) has no handle (it is never moved), its author before its words where
  * it names one, and its line of words under it while it has one. */
class QueueChip(val draft: Draft, keys: KeyEvent => Unit, drag: Double => Unit, dropped: () => Unit,
                actions: () => List[Action] = () => Nil, val held: Option[HeldDraft] = None) extends Container {
  /** Where it stands in the queue, from 0, and how many there are. */
  val index: Var[Int] = own(Var(0))
  val count: Var[Int] = own(Var(1))

  // the sizes it is drawn at (`QueueChip.defaults.look`), read as it is made
  private val chipLook: QueueChipLook = QueueChip.defaults.look()
  /** What a pointer or a finger drags it by. */
  val handle: Container = new Container
  private val gripIcon = new MaterialIconView(MaterialIcon.DragIndicator, chipLook.grip)
  private val words = new TextView {
    content @= held.flatMap(_.author).map(_ + ": ").getOrElse("") + QueueChip.firstLine(draft)
    // the way its own words run, whichever way the app reads
    direction @= TextDirection.Auto
    font.size @= chipLook.points
    color := Theme.text()
  }
  // what can be done to it, as the buttons at its end, in order: the app's a stop each, Edit and Remove for a pointer
  private var offered: List[Action] = Nil
  private val ends: Var[Vector[Container]] = own(Var(Vector.empty))
  // the app's actions on it, made while it has some
  private val extras: Var[Vector[Container]] = own(Var(Vector.empty))
  private val endRoom: Val[Double] =
    own(Val(math.max(0.0, ends().length * (chipLook.button + chipLook.tight) - chipLook.tight)))
  private val attached = draft.attachments.length
  private val clip = new MaterialIconView(chipLook.files, chipLook.clip)
  private val fileCount = TextView(attached.toString, chipLook.filePoints, Theme.muted())
  /** What edits it and what takes it off the queue, where it offers them ("queue.edit", "queue.remove"). */
  val editButton: Container = QueueChip.button(chipLook, MaterialIcon.Edit, ChatWords.edit,
    () => perform("queue.edit"))
  val removeButton: Container = QueueChip.button(chipLook, chipLook.remove, ChatWords.remove,
    () => perform("queue.remove"))
  // whether one of its actions is under way, not yet said to have finished
  private val busy: Var[Boolean] = own(Var(false))
  // the line under it, where the app holds it and gives one
  private val line: Option[TextView] = held.map { h =>
    val t = TextView.bound(h.line(), chipLook.linePoints, Theme.muted())
    t.direction @= TextDirection.Auto
    t.textOverflow @= everyui.component.types.TextOverflow.Ellipsis
    t.visible := h.line().nonEmpty
    t
  }

  focusable @= true
  size.height := chipLook.height + line.filter(_.visible()).map(_ => chipLook.lineRoom).getOrElse(0.0)
  radius @= chipLook.corner
  backgroundColor := (if (focusShown())
    FocusLook.groundOf(Theme.controlLit(), if (event.pointer.over()) Theme.controlLit() else Theme.surface())
    else if (event.pointer.over()) Theme.controlLit() else Theme.surface())
  // its ring outside it where the app's focus look sets it off (`FocusLook.ringOffset`), its edge at rest
  if (FocusLook.offset) FocusLook.ringOutside(this, () => focusShown(),
    () => FocusLook.ringOf(Theme.accent()), () => FocusLook.widthOf(2.0))
  borderWidth := (if (focusShown() && FocusLook.onEdge(this)) FocusLook.widthOf(2.0) else 1.0)
  // glowing while ringed, where the app's focus look has a glow (`FocusLook.glow`)
  if (FocusLook.glowing) FocusLook.glow(this, () => focusShown())
  borderColor := (if (focusShown() && FocusLook.onEdge(this)) FocusLook.ringOf(Theme.accent()) else Theme.border())
  semantics := Semantics.button(ChatWords.queuedItem(index() + 1, count(), QueueChip.said(draft)) + ". " +
    ChatWords.queuedHelp)

  // the handle, a little wider than its glyph so a finger finds it; a press on it drags rather than edits
  handle.size.width @= chipLook.handle
  handle.size.height := size.height()
  handle.tooltip := ChatWords.reorder
  gripIcon.color := Theme.muted()
  gripIcon.position.left @= chipLook.gripLeft
  gripIcon.position.middle @= chipLook.height / 2.0
  handle.children += gripIcon
  handle.event.click.attach(_.consume())
  if (held.isEmpty) new PointerDrag(handle, (_, y) => drag(handle.absoluteTop + y), dropped)
  else handle.visible @= false

  clip.color := Theme.muted()
  clip.visible @= attached > 0
  fileCount.visible @= attached > 0
  // the room at the end: its actions, then the files
  // a queued message's chip is a line tall, its first line cut short and read whole in its tip (pressed, it is edited)
  words.textOverflow @= everyui.component.types.TextOverflow.Ellipsis
  words.tooltip := (if (words.elided()) words.content() else "")
  words.maxWidth := math.max(20.0, size.width() - chipLook.wordsAt - chipLook.wordsGap - chipLook.endPad - endRoom() -
    (if (attached > 0) chipLook.fileGap + fileCount.size.width() + chipLook.tight + chipLook.clip else 0.0))
  Mirror.place(handle, () => size.width(), () => 0.0)
  Mirror.place(words, () => size.width(), () => chipLook.wordsAt)
  Mirror.place(fileCount, () => size.width(), () => size.width() - chipLook.wordsGap - endRoom() - chipLook.tight -
    fileCount.size.width())
  Mirror.place(clip, () => size.width(), () => size.width() - chipLook.wordsGap - endRoom() - chipLook.tight -
    fileCount.size.width() - chipLook.tight - chipLook.clip)
  words.position.middle @= chipLook.height / 2.0
  fileCount.position.middle @= chipLook.height / 2.0
  clip.position.middle @= chipLook.height / 2.0
  editButton.position.middle @= chipLook.height / 2.0
  removeButton.position.middle @= chipLook.height / 2.0
  children ++= List(handle, words, clip, fileCount)
  line.foreach { t =>
    t.maxWidth := math.max(20.0, size.width() - chipLook.wordsAt - chipLook.wordsGap)
    Mirror.place(t, () => size.width(), () => chipLook.wordsAt)
    t.position.top @= chipLook.height - chipLook.lineRise
    children += t
  }
  opacity := (if (busy()) chipLook.busy else 1.0)

  tapSlop @= true
  event.click.attach { e =>
    e.consume()
    perform("queue.edit")
  }
  /** The keys of the queue it is in, as commands (`DraftQueue.keys`), where it is in one: in place of `keys`. */
  private[chat] var keysOf: Option[KeyEvent => Option[() => Unit]] = None
  override def keysFor(e: KeyEvent): Option[() => Unit] = keysOf.flatMap(k => k(e))
  override def keysWithin(e: KeyEvent): Option[() => Unit] = None
  // (a press given straight to it: through the focus layer, a command runs where `keysFor` finds it)
  event.key.down.attach(e => keysOf match {
    case Some(k) => k(e).foreach(f => f())
    case None => if (QueueChip.keeps(e)) keys(e)
  })

  /** Its action `id` done, where it offers it ("queue.edit": a press on it, Enter, E; "queue.remove": Delete). */
  def perform(id: String): Unit = offered.find(_.id == id).foreach(run)

  // `a` run, the chip dimmed and taking no other until it says it has finished
  private def run(a: Action): Unit = if (!busy() && a.enabled) {
    busy @= true
    a.run(_ => busy @= false)
  }

  // its actions as buttons from its end, in order, made again as they change: the app's before Edit and Remove
  private def made(list: List[Action]): Unit = {
    offered = list
    extras().foreach { b =>
      children -= b
      b.dispose()
    }
    ends().foreach(b => children -= b)
    val forward = if (Direction.rtl()) Key.ArrowLeft else Key.ArrowRight
    val back = if (Direction.rtl()) Key.ArrowRight else Key.ArrowLeft
    val all = list.toVector.map { a =>
      if (a.id == "queue.edit") editButton
      else if (a.id == "queue.remove") removeButton
      else QueueChip.button(chipLook, a.icon, a.said, () => run(a), Some(this))
    }
    val stops = all.filterNot(b => (b eq editButton) || (b eq removeButton))
    all.zipWithIndex.foreach { case (b, i) =>
      // (from the end, the last nearest it)
      val fromEnd = (all.length - 1 - i) * (chipLook.button + chipLook.tight)
      Mirror.place(b, () => size.width(), () => size.width() - chipLook.endPad - chipLook.button - fromEnd)
      b.position.middle @= chipLook.height / 2.0
    }
    stops.zipWithIndex.foreach { case (b, i) =>
      // (the chip itself, not the nearest of its parts)
      if (i > 0) b.exitFocus(back, stops(i - 1)) else b.exitAction(back, () => focus())
      if (i < stops.length - 1) b.exitFocus(forward, stops(i + 1)) else b.stopFocus(forward)
      b.exitAction(Key.ArrowUp, () => focus())
      b.exitAction(Key.ArrowDown, () => focus())
    }
    extras @= stops
    ends @= all
    children ++= all
    stops.headOption match {
      case Some(b) => exitFocus(forward, b)
      case None => dropExit(forward)
    }
  }
  // (asked again as what they read changes, as the app's were)
  private val asked: Val[List[Action]] = own(Val(actions()))
  follow(asked, made)
  made(asked())
  // Edit and Remove, where it does not offer them, taken apart with it all the same
  onDispose(() => List(editButton, removeButton).foreach(b => if (!children().exists(_ eq b)) b.dispose()))

  /** The app's actions on it, in order, while it has some. */
  def actionButtons: Vector[Container] = extras()

  override def keepsEvent(e: KeyEvent): Boolean = (keysOf.isEmpty && QueueChip.keeps(e)) || super.keepsEvent(e)

  override def kind: String = "QueueChip"
}

object QueueChip {
  /** How tall a chip is, and the room between two. */
  val height: Double = 30.0
  val gap: Double = 4.0
  /** How much taller a chip is for its line of words under it (`HeldDraft.line`). */
  val lineRoom: Double = 14.0

  object defaults {
    /** The sizes every queued message's chip is drawn at (`QueueChipLook`): EveryUI's own under the app's tokens,
      * followed as they change, until the app gives its own. */
    val look: Policy[QueueChipLook] = new Policy(QueueChipLook.fromTokens)
  }

  /** The keys a focused chip acts on: Delete and Backspace remove it, E edits it (as Enter does, by pressing it),
    * Alt+Up and Alt+Down move it, and Escape goes back to the field. */
  def keeps(e: KeyEvent): Boolean = {
    val plain = !e.ctrl && !e.meta && !e.alt
    val moving = e.alt && !e.ctrl && !e.meta && !e.shift && (e.key == Key.ArrowUp || e.key == Key.ArrowDown)
    moving || (plain && !e.shift && (e.key == Key.Backspace || e.name == "Delete" || e.key == Key.Escape)) ||
      (plain && (e.name == "e" || e.name == "E"))
  }

  /** What a chip shows of a draft: the first line of its words with any, else the first file's name. */
  def firstLine(d: Draft): String = {
    val text = d.text.trim
    val end = text.indexOf("\n")
    val line = (if (end < 0) text else text.substring(0, end)).trim
    if (line.nonEmpty) line else d.attachments.headOption.map(_.name).getOrElse("")
  }

  /** What a screen reader hears of a draft: its words, and how many files go with it. */
  def said(d: Draft): String = {
    val n = d.attachments.length
    d.text.trim + (if (n == 0) "" else (if (d.text.trim.isEmpty) "" else ", ") + ChatWords.fileCount(n))
  }

  // a small round glyph that does something, for a pointer or a finger, the chip itself being the focus's stop; or,
  // given the chip it is on (the app's actions), a stop of its own, ringed in the accent with the focus on it and
  // Escape back to the chip; drawn at the chip's sizes (`chipLook`)
  private def button(chipLook: QueueChipLook, glyph: MaterialIcon, tip: => String, action: () => Unit,
                     stopOf: Option[Container] = None): Container = {
    val b = new Container {
      override def keepsEvent(e: KeyEvent): Boolean = (stopOf.nonEmpty && e.key == Key.Escape) || super.keepsEvent(e)
    }
    val icon = new MaterialIconView(glyph, chipLook.buttonGlyph)
    b.size.width @= chipLook.button
    b.size.height @= chipLook.button
    b.radius @= chipLook.button / 2.0
    // (its words as they read, following the language where they are words to read again)
    b.tooltip := tip
    b.semantics := Semantics.button(tip)
    b.backgroundColor := (if (stopOf.nonEmpty && b.focusShown())
      FocusLook.groundOf(Theme.control(), if (b.event.pointer.over()) Theme.control() else Color.Clear)
      else if (b.event.pointer.over()) Theme.control() else Color.Clear)
    icon.color := (if (stopOf.nonEmpty && b.focusShown()) FocusLook.inkOf(Theme.text())
      else if (b.event.pointer.over()) Theme.text() else Theme.muted())
    stopOf.foreach { chip =>
      b.focusable @= true
      // its ring outside it where the app's focus look sets it off (`FocusLook.ringOffset`), its edge at rest
      if (FocusLook.offset) FocusLook.ringOutside(b, () => b.focusShown(),
        () => FocusLook.ringOf(Theme.accent()), () => FocusLook.widthOf(2.0))
      b.borderWidth := (if (b.focusShown() && FocusLook.onEdge(b)) FocusLook.widthOf(2.0) else 0.0)
      // glowing while ringed, where the app's focus look has a glow (`FocusLook.glow`)
      if (FocusLook.glowing) FocusLook.glow(b, () => b.focusShown())
      b.borderColor := FocusLook.ringOf(Theme.accent())
      b.event.key.down.attach(e => if (e.key == Key.Escape) chip.focus())
    }
    icon.position.left @= (chipLook.button - chipLook.buttonGlyph) / 2.0
    icon.position.top @= (chipLook.button - chipLook.buttonGlyph) / 2.0
    b.children += icon
    b.tapSlop @= true
    b.event.click.attach { e =>
      e.consume()
      action()
    }
    b
  }
}

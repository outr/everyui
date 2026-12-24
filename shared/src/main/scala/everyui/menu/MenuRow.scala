package everyui.menu

import everyui.Color
import everyui.component.*
import everyui.component.types.WhiteSpace
import everyui.event.Key
import everyui.focus.{FirstArrow, Focus}
import everyui.font.MaterialIcon
import everyui.i18n.Direction
import everyui.kit.Mirror
import everyui.theme.{FocusLook, Icons, Lighting, Theme}
import everyui.tooltip.{TipContext, Tooltip}
import everyui.component.types.{Plain, Semantics}
import reactify.*

/** A row of a [[Menu]], `width` wide: a slot for the tick, the icon or the picture, the label (and its detail under
  * it), and at the right the shortcut, the note, or the way into a submenu. It lights under the focus where the focus is
  * drawn (`focusShown`: the keys moving it, or a remote), and under a mouse resting on it, which brings the focus; a
  * menu a click or a tap opened, its first entry focused, shows nothing lit until a key or the mouse comes to it, and
  * the first arrow then lights the entry the focus is on rather than moving on from it (`firstArrow`). While its menu
  * has a submenu open (`openedFrom`), the entry it is open from is lit, and it alone. It stays half
  * lit while it is the menu's current choice (`active`), ringed in the accent with its words in it; `chosen` hears
  * it clicked or entered, and `opened` the arrow into its submenu. A separator is a rule. */
class MenuRow(first: MenuItem, width: => Double, points: Double, widest: => Double = 0.0,
              lighting: Val[Lighting] = Theme.lighting, firstArrow: Val[FirstArrow] = Menu.defaults.firstArrow,
              look: MenuLook = null, openedFrom: Val[Option[MenuRow]] = null)
  extends Container {
  // the menu's sizes (`Menu.defaults.look`), as its menu hands them down, or worked out for its points alone
  private val menuLook: MenuLook = if (look == null) MenuLook.at(points) else look
  /** A click, a tap or OK on it. */
  val chosen: Channel[Unit] = Channel[Unit]
  /** The arrow pressed into its submenu. */
  val opened: Channel[Unit] = Channel[Unit]

  // the entry last given it, what choosing it does with it (`update`)
  private var latest: MenuItem = first
  /** The entry it shows: the one it was made for, or the last its menu gave it (`Menu.items`). */
  def item: MenuItem = latest
  // the entry as it is drawn, which what it shows follows: set only where what is drawn changes, so an entry given
  // again as it was (a new action, the same words) touches nothing
  private val drawn: Var[MenuItem] = own(Plain[MenuItem](first))

  // its room, corner and faintness its menu's look gives (`MenuLook`), and the tick's glyph (`Icons`), read as it
  // is made
  private val pad: Double = menuLook.rowPad
  private val tick: MaterialIcon = Icons.done()
  private val slot: Double = MenuRow.lead(points) + MenuRow.gap(points)
  /** Whether a hovering pointer (a mouse, not a finger, which rests nowhere) is on it: coming onto it, or onto it
    * through the sheet of a submenu opened over its menu (`Menu.pointer`). */
  private[menu] val pointed: Var[Boolean] = own(Var(false))
  // the row of its menu a submenu is open from, if one is (a row in no menu has none)
  private def open: Option[MenuRow] = if (openedFrom == null) None else openedFrom()
  // whether it is drawn lit: the entry whose submenu is open, and no other of its menu while one is (the focus and the
  // pointer are in the submenu then); else where the focus is drawn, or under the mouse that brought it; each as its
  // lighting says (`Lighting`)
  private def lit: Boolean = {
    val from = open
    if (from.nonEmpty) from.exists(_ eq this) && lighting().lit(true, true)
    else lighting().lit(focused(), focusShown() || (lighting().hover && pointed()))
  }
  private val ink: Val[Color] = own(Val {
    val i = drawn()
    if (!i.enabled) Theme.muted().withAlpha(menuLook.outOfUseInk) else if (i.danger) Theme.dangerText()
    else if (i.active) Theme.accentText() else Theme.text()
  })

  // a tick that follows the app (`MenuItem.on`) is there however it starts, shown as it is on; a picture takes the
  // place, its tick then at the row's end (`trail`); each the one size (`MenuRow.lead`), a picture whatever its own,
  // so it is as far from its words as an icon is and every row's words line up
  private def leadFor(i: MenuItem): Option[Component] =
    if (i.picture.nonEmpty) Some(new MenuPictureView(i.picture.get, MenuRow.lead(points), i.icon, ink()) {
      opacity := (if (drawn().enabled) 1.0 else menuLook.outOfUse)
    })
    else if (i.on.nonEmpty) Some(new MaterialIconView(i.icon, MenuRow.lead(points)) {
      icon := (if (drawn().ticked) tick else drawn().icon)
    })
    else if (i.checked.contains(true)) Some(new MaterialIconView(tick, MenuRow.lead(points)))
    else if (i.icon.nonEmpty) Some(new MaterialIconView(i.icon, MenuRow.lead(points)) {
      icon := drawn().icon
    })
    else None
  private var lead: Option[Component] = leadFor(first)
  // what kind of lead it has, made again where that changes
  private var leadIs: Int = MenuRow.leadKind(first)
  // and the picture it shows, and the icon that stands in for it: a lead made again where either changes
  private var leadPicture: Option[MenuPicture] = first.picture
  private var leadIcon: MaterialIcon = first.icon
  private val label = new TextView {
    content := drawn().label
    font.size @= points
    color := ink()
  }
  private def detailFor(): TextView = new TextView {
    content := drawn().detail
    font.size @= points * 0.85
    color := Theme.muted()
  }
  private var detail: Option[TextView] = if (first.detail.isEmpty) None else Some(detailFor())
  private val words = Column(menuLook.wordsGap)((label :: detail.toList)*)
  private def trailFor(i: MenuItem): Option[Component] = MenuRow.trailKind(i) match {
    case 1 => Some(new MaterialIconView(MaterialIcon.ChevronRight, points * 1.15) {
      icon := Mirror.onward
      color := ink()
    })
    // the tick of one with a picture where its icon would be, at its end, there however it starts
    case 2 => Some(new MaterialIconView(tick, points * 1.15) {
      icon := (if (drawn().ticked) tick else MaterialIcon.Empty)
      color := ink()
      // as wide ticked or not, so the row does not change as it is
      size.width @= points * 1.15
    })
    case 3 => Some(new TextView {
      content := MenuRow.hint(drawn())
      font.size @= points * 0.9
      color := Theme.muted()
    })
    case _ => None
  }
  private val trail: Var[Option[Component]] = own(Plain[Option[Component]](trailFor(first)))
  private var trailIs: Int = MenuRow.trailKind(first)

  // its words wrapped within the widest a row may be (the screen's, less the menu's edges), less the slot and what
  // trails them: a menu on a phone wraps a long entry rather than running off the screen (words wrap by default)
  private val wordsRoom: Val[Double] = own(Val(if (widest <= 0.0) 0.0 else math.max(points * 4.0,
    widest - pad * 2.0 - slot - trail().map(t => points * 2.0 + t.size.width()).getOrElse(0.0))))
  label.maxWidth := wordsRoom()
  detail.foreach(d => d.maxWidth := wordsRoom())

  /** How wide it would be with the room it asks for: what the menu is made as wide as, for its widest row. */
  val natural: Val[Double] = own(Val(
    if (first.separator) 0.0
    else pad * 2.0 + slot + words.size.width() + trail().map(t => points * 2.0 + t.size.width()).getOrElse(0.0)))

  // whether it hears the pointer and clicks (from when it is first in use), and is ringed as the current choice (from
  // when it first is): a row never in use or never the choice is as it always was
  private var listening = false
  private var ringed = false

  size.width := width
  if (first.separator) {
    val rule = new Container {
      size.width := MenuRow.this.size.width() - pad
      size.height @= 1.0
      position.left @= pad / 2.0
      position.top @= menuLook.separatorTop
      backgroundColor := Theme.border()
    }
    semantics @= Semantics("separator")
    size.height @= menuLook.rowRise + 1.0
    children += rule
  }
  else {
    focusable := drawn().enabled
    // a screen reader hears an entry of a menu, ticked or not where it can be, its submenu open or not where it has
    // one, and out of use where it is
    semantics := {
      val i = drawn()
      val tickable = i.on.nonEmpty || i.checked.nonEmpty
      Semantics(if (tickable) "menuitemcheckbox" else "menuitem", label = i.label,
        checked = if (tickable) Some(i.ticked) else None,
        expanded = if (i.submenu.nonEmpty) Some(open.exists(_ eq this)) else None)
    }
    disabled := !drawn().enabled
    size.height := words.size.height() + menuLook.rowRise
    backgroundColor := MenuRow.fill(lit, drawn().active)
    if (first.active) ring()
    radius @= menuLook.rowCorner
    lead.foreach(placeLead)
    Mirror.place(words, () => size.width(), () => pad + slot)
    words.position.top := (size.height() - words.size.height()) / 2.0
    trail().foreach(placeTrail)
    children ++= parts
    // its tip: a view of its own, its words then what a screen reader hears; else its words, in the one tip host
    first.tip match {
      case Some(_) =>
        tipView @= Some((ctx: TipContext) => latest.tip.get(ctx))
        if (first.tooltip.nonEmpty) tooltip := drawn().tooltip
      case None if first.tooltip.nonEmpty =>
        accessibleDescription := drawn().tooltip
        Tooltip(this, latest.tooltip)
      case None => ()
    }
    if (first.enabled) listen()
    // (a press given straight to it: through the focus layer, a command runs where `keysFor` finds it)
    event.key.down.attach(k => keysFor(k).foreach(f => f()))
  }

  // what it holds, in order: its lead, its words and what trails them
  private def parts: Vector[Component] = (lead.toList ++ List(words) ++ trail().toList).toVector

  private def placeLead(l: Component): Unit = {
    l match {
      case glyph: TextView => glyph.color := ink()
      case _ => ()
    }
    Mirror.place(l, () => size.width(), () => pad)
    l.position.top := (size.height() - l.size.height()) / 2.0
  }

  private def placeTrail(t: Component): Unit = {
    Mirror.place(t, () => size.width(), () => size.width() - pad - t.size.width())
    t.position.top := (size.height() - t.size.height()) / 2.0
  }

  // the pointer and clicks heard, while it is in use
  private def listen(): Unit = if (!listening) {
    listening = true
    // (only as the pointer moves onto it: one the keys scroll under a still pointer is neither lit nor focused by it,
    // `Pointer.moved`, and the focus stays where the keys put it)
    event.pointer.enter.attach(e => if (latest.enabled && everyui.event.Pointer.moved) pointed @= !e.finger)
    event.pointer.leave.attach(_ => pointed @= false)
    event.pointer.enter.attach(_ => if (latest.enabled && everyui.event.Pointer.moved) focus())
    event.click.attach { e =>
      if (latest.enabled) {
        e.consume()
        chosen @= (())
      }
    }
  }

  // the current choice ringed in the accent, its words in it too: plainer than a mark before it
  private def ring(): Unit = if (!ringed) {
    ringed = true
    borderWidth := (if (drawn().active) MenuRow.ring else 0.0)
    borderColor := Theme.accent()
  }

  /** `next` shown in its place, as its menu's entries change (`Menu.items`): an entry of the same shape
    * (`MenuRow.sameShape`). Drawn the same (`MenuItem.drawsAs`), it is only taken, for what it does; else what changed
    * is drawn again where it is, and a lead, a detail or what trails the words that comes or goes, or changes kind,
    * is made again in its place, the row staying. */
  private[menu] def update(next: MenuItem): Unit = {
    val was = latest
    latest = next
    if (!next.drawsAs(was)) {
      if (next.separator) drawn @= next
      else {
        if (next.enabled) listen()
        if (next.active) ring()
        val newLead = MenuRow.leadKind(next) != leadIs ||
          (leadIs == 1 && (next.picture != leadPicture || next.icon != leadIcon))
        val newTrail = MenuRow.trailKind(next) != trailIs
        val newDetail = next.detail.nonEmpty != detail.nonEmpty
        // what goes is taken out and apart before the row is drawn as `next`, so nothing of it is drawn again first
        val goes = (if (newLead) lead.toList else Nil) ++ (if (newTrail) trail().toList else Nil)
        val wordsGo = if (newDetail) detail.toList else Nil
        if (newLead) lead = None
        if (newDetail) {
          detail = None
          if (wordsGo.nonEmpty) words.children @= Vector(label)
        }
        if (goes.nonEmpty) children @= (lead.toList ++ List(words) ++
          (if (newTrail) Nil else trail().toList)).toVector
        (goes ++ wordsGo).foreach(_.dispose())
        drawn @= next
        if (newLead) {
          lead = leadFor(next)
          leadIs = MenuRow.leadKind(next)
          leadPicture = next.picture
          leadIcon = next.icon
          lead.foreach(placeLead)
        }
        if (newTrail) {
          val t = trailFor(next)
          trailIs = MenuRow.trailKind(next)
          t.foreach(placeTrail)
          trail @= t
        }
        if (newDetail && next.detail.nonEmpty) {
          val d = detailFor()
          d.maxWidth := wordsRoom()
          detail = Some(d)
          words.children += d
        }
        if (newLead || newTrail) children @= parts
      }
    }
  }

  /** The menu it is in, whose keys it answers by (`Menu.keys`). */
  private[menu] var menu: Option[Menu] = None

  /** Its menu's keys (`Menu.keys`): the arrow the words run towards opens its submenu, where it has one; Space
    * chooses it, as Enter does (one that keeps the menu open is ticked where it is). */
  override def keysFor(e: everyui.event.KeyEvent): Option[() => Unit] = menu.flatMap(_.keysOn(this, e))
  override def keysWithin(e: everyui.event.KeyEvent): Option[() => Unit] = None
  override def keysListed: List[everyui.keymap.Command] = menu.map(_.keysListedOn(this)).getOrElse(Nil)

  /** The first arrow after a click or a tap lights it where the focus is, out of sight, rather than moving on from it
    * (`Focus.revealing`), as its menu's `firstArrow` says (`FirstArrow.Lights`, by default). */
  override def keepsKey(key: Key): Boolean =
    Focus.revealing && firstArrow() == FirstArrow.Lights && (key == Key.ArrowUp || key == Key.ArrowDown)

  override def kind: String = "MenuRow(" + item.label + ")"
}

object MenuRow {
  /** The arrow into a submenu: the way the page reads on (Right, or Left in a right-to-left language). */
  def inward: Key = if (Direction.rtl()) Key.ArrowLeft else Key.ArrowRight

  /** How thick the accent ring round the current choice is (`MenuItem.active`). */
  val ring: Double = 1.5

  /** How big what a row of words `points` tall leads with is: a tick, an icon or a picture (`MenuItem.picture`), all
    * one size, so that each is the same gap from its words (`gap`) and the words of every row start in one column. A
    * picture drawn as wide as the slot, a little larger than an icon, left none and ran into its words. */
  def lead(points: Double): Double = points * 1.15

  /** The gap between what a row leads with and its words. */
  def gap(points: Double): Double = points * 0.25

  /** A row's ground: lit under the focus, or while its submenu is open; half lit for the menu's current choice (`MenuItem.active`) while the focus is
    * elsewhere, so that the focus is always the plainest to see; clear otherwise. Lit in the app's focus look
    * (`Theme.focusLook`), the lit control colour where it gives no fill, and half lit in the same. */
  def fill(focused: Boolean, active: Boolean): Color =
    if (focused) FocusLook.fillOf(Theme.controlLit())
    else if (active) {
      val lit = FocusLook.fillOf(Theme.controlLit())
      lit.withAlpha(lit.alpha * 0.5)
    }
    else Color.Clear

  /** Whether a row made for `a` can show `b` in its place (`MenuRow.update`): both separators or both entries, with
    * the same kind of tip (a view of its own, words, or none). A row made for one shape is made again for another. */
  def sameShape(a: MenuItem, b: MenuItem): Boolean =
    a.separator == b.separator && a.tip.isEmpty == b.tip.isEmpty && a.tooltip.nonEmpty == b.tooltip.nonEmpty

  /** What an entry's row leads with, by kind: a picture (1), a tick that follows the app (2), a tick (3), an icon (4),
    * or nothing (0). A row given an entry of another kind, or another picture, makes its lead again. */
  private[menu] def leadKind(i: MenuItem): Int =
    if (i.picture.nonEmpty) 1
    else if (i.on.nonEmpty) 2
    else if (i.checked.contains(true)) 3
    else if (i.icon.nonEmpty) 4
    else 0

  /** What trails an entry's words, by kind: the way into its submenu (1), the tick of one with a picture (2), its
    * shortcut or note (3), or nothing (0). */
  private[menu] def trailKind(i: MenuItem): Int =
    if (i.submenu.nonEmpty) 1
    else if (i.picture.nonEmpty && (i.on.nonEmpty || i.checked.nonEmpty)) 2
    else if (i.shortcut.nonEmpty || hint(i).nonEmpty) 3
    else 0

  /** The hint after an entry's words: its shortcut, else its note. */
  private[menu] def hint(i: MenuItem): String = i.shortcut.map(_.label).getOrElse(if (i.note == null) "" else i.note)
}

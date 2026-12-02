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
import everyui.tooltip.Tooltip
import everyui.component.types.Semantics
import reactify.*

/** A row of a [[Menu]], `width` wide: a slot for the tick, the icon or the picture, the label (and its detail under
  * it), and at the right the shortcut, the note, or the way into a submenu. It lights under the focus where the focus is
  * drawn (`focusShown`: the keys moving it, or a remote), and under a mouse resting on it, which brings the focus; a
  * menu a click or a tap opened, its first entry focused, shows nothing lit until a key or the mouse comes to it, and
  * the first arrow then lights the entry the focus is on rather than moving on from it (`firstArrow`). It stays
  * half lit while it is the menu's current choice (`active`), ringed in the accent with its words in it; `chosen` hears
  * it clicked or entered, and `opened` the arrow into its submenu. A separator is a rule. */
class MenuRow(val item: MenuItem, width: => Double, points: Double, widest: => Double = 0.0,
              lighting: Val[Lighting] = Theme.lighting, firstArrow: Val[FirstArrow] = Menu.defaults.firstArrow,
              look: MenuLook = null)
  extends Container {
  // the menu's sizes (`Menu.defaults.look`), as its menu hands them down, or worked out for its points alone
  private val menuLook: MenuLook = if (look == null) MenuLook.at(points) else look
  /** A click, a tap or OK on it. */
  val chosen: Channel[Unit] = Channel[Unit]
  /** The arrow pressed into its submenu. */
  val opened: Channel[Unit] = Channel[Unit]

  // its room, corner and faintness its menu's look gives (`MenuLook`), and the tick's glyph (`Icons`), read as it
  // is made
  private val pad: Double = menuLook.rowPad
  private val tick: MaterialIcon = Icons.done()
  private val slot: Double = MenuRow.lead(points) + MenuRow.gap(points)
  /** Whether a hovering pointer (a mouse, not a finger, which rests nowhere) is on it: coming onto it, or onto it
    * through the sheet of a submenu opened over its menu (`Menu.pointer`). */
  private[menu] val pointed: Var[Boolean] = own(Var(false))
  private val ink: Val[Color] = own(Val(
    if (!item.enabled) Theme.muted().withAlpha(menuLook.outOfUseInk) else if (item.danger) Theme.dangerText()
    else if (item.active) Theme.accentText() else Theme.text()))

  // whether it can be ticked, and so has a tick to show, where it is on
  private val tickable: Boolean = item.on.nonEmpty || item.checked.nonEmpty
  // a tick that follows the app (`MenuItem.on`) is there however it starts, shown as it is on; a picture takes the
  // place, its tick then at the row's end (`trail`); each the one size (`MenuRow.lead`), a picture whatever its own,
  // so it is as far from its words as an icon is and every row's words line up
  private val lead: Option[Component] =
    if (item.picture.nonEmpty) Some(new MenuPictureView(item.picture.get, MenuRow.lead(points), item.icon, ink()) {
      opacity @= (if (item.enabled) 1.0 else menuLook.outOfUse)
    })
    else if (item.on.nonEmpty) Some(new MaterialIconView(item.icon, MenuRow.lead(points)) {
      icon := (if (item.ticked) tick else item.icon)
    })
    else if (item.checked.contains(true)) Some(new MaterialIconView(tick, MenuRow.lead(points)))
    else if (item.icon.nonEmpty) Some(new MaterialIconView(item.icon, MenuRow.lead(points)))
    else None
  private val label = new TextView {
    content @= item.label
    font.size @= points
    color := ink()
  }
  private val detail: Option[TextView] = if (item.detail.isEmpty) None else Some(new TextView {
    content @= item.detail
    font.size @= points * 0.85
    color := Theme.muted()
  })
  private val words = Column(menuLook.wordsGap)((label :: detail.toList)*)
  private val trail: Option[Component] =
    if (item.submenu.nonEmpty) Some(new MaterialIconView(MaterialIcon.ChevronRight, points * 1.15) {
      icon := Mirror.onward
      color := ink()
    })
    // the tick of one with a picture where its icon would be, at its end, there however it starts
    else if (item.picture.nonEmpty && tickable) Some(new MaterialIconView(tick, points * 1.15) {
      icon := (if (item.ticked) tick else MaterialIcon.Empty)
      color := ink()
      // as wide ticked or not, so the row does not change as it is
      size.width @= points * 1.15
    })
    else item.shortcut.map(_.label).orElse(Option(item.note).filter(_.nonEmpty)).map { hint =>
      new TextView {
        content @= hint
        font.size @= points * 0.9
        color := Theme.muted()
      }
    }

  // its words wrapped within the widest a row may be (the screen's, less the menu's edges), less the slot and what
  // trails them: a menu on a phone wraps a long entry rather than running off the screen (words wrap by default)
  private val wordsRoom: Val[Double] = own(Val(if (widest <= 0.0) 0.0 else math.max(points * 4.0,
    widest - pad * 2.0 - slot - trail.map(t => points * 2.0 + t.size.width()).getOrElse(0.0))))
  label.maxWidth := wordsRoom()
  detail.foreach(d => d.maxWidth := wordsRoom())

  /** How wide it would be with the room it asks for: what the menu is made as wide as, for its widest row. */
  val natural: Val[Double] = own(Val(
    if (item.separator) 0.0
    else pad * 2.0 + slot + words.size.width() + trail.map(t => points * 2.0 + t.size.width()).getOrElse(0.0)))

  size.width := width
  if (item.separator) {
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
    focusable @= item.enabled
    // a screen reader hears an entry of a menu, ticked or not where it can be, and out of use where it is
    semantics := Semantics(if (item.on.nonEmpty || item.checked.nonEmpty) "menuitemcheckbox" else "menuitem",
      label = item.label, checked = if (item.on.nonEmpty || item.checked.nonEmpty) Some(item.ticked) else None)
    disabled @= !item.enabled
    size.height := words.size.height() + menuLook.rowRise
    // lit where the focus is drawn, or under the mouse that brought it, as its lighting says (`Lighting`)
    backgroundColor :=
      MenuRow.fill(lighting().lit(focused(), focusShown() || (lighting().hover && pointed())), item.active)
    // the current choice ringed in the accent, its words in it too: plainer than a mark before it
    if (item.active) {
      borderWidth @= MenuRow.ring
      borderColor := Theme.accent()
    }
    radius @= menuLook.rowCorner
    lead.foreach { l =>
      l match {
        case glyph: TextView => glyph.color := ink()
        case _ => ()
      }
      Mirror.place(l, () => size.width(), () => pad)
      l.position.top := (size.height() - l.size.height()) / 2.0
    }
    Mirror.place(words, () => size.width(), () => pad + slot)
    words.position.top := (size.height() - words.size.height()) / 2.0
    trail.foreach { t =>
      Mirror.place(t, () => size.width(), () => size.width() - pad - t.size.width())
      t.position.top := (size.height() - t.size.height()) / 2.0
    }
    children ++= lead.toList ++ List(words) ++ trail.toList
    // its tip: a view of its own, its words then what a screen reader hears; else its words, in the one tip host
    item.tip match {
      case Some(view) =>
        tipView @= Some(view)
        if (item.tooltip.nonEmpty) tooltip @= item.tooltip
      case None if item.tooltip.nonEmpty =>
        accessibleDescription @= item.tooltip
        Tooltip(this, item.tooltip)
      case None => ()
    }
    if (item.enabled) {
      event.pointer.enter.attach(e => pointed @= !e.finger)
      event.pointer.leave.attach(_ => pointed @= false)
      event.pointer.enter.attach(_ => focus())
      event.click.attach { e =>
        e.consume()
        chosen @= (())
      }
    }
    // (a press given straight to it: through the focus layer, a command runs where `keysFor` finds it)
    event.key.down.attach(k => keysFor(k).foreach(f => f()))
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

  /** A row's ground: lit under the focus; half lit for the menu's current choice (`MenuItem.active`) while the focus is
    * elsewhere, so that the focus is always the plainest to see; clear otherwise. Lit in the app's focus look
    * (`Theme.focusLook`), the lit control colour where it gives no fill, and half lit in the same. */
  def fill(focused: Boolean, active: Boolean): Color =
    if (focused) FocusLook.fillOf(Theme.controlLit())
    else if (active) {
      val lit = FocusLook.fillOf(Theme.controlLit())
      lit.withAlpha(lit.alpha * 0.5)
    }
    else Color.Clear
}

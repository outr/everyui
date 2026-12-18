package everyui.menu

import everyui.component.Component
import everyui.font.MaterialIcon
import everyui.keymap.{Chord, Command}
import everyui.tooltip.TipContext
import reactify.Val

/** One entry of a [[Menu]]: what it says and what choosing it does, with an `icon` before it, a line of `detail` under
  * it, and after it a `shortcut` hint (a chord, as a keymap names it) or a `note`. A `checked` entry shows whether it is
  * on; one with a `submenu` opens it rather than doing anything itself. A disabled one is shown but cannot be chosen;
  * a `danger` one is drawn in the danger colour, as a dangerous Button and DialogAction are; a `separator` is a rule between groups. An `active` entry is the
  * current choice of a "pick one of these" menu (a view, a sort, a language): the one focused as the menu opens, ringed
  * in the accent with its words in it, and half lit while the focus is elsewhere, so the focus stays the plainest to see.
  *
  * An entry that `keepOpen`s does its work and leaves the menu open, and any it is in, the focus on it, and Space
  * chooses it as OK does: a box ticked before something else in the menu is picked ("Archive from inbox" above the
  * places to send to). Its tick follows `on` where it has one, so it shows what the app holds, not what was clicked: an
  * action that refuses leaves it as it was (`MenuItem.toggle`).
  *
  * A `picture` is drawn where the icon would be, a small rounded square (a workspace's icon, a face, a logo, or a
  * letter on a colour: `MenuPicture`) as big as the icon whatever its own size, so its words line up with the other
  * entries'; dimmed with the entry where it is disabled; a ticked one shows its tick at the row's end instead. A
  * picture still to load stands in as its fallback, else the icon.
  *
  * `tooltip` is words for more than the entry shows, in a tip as the pointer rests on it, the keys bring the focus to it
  * or a finger is held on it, and what a screen reader hears of it after its label. `tip` is a view of its own for that
  * tip instead (`Component.tipView`: a `RichTip`, an approval's whole command), made as it opens and taken apart as it
  * closes; its `tooltip` is then only what a screen reader hears (and drawn in its place where views are not). Either
  * leaves the menu as it is: open, its keys its own (Escape closes it, and the tip with it).
  *
  * `key` tells an entry from the others as a menu that is up is given new ones (`Menu.items`): the row showing the
  * entry with the same key shows it again, kept as it is where it is drawn the same (`drawsAs`). Without one an entry
  * is matched by its label and detail, entries alike in both taken in their order. */
case class MenuItem(label: String,
                    action: () => Unit = () => (),
                    icon: MaterialIcon = MaterialIcon.Empty,
                    enabled: Boolean = true,
                    shortcut: Option[Chord] = None,
                    note: String = "",
                    detail: String = "",
                    checked: Option[Boolean] = None,
                    submenu: List[MenuItem] = Nil,
                    danger: Boolean = false,
                    separator: Boolean = false,
                    active: Boolean = false,
                    on: Option[Val[Boolean]] = None,
                    keepOpen: Boolean = false,
                    picture: Option[MenuPicture] = None,
                    tooltip: String = "",
                    tip: Option[TipContext => Component] = None,
                    key: Option[String] = None) {
  /** Whether it can be chosen, and so take the focus. */
  def choosable: Boolean = enabled && !separator

  /** Whether it is drawn as `o` is, and so a row showing `o` is left as it is given this in its place
    * (`Menu.items`): the same words, icon, detail, picture, tick, state and submenu's words. What it does (`action`,
    * `tip`'s view) is not compared: a new action on an entry drawn the same is taken quietly. */
  def drawsAs(o: MenuItem): Boolean =
    label == o.label && icon == o.icon && enabled == o.enabled && shortcut == o.shortcut && note == o.note &&
      detail == o.detail && checked == o.checked && danger == o.danger && separator == o.separator &&
      active == o.active && keepOpen == o.keepOpen && picture == o.picture && tooltip == o.tooltip &&
      tip.isEmpty == o.tip.isEmpty && key == o.key && MenuItem.sameOn(on, o.on) &&
      MenuItem.drawAlike(submenu, o.submenu)

  /** Whether it is ticked now: as `on` is, else as `checked` was made. */
  def ticked: Boolean = on.map(_()).orElse(checked).contains(true)
}

object MenuItem {
  /** A rule between groups of entries. */
  val separator: MenuItem = MenuItem("", separator = true)

  /** An entry that runs `command`, by its label, with its first chord as the hint, and only while it is enabled. */
  def command(command: Command, icon: MaterialIcon = MaterialIcon.Empty): MenuItem =
    MenuItem(command.label, () => command.run(), icon, command.enabled(), command.chords().headOption)

  /** An entry that is on or off: choosing it hands `toggle` the other. */
  def check(label: String, on: Boolean, toggle: Boolean => Unit, enabled: Boolean = true): MenuItem =
    MenuItem(label, () => toggle(!on), enabled = enabled, checked = Some(on))

  /** An entry ticked as `on` is, which keeps the menu open: choosing it hands `toggle` the other of `on` now, and the
    * tick changes where it is as `on` does (or does not, where `toggle` refuses). */
  def toggle(label: String, on: Val[Boolean], toggle: Boolean => Unit, enabled: Boolean = true,
             keepOpen: Boolean = true): MenuItem =
    MenuItem(label, () => toggle(!on()), enabled = enabled, checked = Some(on()), on = Some(on), keepOpen = keepOpen)

  /** An entry that opens `items` beside it. */
  def sub(label: String, items: List[MenuItem], icon: MaterialIcon = MaterialIcon.Empty): MenuItem =
    MenuItem(label, icon = icon, submenu = items)

  /** Whether `a` and `b` are drawn alike, entry by entry (`drawsAs`). */
  def drawAlike(a: List[MenuItem], b: List[MenuItem]): Boolean = (a eq b) || {
    var x = a
    var y = b
    while (x.nonEmpty && y.nonEmpty && x.head.drawsAs(y.head)) {
      x = x.tail
      y = y.tail
    }
    x.isEmpty && y.isEmpty
  }

  /** Whether a row showing `a` is the one to show `b` as a menu's entries change (`Menu.items`): the same `key`, where
    * `b` has one; else, neither having one, the same label and detail. */
  def matches(a: MenuItem, b: MenuItem): Boolean =
    if (b.key.nonEmpty) a.key == b.key else a.key.isEmpty && a.label == b.label && a.detail == b.detail

  // the same tick to follow: the very one, or none
  private def sameOn(a: Option[Val[Boolean]], b: Option[Val[Boolean]]): Boolean =
    if (a.isEmpty || b.isEmpty) a.isEmpty && b.isEmpty else a.get eq b.get
}

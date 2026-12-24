package everyui.menu

import everyui.component.*
import everyui.component.types.{FontWeight, Plain, Semantics}
import everyui.event.{FocusMoves, Key, KeyEvent, Pointer}
import everyui.focus.{FirstArrow, Focus}
import everyui.i18n.{Direction, Words}
import everyui.kit.Mirror
import everyui.layout.VerticalLayout
import everyui.render.Platform
import everyui.keymap.Chord
import everyui.seam.{KeyCommand, Keys, Policy}
import everyui.theme.{Lighting, Theme}
import everyui.ui
import reactify.*

/** A list of choices over the screen: a context menu where the pointer asked for it (`Menu.at`), one dropped from a
  * button (`Menu.below`), or, on a television, a panel in the middle of the screen under a title (`Menu.show`).
  *
  * Up and Down move through what can be chosen, round from the last to the first; OK or a click chooses, which closes
  * every menu open and then does what the entry says. Right (or a click, or the pointer resting on it for
  * `Menu.hoverDelay`) opens a submenu beside its entry, and Left, Back or Escape closes it, back on that entry; Back or
  * a click outside closes a menu, and the focus goes back where it was. The pointer resting on an entry moves the focus
  * to it, and over the menu a submenu opened from, another entry switches submenus and a plain one closes it; a click
  * outside every menu closes them all. An entry that `keepOpen`s (a box ticked, `MenuItem.toggle`) does its work and
  * leaves every menu open, its tick following the app. `dismissed` hears the menus closed with nothing chosen.
  *
  * Where a pointer is used, a menu a click or a tap opened has the focus on its entry but draws it only once a key is
  * pressed, as a page draws its focus only for the keys (`Focus.visible`): nothing in it is lit (but the current
  * choice, half lit) until a key or the mouse comes to an entry, and the first arrow lights the entry the focus is on.
  * One a key opened, and every menu on a television, has its entry lit at once. An entry stays lit for as long as its
  * submenu is open, however it was opened and wherever the pointer and the focus are, the one entry of its menu that is.
  *
  * A finger's menu too tall for its place (`Menu.touch`, leaving less than `Menu.tapRoom` to tap outside it) goes up
  * as a sheet from the foot of the screen instead, over a dimmed screen that closes it tapped, with a grip at its top
  * dragged down to close it (a Close button to a screen reader); the rest is a menu's as ever.
  *
  * A menu that is up follows its entries (`items`): set them, and only what changed changes. An entry drawn as before
  * keeps its row untouched (a new action on it is taken quietly), one changed is drawn again in its row, and rows come
  * and go only with entries that come and go, matched by their `MenuItem.key`, else by their label and detail. The
  * scroll stays, the focus stays on its entry (or goes to the nearest left, its entry gone), an open submenu stays open
  * and follows its own entries, and the menu's size follows its rows where it was put.
  * {{{
  *   val inbox = Menu.below(bell, entriesOf(alerts()))
  *   alerts.attach(a => inbox.items @= entriesOf(a))
  * }}}
  *
  * {{{
  *   Menu.context(fileRow) {
  *     List(MenuItem("Open", () => open(file)),
  *          MenuItem.command(Keymap.global("file.rename").get),
  *          MenuItem.separator,
  *          MenuItem.sub("Copy", List(MenuItem("Path", () => copy(file.path)), MenuItem("Name", () => copy(file.name)))),
  *          MenuItem.check("Pinned", file.pinned, pin(file, _)),
  *          MenuItem("Delete", () => delete(file), MaterialIcon.Delete, danger = true))
  *   }
  *   Menu.below(moreButton, items)
  * }}} */
class Menu(initial: List[MenuItem], title: String = "", private val under: Option[Menu] = None) extends Container {
  // whether a finger asked for it, read as it is asked for: making its rows can outlast `Pointer.lately` on a slow
  // device, after which the press that asked would no longer count as just now
  private val byTouch: Boolean = Menu.touch
  // the sizes it and its rows are drawn at (`Menu.defaults.look`), read as it is made
  private val menuLook: MenuLook = Menu.defaults.look()
  private val points: Double = menuLook.points
  private val inset: Double = menuLook.inset
  /** As wide as its widest entry asks, and never narrower than `Menu.minWidth`. */
  private val across: Var[Double] = own(Var(Menu.minWidth()))
  /** When its entry with the focus is drawn lit, and whether a mouse resting on one lights it (`Lighting`): as the menu
    * it opened from says, else as the app does (`Theme.lighting`), until it is given its own. */
  val lighting: Policy[Lighting] = own(under match {
    case Some(m) => Policy.follow(m.lighting)
    case None => Policy.follow(Theme.lighting)
  })
  /** What the first arrow does in it opened by a click or a tap, its entry unlit (`FirstArrow`): as the menu it opened
    * from says, else as the app does (`Menu.defaults.firstArrow`: `Lights`, the entry the focus is on), until it is
    * given its own. */
  val firstArrow: Policy[FirstArrow] = own(under match {
    case Some(m) => Policy.follow(m.firstArrow)
    case None => Policy.follow(Menu.defaults.firstArrow)
  })
  /** How it goes up (`OverlayForm`), asked as it goes up and again as its entries are measured: as the menu it opened
    * from says, else as the app does (`Menu.defaults.presentation`: as asked, but a finger's menu too tall for its
    * place as a sheet), until it is given its own. */
  val presentation: Policy[OverlayAsk => OverlayForm] = own(under match {
    case Some(m) => Policy.follow(m.presentation)
    case None => Policy.follow(Menu.defaults.presentation)
  })
  /** Its entries: what it is made from, and what it follows while it is up. Setting them is the update, made as a
    * change of what it shows (`refresh`): an entry drawn as before (`MenuItem.drawsAs`) keeps its row untouched, one
    * changed is drawn again in its row, rows come and go only for entries that come and go, and the scroll, the focus
    * and an open submenu stay. */
  val items: Var[List[MenuItem]] = own(Plain[List[MenuItem]](initial))
  // the submenu open from here, and the row it is open from, while it is up: what keeps that row lit and says it is
  // expanded (each row follows it, so it is here before they are made)
  private var opened: Option[Menu] = None
  private val openedFrom: Var[Option[MenuRow]] = own(Plain[Option[MenuRow]](None))
  // its rows, one for each of its entries, in their order
  private val shown: Var[List[MenuRow]] = own(Plain[List[MenuRow]](initial.map(rowFor)))
  /** Its rows, one for each of its entries. */
  def rows: List[MenuRow] = shown()
  private def rowFor(i: MenuItem): MenuRow =
    new MenuRow(i, across() - inset * 2.0, points, Menu.widest - inset * 2.0, lighting, firstArrow, menuLook,
      openedFrom)
  // a menu to a screen reader, named by its title where it has one, its rows its entries
  semantics @= Semantics("menu", label = title)
  private val column = new Container {
    layout @= Some(VerticalLayout(0.0))
    children ++= rows
  }
  private val heading: Option[TextView] = if (title.isEmpty) None else Some(new TextView {
    content @= title
    font.size @= points * 0.9
    font.weight @= FontWeight.SemiBold
    color := Theme.muted()
  })
  /** Whether it is up as a sheet from the foot of the screen (`Menu.touch`): a finger's menu too tall for its place. */
  def isSheet: Boolean = sheet()
  private val sheet: Var[Boolean] = own(Var(false))
  // whether it is up covering the screen (`OverlayForm.Full`)
  private val full: Var[Boolean] = own(Var(false))
  // how far down a drag on its grip has drawn the sheet
  private val pulled: Var[Double] = own(Var(0.0))
  private val grip: Double = Theme.density().of(OverlaySheet.grip)
  private val top: Val[Double] = own(Val(heading.map(_.size.height() + points * 1.6).getOrElse(inset) +
    (if (sheet()) grip else 0.0)))
  private val scroll = new ScrollContainer {
    content.children += column
  }
  private var settled = false

  across := (if (full()) window.root.size.width() else if (sheet()) math.min(window.root.size.width(), Menu.sheetWidest()) else
    math.min(math.max(Menu.minWidth(), rows.map(_.natural()).foldLeft(0.0)(math.max) + inset * 2.0), Menu.widestIn(window.root)))
  heading.foreach { h =>
    Mirror.place(h, () => size.width(), () => points * 1.2)
    h.position.top := points + (if (sheet()) grip else 0.0)
  }
  scroll.position.left @= inset
  scroll.position.top := top()
  scroll.size.width := across() - inset * 2.0
  // as a sheet, kept `Menu.tapRoom` short of the head of the screen, to be tapped to close it
  scroll.size.height := (if (full()) window.root.size.height() - top() - inset else math.min(column.size.height(),
    window.root.size.height() - (if (sheet()) Menu.tapRoom() else 16.0) - top() - inset))
  size.width := across()
  size.height := top() + scroll.size.height() + inset
  backgroundColor := Theme.raised()
  borderWidth @= 1.0
  borderColor := Theme.border()
  radius @= menuLook.corner
  shadow @= Some(menuLook.shadow)
  children ++= heading.toList ++ List(scroll)
  // round from one end to the other, and never out of the menu
  column.exitAction(Key.ArrowDown, () => choosable.headOption.foreach(_.focus()))
  column.exitAction(Key.ArrowUp, () => choosable.lastOption.foreach(_.focus()))
  // back out of a submenu the way the page reads back (Left, or Right in a right-to-left language)
  column.exitAction(Key.ArrowRight, () => if (under.nonEmpty && Direction.rtl()) Modal.remove(this))
  column.exitAction(Key.ArrowLeft, () => if (under.nonEmpty && !Direction.rtl()) Modal.remove(this))

  rows.foreach(wire)
  items.attach(refresh)

  // `row` answering as an entry of this menu: chosen, it opens its submenu, does its work where it is (one that keeps
  // the menu open, the focus staying on it) or is chosen; as the entry it shows is then, which can change while it is up
  private def wire(row: MenuRow): Unit = {
    row.chosen.attach { _ =>
      if (row.item.submenu.nonEmpty) open(row)
      else if (row.item.keepOpen) row.item.action()
      else choose(row.item)
    }
    row.opened.attach(_ => if (row.item.submenu.nonEmpty) open(row))
    row.menu = Some(this)
    row.event.key.down.attach(k => keyed(row, k))
    // (the pointer's own move onto it, never a still pointer the keys scrolled it under: `Pointer.moved`)
    row.event.pointer.enter.attach(_ => if (Pointer.moved) pointedAt(row))
    row.event.pointer.leave.attach(_ => if (pointed.exists(_ eq row)) pointed = None)
  }

  /** This menu's keys (`Menu.keys`; a submenu's following the menu it opened from), to rebind, unbind or add to here
    * alone. */
  val keys: Keys[Menu.KeyCtx] = under match {
    case Some(m) => m.keys.derive()
    case None => Menu.keys.derive()
  }
  // what the keys do with `e` on `row`
  private[menu] def keysOn(row: MenuRow, e: KeyEvent): Option[() => Unit] = keys.find(e, new Menu.KeyCtx(this, row, e))
  private[menu] def keysListedOn(row: MenuRow): List[everyui.keymap.Command] =
    keys.listed(new Menu.KeyCtx(this, row, KeyEvent(Key.Other, "")))
  // the first or the last entry focused
  private[menu] def toEnd(last: Boolean): Option[() => Unit] = {
    val all = choosable
    (if (last) all.lastOption else all.headOption).map(r => () => r.focus())
  }

  // a letter, or letters typed within a moment of each other, to the next entry they begin (typed, not a command; Home
  // and End are the menu's keys, "menu.first" and "menu.last")
  private def keyed(row: MenuRow, k: KeyEvent): Unit = if (k.key == Key.Other && !k.ctrl && !k.meta && !k.alt) {
    val all = choosable
    if (k.name.length == 1 && k.name.trim.nonEmpty && all.nonEmpty) {
      val now = Platform.ticks()
      val letter = k.name.toLowerCase
      // a new letter after the same one over and over (going round the entries it begins) starts a new word
      val cycling = typed.length > 1 && typed.forall(_ == typed.charAt(0)) && letter.charAt(0) != typed.charAt(0)
      typed = (if (now - typedAt > 800.0 || cycling) "" else typed) + letter
      typedAt = now
      // the same letter again goes on to the next entry it begins
      val word = if (typed.forall(_ == typed.charAt(0))) typed.substring(0, 1) else typed
      val at = all.indexWhere(_ eq row)
      val from = if (word.length == 1) at + 1 else math.max(0, at)
      (0 until all.length).map(i => all((from + i) % all.length))
        .find(_.item.label.toLowerCase.startsWith(word)).foreach(_.focus())
    }
  }
  private var typed = ""
  private var typedAt = 0.0

  // the row the pointer is on
  private var pointed: Option[MenuRow] = None

  /** The pointer arrived on `row`: it takes the focus; a submenu open from another row closes; and a submenu of its own
    * opens once the pointer has rested there `Menu.hoverDelay`, as a desktop menu does. */
  private def pointedAt(row: MenuRow): Unit = if (!pointed.exists(_ eq row)) {
    pointed = Some(row)
    if (!openedFrom().exists(_ eq row)) closeOpened()
    if (row.item.choosable) row.focus()
    if (row.item.choosable && row.item.submenu.nonEmpty && Platform.pointerSupport())
      Platform.after(Menu.hoverDelay(), () =>
        if (pointed.exists(_ eq row) && Focus.showing(row) && !opened.exists(m => Focus.showing(m))) open(row))
  }

  /** The submenu open from here, and any it opened, closed. */
  private def closeOpened(): Unit = {
    opened.foreach { m =>
      m.closeOpened()
      Modal.remove(m)
    }
    opened = None
    openedFrom @= None
  }

  // the submenu `m` closed, however it did (Left, Back, a choice, the screen gone from under it): nothing is open from
  // here, unless another has been opened since
  private def closed(m: Menu): Unit = if (opened.exists(_ eq m)) {
    opened = None
    openedFrom @= None
  }

  /** Whether `x`, `y` is inside this menu. */
  private[menu] def holds(x: Double, y: Double): Boolean =
    x >= absoluteLeft && x < absoluteLeft + size.width() && y >= absoluteTop && y < absoluteTop + size.height()

  /** The pointer at `x`, `y` over the sheet of a submenu opened from here (which is over this menu): passed on to this
    * menu where it is inside it, or to the menu this was opened from; a `click` chooses the row there. Whether a menu
    * had it. */
  private[menu] def pointer(x: Double, y: Double, click: Boolean): Boolean =
    if (holds(x, y)) {
      val on = rows.find(r => r.item.choosable && y >= r.absoluteTop && y < r.absoluteTop + r.size.height())
      // lit under the pointer as though it had come onto the row itself
      rows.foreach(r => r.pointed @= on.exists(_ eq r))
      on.foreach { row =>
        if (click) {
          closeOpened()
          pointed = Some(row)
          row.chosen @= (())
        }
        else pointedAt(row)
      }
      true
    }
    else {
      rows.foreach(_.pointed @= false)
      under.exists(_.pointer(x, y, click))
    }

  /** The entries that can be chosen, in order. */
  def choosable: List[MenuRow] = rows.filter(_.item.choosable)

  // `sub` level with `row`, the entry it opened from, kept on the screen
  private def beside(sub: Menu, row: MenuRow): Unit =
    sub.position.top := Menu.fit(row.absoluteTop - inset, sub.size.height(), sub.window.root)

  /** The submenu open from it, while one is. */
  def submenu: Option[Menu] = opened

  // how far its entries are scrolled
  private[menu] def scrolled: Var[Double] = scroll.offset

  /** Its entries become `next` (`items`), as a change of what it shows: each matched to the row that showed it
    * (`MenuItem.matches`: by its key, else by its label and detail, alike ones in their order). A row whose entry is
    * drawn as before is left untouched; one whose entry changed draws it in place (`MenuRow.update`), and is made again
    * only where its shape changed (`MenuRow.sameShape`); rows come for new entries where they fall, and go, taken
    * apart, with entries gone. The scroll stays where it was; the focus stays on its row, or goes to the one made
    * again in its place, or, its entry gone, to the nearest that is left after it, else before it; and an open
    * submenu stays open and follows its entry's own entries, or closes with its entry. Its size follows its rows, and
    * where it is put (under its anchor, at the pointer) with it. */
  private def refresh(next: List[MenuItem]): Unit = if (!takenApart) Val.untracked {
    val old = shown().toArray
    val taken = new Array[Boolean](old.length)
    // the row of `old` each entry of `next` goes to, or -1 for a new one
    val from = next.map { i =>
      var found = -1
      var k = 0
      while (found < 0 && k < old.length) {
        if (!taken(k) && MenuItem.matches(old(k).item, i)) found = k
        k += 1
      }
      if (found >= 0) taken(found) = true
      found
    }.toArray
    val entries = next.toArray
    // what becomes of each old row: kept (itself), made again (the new one), or gone (null)
    val becomes = new Array[MenuRow](old.length)
    // and what each entry's row is, where it is kept
    val rowsNow = new Array[MenuRow](entries.length)
    var i = 0
    while (i < entries.length) {
      val k = from(i)
      if (k >= 0 && MenuRow.sameShape(old(k).item, entries(i))) {
        rowsNow(i) = old(k)
        becomes(k) = old(k)
      }
      i += 1
    }
    val unchanged = old.length == entries.length && {
      var same = true
      var j = 0
      while (same && j < old.length) {
        same = (rowsNow(j) eq old(j)) && entries(j).drawsAs(old(j).item)
        j += 1
      }
      same
    }
    if (unchanged) {
      // nothing drawn changes: each row only takes its entry, for what it does
      var j = 0
      while (j < old.length) {
        old(j).update(entries(j))
        j += 1
      }
      openedFrom().foreach(r => opened.foreach(_.items @= r.item.submenu))
    }
    else {
      // the submenu open from an entry that goes, or no longer has one, closes first
      val subAt = openedFrom().map(r => old.indexWhere(_ eq r)).getOrElse(-1)
      val subTo = if (subAt < 0) -1 else from.indexWhere(_ == subAt)
      if (openedFrom().nonEmpty && (subTo < 0 || entries(subTo).submenu.isEmpty)) closeOpened()
      // the rows kept draw what changed; the others are made, for what is new and where a shape changed
      i = 0
      while (i < entries.length) {
        if (rowsNow(i) != null) rowsNow(i).update(entries(i))
        else {
          val made = rowFor(entries(i))
          wire(made)
          rowsNow(i) = made
          if (from(i) >= 0) becomes(from(i)) = made
        }
        i += 1
      }
      // where the focus goes: its row, the one made in its place, or the nearest left after it, else before it
      val focusAt = old.indexWhere(r => Focus.focused().exists(_ eq r))
      val focusTo: Option[MenuRow] =
        if (focusAt < 0) None
        else {
          def left(k: Int): Boolean = becomes(k) != null && becomes(k).item.choosable
          val after = (focusAt + 1 until old.length).find(left)
          val before = (0 until focusAt).reverse.find(left)
          if (left(focusAt)) Some(becomes(focusAt))
          else after.orElse(before).map(becomes(_))
            .orElse(rowsNow.find(_.item.choosable))
        }
      // (a row kept is focused before the others go, so the focus never passes through another on the way)
      focusTo.foreach(r => if (old.exists(_ eq r) && !Focus.focused().exists(_ eq r)) r.focus())
      // the pointer stays on a row kept, and on no other
      pointed = pointed.filter { p =>
        val k = old.indexWhere(_ eq p)
        k >= 0 && (becomes(k) eq p)
      }
      val list = rowsNow.toList
      shown @= list
      column.children @= list.toVector
      if (focusAt >= 0) {
        if (focusTo.isEmpty) focus()
        else if (!old.exists(_ eq focusTo.get)) focusTo.get.focus()
      }
      // the submenu left open follows its entry: its row, or the one made in its place
      if (openedFrom().nonEmpty && subTo >= 0) {
        val row = rowsNow(subTo)
        if (!openedFrom().exists(_ eq row)) {
          openedFrom @= Some(row)
          opened.foreach(beside(_, row))
        }
        opened.foreach(_.items @= row.item.submenu)
      }
      // and the rows gone, or made again, taken apart
      var k = 0
      while (k < old.length) {
        if (!(becomes(k) eq old(k))) old(k).dispose()
        k += 1
      }
    }
  }

  /** Everything chosen, every menu closes (this one and those it opened from), and then the entry does its work. */
  private def choose(item: MenuItem): Unit = {
    root.settled = true
    Menu.closeFrom(this)
    item.action()
  }

  private def root: Menu = under.map(_.root).getOrElse(this)

  /** `row`'s submenu, beside it the way the page reads (on its right, or its left in a right-to-left language), or on
    * the other side where that has no room. */
  private def open(row: MenuRow): Unit = {
    val sub = new Menu(row.item.submenu, "", Some(this))
    sub.position.left := {
      val right = absoluteLeft + size.width() - inset
      val left = absoluteLeft - sub.size.width() + inset
      val fitsRight = right + sub.size.width() <= sub.window.root.size.width() - 8.0
      if (Direction.rtl()) (if (left >= 8.0 || !fitsRight) math.max(8.0, left) else right)
      else if (fitsRight) right else math.max(8.0, left)
    }
    beside(sub, row)
    opened = Some(sub)
    openedFrom @= Some(row)
    sub.up(over = true)
    // the pointer over the menus under it reaches them through its sheet: another entry there switches submenus, a
    // plain one closes it, and a click there chooses; a click outside every menu closes them all
    sub.parent().foreach { sheet =>
      sheet.event.pointer.move.attach(e => if (!sub.holds(e.x, e.y)) pointer(e.x, e.y, click = false))
      sheet.event.click.attach(e => if (!pointer(e.x, e.y, click = true)) Menu.closeFrom(this))
    }
  }

  /** Put it up, the focus on its current choice (an `active` entry), else its first entry that can be chosen: over what
    * is up with `over` (a submenu), `dim` and `centre`d for a menu in the middle of the screen. A menu opened while another is on top takes its place; one
    * opened from a dialog goes over it, and the dialog is there again once it closes. */
  private[menu] def up(over: Boolean = false, dim: Boolean = false, centre: Boolean = false,
                       dismissed: () => Unit = () => (), room: () => Double = () => window.root.size.height() - 16.0): Unit = {
    val first: Component = choosable.find(_.item.active).orElse(choosable.headOption).getOrElse(this)
    val after = () => {
      under.foreach(_.closed(this))
      if (under.isEmpty && !settled) dismissed()
    }
    // how it goes up, as its presentation says (`OverlayForm`): by default as asked, but a finger's menu too tall for
    // its place, now or once its entries are measured, as a sheet
    val asked = if (centre) OverlayForm.Centred else OverlayForm.Drop
    val form = () => presentation()(OverlayAsk(asked, byTouch,
      top() + column.size.height() + inset <= room() - Menu.tapRoom(), window.root.size.width()))
    val now = form()
    // (one dropped that the app puts in the middle goes up as a remote's menu does, over a dimmed screen)
    val middle = now == OverlayForm.Centred && asked != OverlayForm.Centred
    if (over || !Modal.top.forall(_.kind == "Menu"))
      Modal.over(this, first, after, dim = dim || middle, centre = centre || middle)
    else Modal.show(this, first, after, dim = dim || middle, centre = centre || middle)
    if (now == OverlayForm.Full) asFull()
    else {
      val sheeted = () => if (!sheet() && form() == OverlayForm.Sheet) asSheet()
      follow(column.size.height, (_: Double) => sheeted())
      sheeted()
    }
  }

  /** Up as a sheet from the foot of the screen, over a dimmed screen, as wide as the screen (up to
    * `Menu.sheetWidest`) and at least `Menu.tapRoom` short of its head: a grip at its top, dragged down to close it
    * (or activated, by a screen reader), and the dimmed screen above it tapped to close it. */
  private def asSheet(): Unit = {
    sheet @= true
    // the one sheet (`OverlaySheet`), its grip in the room kept at the menu's top
    OverlaySheet.place(this, pulled)
    children += OverlaySheet.handle(this, pulled)
  }

  /** Up covering the screen (`OverlayForm.Full`): as wide and as tall as it, at its head, its entries scrolling. */
  private def asFull(): Unit = {
    full @= true
    radius @= 0.0
    OverlaySheet.cover(this)
  }

  override def kind: String = "Menu"
}

object Menu {
  /** The app's values every menu follows until it is given its own. */
  object defaults {
    /** The sizes every menu and its rows are drawn at (`MenuLook`): EveryUI's own, its words `textSize`, under the
      * app's tokens, followed as they change, until the app gives its own. */
    val look: Policy[MenuLook] = new Policy(MenuLook.fromTokens)
    /** What the first arrow does in a menu a click or a tap opened (`FirstArrow`): `Lights` the entry the focus is on,
      * by default (Matt's ruling, 0dc62cda), rather than moving on from a place never seen. */
    val firstArrow: Policy[FirstArrow] = new Policy[FirstArrow](FirstArrow.Lights)
    /** How a menu goes up (`OverlayForm`): as it is asked to (dropped from a button or at the pointer, a remote's in
      * the middle), but a finger's too tall for its place, leaving less than `tapRoom` to tap outside it, up as a sheet
      * from the foot of the screen (68b22790, 5f2df3f9). */
    val presentation: Policy[OverlayAsk => OverlayForm] =
      new Policy[OverlayAsk => OverlayForm](Menu.ownWay)
  }
  /** What a menu's key commands act on: the menu, the row the keys are on, and the press. */
  final class KeyCtx(val menu: Menu, val row: MenuRow, val event: KeyEvent)

  private def command(id: String, word: String, chords: String*)(run: KeyCtx => Option[() => Unit]): KeyCommand[KeyCtx] =
    new KeyCommand[KeyCtx](id, () => Words(word), chords.toList.map(Chord.parse), run)

  /** Every menu's keys (`everyui.seam.Keys`): the arrow the words run towards opens an entry's submenu
    * ("menu.open"), Space chooses an entry as Enter does ("menu.choose"; one that keeps the menu open is ticked where it
    * is), and Home and End go to the first and the last entry ("menu.first", "menu.last"). The arrows up and down move
    * the focus as ever, round from one end to the other; a letter goes to the next entry it begins. */
  val keys: Keys[KeyCtx] = Keys[KeyCtx](
    command("menu.open", "keys.openSubmenu", "Onward")(c =>
      if (c.row.item.enabled && c.row.item.submenu.nonEmpty) Some(() => c.row.opened @= (())) else None),
    command("menu.choose", "keys.choose", "Space")(c => if (c.row.item.enabled) Some(() => c.row.chosen @= (())) else None),
    command("menu.first", "keys.first", "Home", "Shift+Home")(_.menu.toEnd(last = false)),
    command("menu.last", "keys.last", "End", "Shift+End")(_.menu.toEnd(last = true)))

  /** How big a menu's words are: a television's app sets it larger once, before it opens any. */
  val textSize: Var[Double] = Var(14.0)
  /** The least width of a menu. */
  val minWidth: Var[Double] = Var(200.0)
  /** The widest a menu is drawn: the screen's width less a margin each side, its entries wrapping within it. */
  def widest: Double = widestIn(ui)
  private[menu] def widestIn(root: everyui.WindowRoot): Double = math.max(Menu.minWidth(), root.size.width() - 16.0)
  /** How long the pointer rests on an entry with a submenu before it opens, in seconds. */
  val hoverDelay: Var[Double] = Var(0.3)
  /** How much of the head of the screen a menu up as a sheet leaves uncovered, at the least, to be tapped to close it:
    * a finger's width. */
  val tapRoom: Var[Double] = Var(48.0)
  /** The widest a menu up as a sheet is drawn (on a tablet), in the middle of the foot of the screen: every sheet's,
    * a picker's and a dialog's too (`OverlaySheet.widest`, this same `Var`). */
  val sheetWidest: Var[Double] = OverlaySheet.widest


  /** Whether a menu put up now is a finger's, which goes up as a sheet from the foot of the screen where it is too tall
    * for its place, leaving less than `tapRoom` to tap outside it: what was used just now was a finger (a tap on a
    * touch laptop as on a phone), or, with no pointer used just now, the screen is touched and has no fine pointer (a
    * phone's menu opened by the app). Never where a remote moves the focus; a mouse's and the keys' menus drop as
    * ever. */
  def touch: Boolean = OverlayAsk.finger

  /** EveryUI's own way a menu goes up (`defaults.presentation`). */
  val ownWay: OverlayAsk => OverlayForm = a => if (a.finger && !a.fits) OverlayForm.Sheet else a.asked

  /** A menu in the middle of the screen under `title`, over a dimmed screen: what a remote's menu is. */
  def show(items: List[MenuItem], title: String = "", dismissed: () => Unit = () => ()): Menu = {
    val menu = new Menu(items, title)
    menu.up(dim = true, centre = true, dismissed = dismissed)
    menu
  }

  /** A context menu with its corner at `x`, `y` (where the pointer asked for it), kept on the screen. */
  def at(x: Double, y: Double, items: List[MenuItem], dismissed: () => Unit = () => ()): Menu = {
    val menu = new Menu(items)
    // reaching the way the page reads from the pointer: leftward in a right-to-left language
    menu.position.left := math.max(8.0, math.min(if (Direction.rtl()) x - menu.size.width() else x,
      menu.window.root.size.width() - menu.size.width() - 8.0))
    menu.position.top := fit(y, menu.size.height(), menu.window.root)
    menu.up(dismissed = dismissed)
    menu
  }

  /** A menu dropped from `anchor`: under it at its start, or over it where below has no room. Closed, it gives the focus
    * back to what had it before the press that opened it, where that press moved the focus to `anchor` (a field's focus,
    * a button pressed for its menu): else to what had it as it opened, `anchor` most often. */
  def below(anchor: Component, items: List[MenuItem], dismissed: () => Unit = () => (),
            presentation: Option[OverlayAsk => OverlayForm] = None): Menu = {
    // asked before the menu takes the focus, which moves it again
    // (or, where a click takes no focus, let it go from there: Focus.clicked)
    val back = if (Pointer.recent && (Focus.focused().exists(_ eq anchor) ||
      (Focus.focused().isEmpty && !Platform.remoteNavigation()))) FocusMoves.before
      else None
    val menu = new Menu(items)
    // (one asked to go up its own way, its presentation given before it does)
    presentation.foreach(p => menu.presentation @= p)
    val left = anchor.absoluteLeft
    val top = anchor.absoluteTop
    // its gap from the anchor (`Theme.density`)
    val gap = Theme.density().of(4.0)
    val after = top + anchor.size.height() + gap
    // lined up with the anchor's start: its right edge in a right-to-left language
    menu.position.left := math.max(8.0, math.min(if (Direction.rtl()) left + anchor.size.width() - menu.size.width() else left,
      menu.window.root.size.width() - menu.size.width() - 8.0))
    menu.position.top := {
      if (after + menu.size.height() <= menu.window.root.size.height() - 8.0) after
      else math.max(8.0, top - menu.size.height() - gap)
    }
    // too tall for the room under it or over it, a finger's goes up as a sheet
    menu.up(dismissed = dismissed,
      room = () => math.max(menu.window.root.size.height() - 8.0 - after, top - (8.0 + gap)))
    back.foreach(b => Modal.returnTo(menu, Some(b)))
    menu
  }

  /** `target`'s context menu, made afresh each time it is asked for: at the pointer for the secondary button, and
    * dropped from `target` for the keyboard's menu key or OK held on it (a remote's long press). */
  def context(target: Component)(items: => List[MenuItem]): Unit = {
    target.event.pointer.menu.attach { e =>
      e.consume()
      at(e.x, e.y, items)
    }
    target.event.hold.attach(_ => below(target, items))
    target.event.key.down.attach(k => if (k.key == Key.ContextMenu) below(target, items))
  }

  /** Where a menu `height` tall starting at `y` goes to stay on the screen. */
  private[menu] def fit(y: Double, height: Double, root: everyui.WindowRoot): Double =
    math.max(8.0, math.min(y, root.size.height() - height - 8.0))

  /** `menu` closed, and each it was opened from. */
  private def closeFrom(menu: Menu): Unit = {
    Modal.remove(menu)
    menu.under.foreach(closeFrom)
  }
}

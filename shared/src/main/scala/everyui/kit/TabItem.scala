package everyui.kit

import everyui.component.*
import everyui.Color
import everyui.chat.{Avatar, Participant}
import everyui.component.types.{FontWeight, Semantics}
import everyui.event.{Key, KeyEvent, Keys}
import everyui.i18n.Words
import everyui.font.MaterialIcon
import everyui.layout.HorizontalLayout
import everyui.menu.{Menu, MenuItem}
import everyui.render.Platform
import everyui.theme.{FocusLook, Icons, Lighting, Theme}
import reactify.*

/** One tab of a `TabBar`: its label, in the accent and underlined while it is the one shown, lit while focused. A
  * click shows it, and so does the focus landing on it where the bar says (`showOnFocus`: a remote moving along).
  *
  * Around the label are slots an app fills: `icon` before it (a file's type), `marker` after it (an unsaved file's
  * dot, a count); and a closable tab ends in a close button, which asks the bar to close it (`TabBar.closing`) rather
  * than showing it, as a click on it with the middle button does.
  *
  * A `lead` goes first of all (`TabLead`): somebody's avatar, which turns a ring while the tab is `busy` (an agent at
  * work in it) and says `busyDetail` to a pointer resting on it and to a screen reader; or an icon. The avatar keeps
  * the ring's room whether or not it is busy, so the label does not move as it starts and stops. The lead can change
  * after the tab is made (`lead @= TabLead.Person(renamed)`), as the label can: to one of the same kind, the face or
  * icon shown follows it in place, the tab as wide as it was; to another kind, its view is made afresh, and the tab
  * widens or narrows by the difference (an avatar's room is 20 and its ring's outset each side, an icon 18; no lead
  * none, nor the gap after it).
  *
  * `menu` is the tab's context menu (`TabBar.tabMenu`): the secondary button opens it at the pointer, keeping the
  * browser's own away only where there is one; the menu key, Shift+F10 and OK held (a remote's long press) drop it from
  * the tab. A tab is read as a tab (`Semantics("tab")`), by its words, and says whether it is the one shown
  * (`selected`: the web's aria-selected), each tab following `current` as it changes. */
class TabItem(val key: String, title: String, current: Var[String], closable: Boolean = false,
              close: String => Unit = _ => (), showOnFocus: Boolean = true, firstLead: TabLead = TabLead.None,
              menu: String => List[MenuItem] = _ => Nil, lighting: Val[Lighting] = Theme.lighting)
  extends Container {
  // the sizes it is drawn at, its bar's (`TabBar.defaults.look`), read as it is made
  private val tabLook: TabBarLook = TabBar.defaults.look()
  /** Whether it is drawn lit with the focus, as its bar's lighting says (`Lighting`): by default where the keys moved
    * the focus to it, or a remote. */
  val lit: Val[Boolean] = own(Val(lighting().lit(focused(), focusShown())))
  val label: Var[String] = Var(title)
  /** Whether what the tab shows is at work: a ring turns around its avatar, where it is led by one. */
  val busy: Var[Boolean] = Var(false)
  /** What it is doing while busy ("Running bash"), said by the avatar. */
  val busyDetail: Var[String] = Var("")
  val icon: Var[Option[Component]] = Var(None)
  val marker: Var[Option[Component]] = Var(None)
  /** What its `marker` says in its bar's list of tabs (`TabBar.listEntry`), where a view cannot go: a dot ("●") while
    * it has one, by default (None); the app's own words ("3", "unsaved") instead. */
  val markNote: Var[Option[String]] = Var(None)

  private def selected: Boolean = current() == key
  // whether a pointer rests on it: the bar's divider before what trails the tabs hides beside a last tab lit so
  private[kit] lazy val pointerOver: Var[Boolean] = {
    val over = own(Var(false))
    event.pointer.enter.attach(_ => over @= true)
    event.pointer.leave.attach(_ => over @= false)
    over
  }
  /** What leads the label (`TabLead`), changeable as the label is: a renamed persona's face, a new portrait. */
  val lead: Var[TabLead] = own(Var(firstLead))
  // who the avatar shows and which icon: the lead's view follows them in place while the lead keeps its kind
  private val who: Var[Participant] = Var(Participant("", ""))
  private val glyph: Var[MaterialIcon] = Var(MaterialIcon.Empty)
  private val leads: Var[Option[Component]] = Var(None)
  private var ledBy: String = "none"

  /** What leads the label now: the avatar in the ring's room, or the icon. */
  def leadView: Option[Component] = leads()

  private def made(kind: String): Option[Component] = kind match {
    case "person" =>
      val face = new Avatar(who(), tabLook.face)
      face.busy := busy()
      face.busyDetail := busyDetail()
      val room = BusyRing.outset(tabLook.face)
      face.position.left @= room
      face.position.top @= room
      Some(new Container {
        size.width @= tabLook.face + room * 2.0
        size.height @= tabLook.face + room * 2.0
        children += face
      })
    case "icon" =>
      val view = new MaterialIconView(glyph(), tabLook.glyph) {
        color := (if (selected) Theme.accent() else Theme.muted())
      }
      view.icon := glyph()
      Some(view)
    case _ => None
  }

  // a person for a person, an icon for an icon, is the same view showing the new one; another kind is made afresh
  // and the one it replaces taken apart, once it is off the row
  private def relead(l: TabLead): Unit = {
    val kind = l match {
      case TabLead.Person(p) =>
        who @= p
        "person"
      case TabLead.Icon(i) =>
        glyph @= i
        "icon"
      case _ => "none"
    }
    if (kind != ledBy) {
      ledBy = kind
      val old = leads()
      leads @= made(kind)
      old.foreach(_.dispose())
    }
  }
  relead(lead())
  lead.attach(relead)

  private val text = new TextView {
    content := label()
    font.size @= tabLook.points
    font.weight := (if (selected) FontWeight.Bold else FontWeight.SemiBold)
    color := (if (selected) Theme.accentText() else if (TabItem.this.lit()) FocusLook.inkOf(Theme.text())
      else Theme.muted())
  }
  /** The close button's glyph, on a closable tab (its target, `closeTarget`, the room round it). */
  val closeButton: Option[MaterialIconView] = if (!closable) None else Some(new MaterialIconView(Icons.close(),
    tabLook.closeGlyph) {
    color := Theme.muted()
    tapSlop @= true
    event.click.attach { e =>
      e.consume()
      close(key)
    }
  })
  private val row = new Container {
    layout @= Some(HorizontalLayout(tabLook.tabGap, middle = true))
    children := leads().toVector ++ icon().toVector ++ Vector(text) ++ marker().toVector ++ closeButton.toVector
  }
  // the close target, made once the pointer comes onto it, a press lands in it, the tab has the focus (so Tab reaches
  // it next) or something asks for it: a tab never pointed at or focused carries none
  private var closer: TabClose = null
  private def target(): Option[TabClose] = closeButton.map { b =>
    if (closer == null) {
      closer = new TabClose(b, row, label, lighting, () => close(key))
      children @= closer +: children()
    }
    closer
  }
  /** The room round the close button that closes the tab (`TabClose`), on a closable tab: a click in it closes, anywhere
    * else on the tab shows it. */
  def closeTarget: Option[TabClose] = target()
  /** Whether `x`, `y` (the window's) is in the close target, made or not. */
  def closeHolds(x: Double, y: Double): Boolean = closeButton.exists(b => TabClose.holds(b, absoluteTop, x, y))
  // its lead, icon, words, marker and close button, in a row (for the specs)
  private[kit] def rowView: Container = row
  private val underline = new Container {
    size.height @= 3.0
    backgroundColor := (if (selected) Theme.accent() else Color.Clear)
  }

  focusable @= true
  size.width := row.size.width() + tabLook.tabPad * 2.0
  size.height @= tabLook.height
  backgroundColor := (if (lit()) FocusLook.fillOf(Theme.controlLit()) else Color.Clear)
  row.position.left @= tabLook.tabPad
  row.position.top := (tabLook.height - row.size.height()) / 2.0
  underline.size.width := size.width()
  underline.position.top @= tabLook.height - 3.0
  children ++= List(row, underline)
  // on a turn of its own: the focus is still settling, and what the tab shows may be a few dozen components
  if (showOnFocus) focused.attach(on => if (on && !selected) Platform.later(() => current @= key))
  event.click.attach { e =>
    e.consume()
    if (closeHolds(e.x, e.y)) close(key) else current @= key
  }
  // the close target lit under a hovering pointer and while pressed, told by the tab, over whose words it lies
  if (closable) {
    event.pointer.move.attach(e => if (closer != null || (!e.finger && closeHolds(e.x, e.y))) target().foreach(_.moved(e)))
    event.pointer.leave.attach(_ => if (closer != null) closer.left())
    event.pointer.down.attach(e => if (closer != null || closeHolds(e.x, e.y)) target().foreach(_.pressed(e)))
    event.pointer.up.attach(e => if (closer != null) closer.released(e))
    focused.attach(on => if (on) target())
  }
  // the middle button closes a closable tab, as a browser's does
  if (closable) event.pointer.middle.attach { e =>
    e.consume()
    close(key)
  }
  // selected or not, true and false alike, as `current` changes; an app setting its own (`semantics @= ...`) replaces it
  semantics := Semantics("tab", selected = Some(selected))
  event.pointer.menu.attach { e =>
    val items = menuItems
    if (items.nonEmpty) {
      e.consume()
      if (Platform.remoteNavigation()) Menu.show(items, label()) else Menu.at(e.x, e.y, items)
    }
  }
  event.hold.attach(_ => openMenu())
  /** The bar it is on, whose keys it answers by (`TabBar.keys`: its menu on the menu key, Delete closing it where it
    * closes, as its close button does, Home and End, and Alt+Shift with an arrow moving it along). */
  private[kit] var bar: Option[TabBar] = None
  override def keysFor(e: KeyEvent): Option[() => Unit] = bar.flatMap(_.keysOn(this, e))
  override def keysWithin(e: KeyEvent): Option[() => Unit] = None
  override def keysListed: List[everyui.keymap.Command] = bar.map(_.keysListedOn(this)).getOrElse(Nil)
  /** Whether it closes (a close button, Delete). */
  private[kit] def closes: Boolean = closable
  /** Closed, as its close button closes it. */
  private[kit] def closeIt(): Unit = close(key)

  // Alt+Shift and an arrow moves the tab along its bar (`TabBar`), rather than the focus
  override def keepsEvent(e: KeyEvent): Boolean = (e.alt && e.shift && Keys.isArrow(e.key)) || super.keepsEvent(e)

  // its menu: the app's, else, on a closable tab, Close, so the keys reach what its close button does
  private def menuItems: List[MenuItem] = {
    val own = menu(key)
    if (own.isEmpty && closable) List(MenuItem(Words.close, () => close(key))) else own
  }

  /** Its menu, dropped from it, where it has one. */
  def openMenu(): Unit = {
    val items = menuItems
    if (items.nonEmpty) {
      if (Platform.remoteNavigation()) Menu.show(items, label()) else Menu.below(this, items)
    }
  }
}

object TabItem {
  val padH: Double = 18.0
  /** How big a lead avatar is. */
  val face: Double = 20.0
}

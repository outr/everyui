package everyui.kit

import everyui.{Color, Gradient}
import everyui.color.ColorTrack
import everyui.component.*
import everyui.component.types.Semantics
import everyui.event.{Key, KeyEvent}
import everyui.i18n.{Direction, Words}
import everyui.layout.HorizontalLayout
import everyui.menu.{MenuItem, MenuPicture}
import everyui.render.{Gestures, Platform}
import everyui.keymap.Chord
import everyui.seam.{KeyCommand, Keys, Policy}
import everyui.theme.{Lighting, Theme}
import reactify.*

/** A strip of tabs on a rule, `width` wide, scrolling along when there are more than fit: a page's sections, an
  * editor's open files. `current` is the key of the one shown, and closing it shows the one shown before it (`remove`).
  * With `showOnFocus` a tab shows itself as the focus lands on it, as moving along a TV's tab bar does; without, only a
  * click or Enter shows one.
  *
  * Where the tabs are wider than the bar the strip scrolls with no scrollbar (a page's would lie over the shown tab's
  * underline): by a finger, a touchpad, the wheel, turned down or sideways, and the keys, the tab shown kept in view,
  * each end with more beyond it faded above the tabs' foot. A "▾" at the bar's end then lists every tab to show one
  * (`overflowList`, `listEntry`).
  *
  * {{{
  *   val bar = TabBar(List("overview" -> "Overview", "cast" -> "Cast"), section, width)   // fixed sections
  *
  *   val files = new TabBar(openFile, width, showOnFocus = false)                            // open files
  *   val tab = files.add(path, name, closable = true)
  *   tab.marker @= Some(dot)                            // unsaved
  *   files.closing.attach(path => askThenClose(path))   // the close button, or the app's own Ctrl+W
  *   files.tabMenu @= (path => List(MenuItem("Reveal in tree", () => tree.reveal(path))))   // a right-click
  *   files.addMenu @= Some(() => List(MenuItem("New file", () => newFile())))   // a "+" after the last tab
  *
  *   files.add(path, name, closable = true, lead = TabLead.Icon(MaterialIcon.Description))   // led by an icon
  *   val chat = files.add("c-7", "Release plan", closable = true, lead = TabLead.Person(helper))
  *   chat.busy @= true                                  // a ring turns around its avatar while the agent works
  *   chat.busyDetail @= "Running bash"
  * }}} */
class TabBar(current: Var[String], width: => Double, showOnFocus: Boolean = true) extends Container {
  /** The sizes it and its tabs are drawn at (`TabBar.defaults.look`), read as it is made. */
  private[kit] val barLook: TabBarLook = TabBar.defaults.look()
  /** The tabs, in order. */
  val tabs: Var[List[TabItem]] = Var(Nil)
  /** Heard with a closable tab's key when its close button is pressed: the app decides (a file with unsaved work asks
    * first) and calls `remove`. */
  val closing: Channel[String] = Channel[String]
  /** Each tab's context menu, by its key, empty (none) by default: asked for with the secondary button, the menu key,
    * Shift+F10 or OK held on the tab (`TabItem.openMenu`). The browser's own menu is kept away only from a tab that has
    * one. */
  val tabMenu: Var[String => List[MenuItem]] = Var((_: String) => Nil)
  /** When the tab with the focus is drawn lit (`Lighting`): as the app says (`Theme.lighting`) until it is given its
    * own. */
  val lighting: Policy[Lighting] = own(Policy.follow(Theme.lighting))
  /** A "+" after the last tab that drops this menu, made afresh each time, as a browser's new-tab button: none (no
    * button, the bar as it is without one) by default. It stays at the bar's end while the tabs scroll before it. */
  val addMenu: Var[Option[() => List[MenuItem]]] = Var(None)
  /** What the "+" is called: its tooltip and its name to a screen reader. */
  val addLabel: Var[String] = own(Var(TabBar.addWord))
  /** The app's own controls after the "+" (a pin, a split), in order: with it, they stay at the bar's end while the
    * tabs scroll before them, set apart from the last tab by the divider before them all. Each sits centred down the
    * bar, as wide as it is. */
  val trailing: Var[List[Component]] = Var(Nil)
  /** When a "▾" after the "+" (before the app's own) lists every tab (`TabOverflow`): while the tabs are wider than
    * the bar, by default. The list has each tab in the strip's order (`listEntry`), the one shown marked and those out
    * of view set apart by a rule; choosing one shows it, scrolled into view, as a click on it does. */
  val overflowList: Var[TabOverflow] = Var(TabOverflow.WhileOverflowing)
  /** What the "▾" is called: its tooltip, its name to a screen reader, and the list's title on a television. */
  val listLabel: Var[String] = own(Var(TabBar.listWord))
  /** Each tab's entry in the "▾"'s list, as the app draws it: `TabBar.entryOf` (its lead's icon or face, its label,
    * its marker as a note) by default. Choosing it shows the tab and then does the entry's own action, if any. */
  val listEntry: Var[TabItem => MenuItem] = Var((t: TabItem) => TabBar.entryOf(t))

  private var plus: Option[TabAdd] = None
  private var lister: Option[TabListButton] = None
  // whether the fades were made (`fades`), which only a bar that overflowed needs
  private var fadesMade = false
  // how much room what trails the tabs takes, the divider before it with it, the "▾" counted or not
  private def roomFor(list: Boolean): Double = {
    val parts = (if (addMenu().isEmpty) 0.0 else barLook.addWidth) + (if (list) barLook.addWidth else 0.0) +
      trailing().map(_.size.width()).sum
    if (addMenu().isEmpty && !list && trailing().isEmpty) 0.0 else barLook.divider + parts
  }
  // whether the "▾" is there: as `overflowList` says, the tabs overflowing where they would not fit without it
  private val listing: Val[Boolean] = Val(overflowList() match {
    case TabOverflow.Never => false
    case TabOverflow.Always => true
    case TabOverflow.WhileOverflowing => tabs().map(_.size.width()).sum > width - roomFor(list = false) + 0.5
  })
  // whether anything trails the tabs (the "+", the "▾", the app's own), and how wide it is
  private def trails: Boolean = addMenu().nonEmpty || listing() || trailing().nonEmpty
  private def trailRoom: Double = roomFor(listing())
  // how wide the "+" is where there is one, which the "▾" and the app's own go after
  private def addRoom: Double = if (addMenu().isEmpty) 0.0 else barLook.addWidth
  private def listRoom: Double = if (listing()) barLook.addWidth else 0.0
  // the keys shown, the latest first, however `current` came to change: where the tab shown goes, the one before it
  private var history: List[String] = List(current())
  current.attach(k => history = k :: history.filterNot(_ == k))
  // the way the tabs read on, and back: Right and Left, or the other way round in a right-to-left language
  private def onward: Key = if (Direction.rtl()) Key.ArrowLeft else Key.ArrowRight
  private def backward: Key = if (Direction.rtl()) Key.ArrowRight else Key.ArrowLeft

  private val scroll = new ScrollContainer(horizontal = true) {
    // with what trails the tabs as wide as the tabs, so it sits just after the last, and no wider than leaves it room
    size.width := (if (!trails) width else math.max(0.0, math.min(width - trailRoom, content.size.width())))
    position.left := (if (Direction.rtl()) width - size.width() else 0.0)
    size.height @= barLook.height
    content.layout @= Some(HorizontalLayout(0.0))
    content.children := tabs().toVector
    // no scrollbar: the page's would lie over the foot of the tabs, the shown one's underline under its thumb. The
    // strip scrolls by a finger, a touchpad, the wheel (turned down too, most mice having no sideways wheel) and the
    // keys, the tab shown kept in view (`revealShown`), and its ends fade where there is more (`fades`)
    bar @= false
    wheelAlong @= true
    revealMargin @= math.max(revealMargin(), fadeLength)

    // on past the last tab, the "+", else the "▾", else the first of the app's own
    override def focusExit(direction: Key): Option[Option[Component]] = trailerAfter(None) match {
      case Some(c) if direction == onward => Some(Some(c))
      case _ => super.focusExit(direction)
    }
  }
  // the length of each end's fade over the tabs, read as the bar is made (`TabBar.fade` under `Theme.density`)
  private lazy val fadeLength: Double = Theme.density().of(TabBar.fade)
  // what trails the tabs, in order: the "+", the "▾", the app's own; the one after `from` (None: after the last tab),
  // and the one before it (the last tab, before the first)
  private def trailers: List[Component] =
    plus.filter(_ => addMenu().nonEmpty).toList ++ lister.filter(_ => listing()).toList ++ trailing()
  private def trailerAfter(from: Option[Component]): Option[Component] = from match {
    case None => trailers.headOption
    case Some(c) => trailers.dropWhile(t => !(t eq c)).drop(1).headOption
  }
  private def trailerBefore(from: Component): Option[Component] =
    trailers.takeWhile(t => !(t eq from)).lastOption.orElse(tabs().lastOption)
  // on and back from one of what trails the tabs
  private def trailerExit(from: Component, direction: Key): Option[Option[Component]] =
    if (direction == onward) trailerAfter(Some(from)).map(c => Some(c))
    else if (direction == backward) trailerBefore(from).map(c => Some(c))
    else None
  // the rule runs as far as the tabs (and what trails them) do, from the right in a right-to-left language
  private val rule = new Container {
    size.width := math.min(width, scroll.content.size.width() + trailRoom)
    position.left := (if (Direction.rtl()) width - size.width() else 0.0)
    size.height @= 1.0
    position.top @= barLook.height - 1.0
    backgroundColor := Theme.border()
  }

  // a short line between the last tab and what trails it, so the "+" is not read as part of the last tab; gone beside a
  // last tab that is shown, lit or under the pointer, whose edge it would double. Only drawn: no stop for the focus,
  // nothing to a screen reader
  private val divider = new Container {
    size.width @= 1.0
    size.height @= barLook.height * 0.6
    position.top @= barLook.height * 0.2
    position.left := (if (Direction.rtl()) scroll.position.left() - barLook.divider / 2.0 - 0.5
      else scroll.size.width() + barLook.divider / 2.0 - 0.5)
    backgroundColor := Theme.border()
    visible := trails &&
      !tabs().lastOption.exists(t => current() == t.key || t.lit() || t.pointerOver())
  }

  /** Whether the tabs are wider than the strip shows, so that it scrolls. */
  val overflowing: Val[Boolean] = Val(scroll.content.size.width() > scroll.size.width() + 0.5)

  size.width := width
  size.height @= barLook.height
  children ++= List(rule, scroll, divider)
  semantics @= Semantics("tablist")
  // arriving from elsewhere, the focus lands on the tab being shown rather than the nearest one: a tab can show itself
  // on focus, so the nearest one would be another page
  private def entry(key: String): Unit = apply(key).foreach(entryFocus)
  // the tab shown brought wholly into view, its label and close button with a little room either side (the scroll's
  // `revealMargin`), where there are more than fit: as it is shown, opened, moved, renamed (the strip changing width)
  // or the bar narrows. Once it is laid out, on a turn of its own, once however many of these come together. The
  // scroll ends where what trails the tabs begins, so the tab is never under the "+" or the app's own
  private var revealing = false
  private def revealShown(): Unit = if (!revealing) {
    revealing = true
    Platform.later(() => {
      revealing = false
      if (!takenApart && scroll.content.size.width() > scroll.size.width())
        apply(current()).filter(_.parent().nonEmpty).foreach(t => scroll.reveal(t))
    })
  }
  current.attach { k =>
    entry(k)
    revealShown()
  }
  tabs.attach { _ =>
    entry(current())
    revealShown()
  }
  scroll.content.size.width.attach(_ => revealShown())
  scroll.size.width.attach(_ => revealShown())
  addMenu.attach(_ => placeAdd())
  placeAdd()
  listing.attach(_ => placeList())
  placeList()
  trailing.attach(placeTrailing)
  overflowing.attach(_ => placeFades())
  placeFades()
  onDispose(() => {
    plus.foreach(_.dispose())
    lister.foreach(_.dispose())
    // (only where they were made: asking for them here would make them, bound to the theme, and never place them)
    if (fadesMade) {
      fades._1.dispose()
      fades._2.dispose()
    }
  })

  // the "+" put on the bar while there is a menu for it, and taken off without one
  private def placeAdd(): Unit = addMenu() match {
    case Some(_) =>
      val p = plus.getOrElse {
        val made = new TabAdd(addLabel, () => addMenu().map(f => f()).getOrElse(Nil)) {
          // back to the last tab, and on to the "▾" or the app's own
          override def focusExit(direction: Key): Option[Option[Component]] =
            trailerExit(this, direction).orElse(super.focusExit(direction))
        }
        made.position.left := (if (Direction.rtl()) scroll.position.left() - barLook.divider - barLook.addWidth
          else scroll.size.width() + barLook.divider)
        plus = Some(made)
        made
      }
      // (just after the divider, so the Tab key reaches it before the "▾" and the app's own)
      if (!children().exists(_ eq p)) placeAfter(divider, p)
    case None => plus.foreach(p => if (children().exists(_ eq p)) children -= p)
  }

  // the "▾" put on the bar while it lists the tabs (`overflowList`), after the "+", and taken off as it stops
  private def placeList(): Unit = if (listing()) {
    val l = lister.getOrElse {
      val made = new TabListButton(listLabel, () => listItems()) {
        // back to the "+" or the last tab, and on to the app's own
        override def focusExit(direction: Key): Option[Option[Component]] =
          trailerExit(this, direction).orElse(super.focusExit(direction))
      }
      made.position.left := (if (Direction.rtl()) scroll.position.left() - barLook.divider - addRoom - barLook.addWidth
        else scroll.size.width() + barLook.divider + addRoom)
      lister = Some(made)
      made
    }
    // (just after the "+", or the divider, so the Tab key reaches it before the app's own)
    if (!children().exists(_ eq l)) placeAfter(plus.filter(p => children().exists(_ eq p)).getOrElse(divider), l)
  }
  else lister.foreach { l =>
    // (the focus on it handed back to the tab shown, rather than lost with it)
    if (l.focused()) apply(current()).foreach(_.focus())
    if (children().exists(_ eq l)) children -= l
  }

  // `c` put among the children just after `after`
  private def placeAfter(after: Component, c: Component): Unit = {
    val now = children()
    children @= now.patch(now.indexWhere(_ eq after) + 1, Vector(c), 0)
  }

  // the app's own controls after the "+" and the "▾", each where those before it end, centred down the bar
  private var placedTrailing: List[Component] = Nil
  private def placeTrailing(now: List[Component]): Unit = {
    placedTrailing.filterNot(c => now.exists(_ eq c)).foreach(c => children -= c)
    now.zipWithIndex.foreach { case (c, i) =>
      def before: Double = addRoom + listRoom + now.take(i).map(_.size.width()).sum
      c.position.left := (if (Direction.rtl()) scroll.position.left() - barLook.divider - before - c.size.width()
        else scroll.size.width() + barLook.divider + before)
      c.position.top := (barLook.height - c.size.height()) / 2.0
      if (!children().exists(_ eq c)) children += c
    }
    placedTrailing = now
  }

  // a fade over each end of the strip with more beyond it, from the bar's own fill to clear, as long as `fadeLength`
  // (never more than half the strip: `ScrollContainer.ends`), following the scroll. It stops short of the tabs' foot,
  // so the underline of a tab under it, and the rule, are never faded; only drawn: the pointer goes through it to the
  // tab, nothing to a screen reader. On the bar only while the tabs overflow, where the platform draws a gradient
  private def fadeEnds: (Double, Double) = ScrollContainer.ends(fadeLength, scroll.offset(),
    math.max(0.0, scroll.content.size.width() - scroll.size.width()), scroll.size.width())
  private def fadeColour: Color = {
    val own = backgroundColor()
    if (own.alphaInt > 0) own else Theme.background()
  }
  private def fadeOf(atStart: Boolean): Container = new Container {
    private def reach: Double = if (atStart) fadeEnds._1 else fadeEnds._2
    // the side as seen: the start is the right in a right-to-left language
    private def onLeft: Boolean = atStart != Direction.rtl()
    size.width := reach
    size.height @= math.max(0.0, barLook.height - 3.0)
    position.left := (if (onLeft) scroll.position.left() else scroll.position.left() + scroll.size.width() - reach)
    gradient := {
      val c = fadeColour
      Some(if (onLeft) Gradient(90.0, c, c.withAlpha(0.0)) else Gradient(90.0, c.withAlpha(0.0), c))
    }
    visible := reach > 0.0
    Gestures.passThrough(node)
  }
  /** The fades over the strip's ends, the start's and the end's (`overflowing`): for the specs. */
  private[kit] lazy val fades: (Container, Container) = {
    fadesMade = true
    (fadeOf(atStart = true), fadeOf(atStart = false))
  }
  private def placeFades(): Unit = if (ColorTrack.gradients && (overflowing() || fadesMade)) {
    // (made only once the tabs first overflow: a bar whose tabs fit never makes them)
    val (a, b) = fades
    if (overflowing()) List(a, b).foreach(f => if (!children().exists(_ eq f)) children += f)
    else List(a, b).foreach(f => if (children().exists(_ eq f)) children -= f)
  }

  // whether `tab` shows whole in the strip as it is scrolled now
  private[kit] def inView(tab: TabItem): Boolean = {
    val along = scroll.size.width()
    val at = scroll.offset()
    val start = if (Direction.rtl()) scroll.content.size.width() - along - at else at
    val left = tab.position.left()
    left >= start - 0.5 && left + tab.size.width() <= start + along + 0.5
  }

  /** The "▾"'s list: every tab in the strip's order (`listEntry`), the one shown its active entry, those in view set
    * apart by a rule from those out of it either side; choosing one shows it, scrolled into view. */
  def listItems(): List[MenuItem] = {
    val all = tabs()
    val seen = all.map(inView)
    all.zip(seen).zipWithIndex.flatMap { case ((t, shownNow), i) =>
      val own = listEntry()(t)
      val entry = own.copy(action = () => {
        pick(t.key)
        own.action()
      }, active = t.key == current(), key = Some(t.key))
      if (i > 0 && seen(i - 1) != shownNow) List(MenuItem.separator, entry) else List(entry)
    }
  }

  /** The tab for `key` shown and scrolled into view, as a click on it does: what choosing it in the list does. */
  def pick(key: String): Unit = if (apply(key).nonEmpty) {
    current @= key
    revealShown()
  }

  /** The "▾"'s list, dropped from it, while it is there. */
  def openList(): Unit = listButton.foreach(_.open())

  /** The "▾", while it lists the tabs (`overflowList`). */
  def listButton: Option[TabListButton] = lister.filter(l => children().exists(_ eq l))

  /** A tab `label` for `key`, added at `at` among the tabs (at the end, where it is past the last or not given), or in
    * place of the one it replaces (moved to `at` where it is given). Neither the tab shown nor the focus moves: a tab
    * the focus was on that is replaced hands it to the new one. `lead` goes before the label (`TabLead`). */
  def add(key: String, label: String, closable: Boolean = false, at: Int = -1, lead: TabLead = TabLead.None): TabItem = {
    val tab = new TabItem(key, label, current, closable, k => closing @= k, showOnFocus, lead,
      k => tabMenu()(k), lighting)
    tab.bar = Some(this)
    // (a press given straight to it: through the focus layer, a command runs where `keysFor` finds it)
    tab.event.key.down.attach(k => keysOn(tab, k).foreach(f => f()))
    val replaced = apply(key)
    val was = tabs().indexWhere(_.key == key)
    val rest = tabs().filterNot(_.key == key)
    val place = if (at >= 0) math.min(at, rest.length) else if (was >= 0) was else rest.length
    tabs @= rest.patch(place, List(tab), 0)
    replaced.foreach(_.dispose())
    tab
  }

  /** This bar's keys (`TabBar.keys`), on its tabs, to rebind, unbind or add to here alone. */
  val keys: Keys[TabBar.KeyCtx] = TabBar.keys.derive()
  // what the keys do with `e` on `tab`
  private[kit] def keysOn(tab: TabItem, e: KeyEvent): Option[() => Unit] = keys.find(e, new TabBar.KeyCtx(this, tab, e))
  private[kit] def keysListedOn(tab: TabItem): List[everyui.keymap.Command] =
    keys.listed(new TabBar.KeyCtx(this, tab, KeyEvent(Key.Other, "")))

  // the first or the last tab focused
  private[kit] def toEnd(last: Boolean): Option[() => Unit] =
    (if (last) tabs().lastOption else tabs().headOption).map(t => () => t.focus())
  // the tab moved `by` along the bar, the focus with it, where it can go (and the key kept where it cannot)
  private[kit] def moveAlong(tab: TabItem, by: Int): Option[() => Unit] = {
    val i = tabs().indexWhere(_ eq tab)
    if (i < 0) None else Some(() => {
      val to = i + by
      if (to >= 0 && to < tabs().length) {
        move(tab.key, to)
        apply(tab.key).foreach(_.focus())
      }
    })
  }

  /** A tab added just after the tab for `after` (a diff opened beside the file it compares), else at the end. */
  def addAfter(after: String, key: String, label: String, closable: Boolean = false,
               lead: TabLead = TabLead.None): TabItem = {
    val i = tabs().filterNot(_.key == key).indexWhere(_.key == after)
    add(key, label, closable, if (i < 0) -1 else i + 1, lead)
  }

  /** The tab for `key` taken off the strip. Where it was the one shown, the one shown before it is shown again, as a
    * browser does; with none of those left (a bar laid out afresh), the tab now in its place, else the one before it.
    * The focus on it goes the same way. */
  def remove(key: String): Unit = {
    val gone = apply(key)
    val was = tabs().indexWhere(_.key == key)
    tabs @= tabs().filterNot(_.key == key)
    history = history.filterNot(_ == key)
    if (current() == key && tabs().nonEmpty) current @= history.find(k => apply(k).nonEmpty)
      .getOrElse(tabs()(math.min(math.max(0, was), tabs().length - 1)).key)
    gone.foreach(_.dispose())
  }

  /** The tab for `key` moved to `at` among the others (to the end, where it is past the last or not given), the same
    * tab, so what is shown and the order they were shown in stay as they were. */
  def move(key: String, at: Int = -1): Unit = apply(key).foreach { tab =>
    val rest = tabs().filterNot(_.key == key)
    tabs @= rest.patch(if (at >= 0) math.min(at, rest.length) else rest.length, List(tab), 0)
  }

  /** The keys of the tabs open, the one shown first and then the rest in the order they were last shown; a tab not
    * shown since the bar was made comes after, in its place along the strip. */
  def recent: List[String] = {
    val seen = history.filter(k => apply(k).nonEmpty)
    seen ++ tabs().map(_.key).filterNot(seen.contains)
  }

  /** The tab for `key`. */
  def apply(key: String): Option[TabItem] = tabs().find(_.key == key)

  /** The tab for `key`'s menu, dropped from it, where it has one. */
  def openMenu(key: String): Unit = apply(key).foreach(_.openMenu())

  /** The "+"'s menu, dropped from it, where it has one. */
  def openAddMenu(): Unit = plus.filter(p => children().exists(_ eq p)).foreach(_.open())

  /** The "+", while there is a menu for it. */
  def addButton: Option[TabAdd] = plus.filter(p => children().exists(_ eq p))
}

object TabBar {
  /** What a tab bar's key commands act on: the bar, the tab the keys are on, and the press. */
  final class KeyCtx(val bar: TabBar, val tab: TabItem, val event: KeyEvent)

  private def command(id: String, word: String, chords: String*)(run: KeyCtx => Option[() => Unit]): KeyCommand[KeyCtx] =
    new KeyCommand[KeyCtx](id, () => Words(word), chords.toList.map(Chord.parse), run)

  /** Every tab bar's keys (`everyui.seam.Keys`), on its tabs: Home and End go to the first and the last tab
    * ("tabs.first", "tabs.last"), Alt+Shift with the arrow the words run towards moves the tab along the bar
    * ("tabs.moveOn") and with the other back ("tabs.moveBack"), the menu key or Shift+F10 opens a tab's menu
    * ("tabs.menu"), and Delete closes a closable tab ("tabs.close"). */
  val keys: Keys[KeyCtx] = Keys[KeyCtx](
    command("tabs.first", "keys.first", "Home", "Shift+Home")(_.bar.toEnd(last = false)),
    command("tabs.last", "keys.last", "End", "Shift+End")(_.bar.toEnd(last = true)),
    command("tabs.moveOn", "keys.moveOn", "Alt+Shift+Onward")(c => c.bar.moveAlong(c.tab, 1)),
    command("tabs.moveBack", "keys.moveBack", "Alt+Shift+Backward")(c => c.bar.moveAlong(c.tab, -1)),
    command("tabs.menu", "keys.menu", "ContextMenu", "Shift+F10")(c => Some(() => c.tab.openMenu())),
    command("tabs.close", "close", "Delete")(c => if (c.tab.closes) Some(() => c.tab.closeIt()) else None))

  val height: Double = 44.0
  /** The room the divider before what trails the tabs takes, a line and a little space either side. */
  val divider: Double = 9.0

  object defaults {
    /** The sizes every tab bar and its tabs are drawn at (`TabBarLook`): EveryUI's own under the app's tokens,
      * followed as they change, until the app gives its own. */
    val look: Policy[TabBarLook] = new Policy(TabBarLook.fromTokens)
  }

  /** What the "+" is called unless the app says (`addLabel`). */
  def addWord: String = {
    val said = Words("tabs.add")
    if (said == "tabs.add") "New…" else said
  }

  /** What the "▾" is called unless the app says (`listLabel`). */
  def listWord: String = {
    val said = Words("tabs.list")
    if (said == "tabs.list") "Show all tabs" else said
  }

  /** How long the fade over each end of a strip with more beyond it is, before `Theme.density`. */
  val fade: Double = 24.0

  /** EveryUI's own entry for `tab` in its bar's list (`TabBar.listEntry`): its label; its lead's icon, or the face of
    * the person leading it (their picture, else their letter on their colour); and its marker as a note, the tab's
    * `markNote` or a dot. */
  def entryOf(tab: TabItem): MenuItem = {
    val note = if (tab.marker().isEmpty && tab.markNote().isEmpty) "" else tab.markNote().getOrElse("●")
    tab.lead() match {
      case TabLead.Icon(i) => MenuItem(tab.label(), icon = i, note = note)
      case TabLead.Person(p) =>
        val letter = MenuPicture.letter(p.initial, p.colour)
        MenuItem(tab.label(), note = note,
          picture = Some(p.avatar.map(url => MenuPicture.image(url, Some(letter))).getOrElse(letter)))
      case _ => MenuItem(tab.label(), note = note)
    }
  }

  /** A bar of fixed tabs, each a key and its label. */
  def apply(tabs: List[(String, String)], current: Var[String], width: => Double): TabBar = {
    val bar = new TabBar(current, width)
    tabs.foreach { case (key, label) => bar.add(key, label) }
    bar
  }
}

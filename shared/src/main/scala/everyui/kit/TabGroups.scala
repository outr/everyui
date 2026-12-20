package everyui.kit

import everyui.async.Task
import everyui.component.*
import everyui.event.{Key, PointerEvent}
import everyui.focus.Focus
import everyui.i18n.{Direction, Words}
import everyui.keymap.{Chord, Command, Keymap}
import everyui.menu.MenuItem
import everyui.render.Platform
import everyui.split.SplitPane
import everyui.theme.Theme
import everyui.util.Clock
import everyui.{Color, Shadow, ui}
import reactify.*

import scala.concurrent.duration.{DurationInt, FiniteDuration}

/** Tabs in groups, as an editor splits its files: one group or more, each a `TabBar` over what its tab being shown
  * shows, lying in splits whose handles drag (`SplitPane`), across and down. `content` makes what a tab shows the first
  * time it is shown; it is kept while the tab is open, in whichever group it moves to, and disposed of once it closes.
  * `id` names a tab, as the bars and a saved `layout` know it, and `label` and `lead` say how it looks.
  *
  * A tab's menu (the secondary button, the menu key, Shift+F10, OK held) has Close, Close Others, Close All and Close
  * Tabs to the Left and to the Right (the sides as seen, those before it in the reading order and those after); Open
  * Right and Open Down, which open it in a new group after the group (by the reading direction) or below it; Move
  * Right, Left, Down and Up, to the group that way, or into a new one split off that way where there is none (not a
  * group's only tab, which would only make its group again, unless `keepEmptyGroups` keeps the group it leaves); and
  * Unsplit, which puts the group's tabs into the group beside it; then the app's own (`tabMenu`). A tab dragged onto
  * another group goes in among its tabs, and onto a group's edge (lit as it is over it) splits the group there. A key shows in one group at a time, moved rather than
  * opened again, unless `allowsTwice` says it may show in two (a file in both halves of a split), each with its own
  * content. A group left empty closes; the last one stays. With `keepEmptyGroups` it stays instead, an empty pane (one
  * group over another kept as the person laid them out) saying so, with a button closing it (`closeGroup`).
  *
  * `focusedGroup` is the group the focus is in, or was last; `open(k)` opens a tab there, or shows it where it is
  * open already, and `openIn(g, k)` in `g`. With an `addMenu` each group has a "+" after its last tab dropping the menu
  * it makes for that group, where the app opens its new tabs. A group whose tabs do not fit has a "▾" at its strip's
  * end listing them all, to show one (`overflowList`, `listEntry`). `commands(keymap)` puts the actions on the keyboard.
  * `tabLayout` is how it all lies, to keep (`layoutChanged`) and `restore`.
  *
  * `maximize(g)` shows one group alone, taking the whole area (VS Code's Maximize Group, IntelliJ's Hide Other
  * Splits): the others, and the handles between them, are hidden, not closed, every tab, the tab each shows, its
  * content and every split's ratio kept, and `unmaximize()` lays them out again as they were; `maximized` says which.
  * Whatever would land where the person cannot see it lays them out again first: opening a tab in a hidden group (or
  * one open there already), a split, a move to another group, an unsplit, a drag onto a group's edge, a `restore`, and
  * the maximized group's last tab closing. A tab opened into the maximized group itself, and one reordered among its
  * tabs, leave it maximized. `tabLayout` is the whole layout either way, so neither changes it or tells
  * `layoutChanged`.
  *
  * A tab closes only once `canClose` lets it (the app asking whether to save it), whichever way it is closed; Close
  * Others, Close All and the closes to a side ask one tab at a time, in order, and stop at the first that stays.
  * `tab(k)` finds a key's tabs (to change their `label` or `lead` as what they show is renamed, `lead` answering the
  * same for a tab made later), and `dirty(k, on)` marks them with a dot. The keys `sharesGroupContent` says share one
  * view per group show `groupContent`'s for their group, told which of them it shows (`GroupContent.show`), rather
  * than a content each: one editor for a group's files, while a terminal keeps its own.
  *
  * A tab not shown is taken off the screen, its content alive, unless `keepsMounted` says it keeps its place: then it
  * stays where it is, hidden, and is shown again as it is chosen. A page of the web (`WebView`, a frame), a video or a
  * canvas wants that, since one taken off and put back loads or starts again, losing where it was scrolled to, what
  * was typed and who signed in. Each kept costs what it holds while it is not shown.
  *
  * What is out of sight lets its pictures go (`ImageView.showing`) until it shows again. With `evictAfter`, a content
  * out of sight that long is let go whole and made again through `content` as its tab is next shown: the app keeps
  * what it needs to make it again (a file, a scroll position) in its own state.
  *
  * {{{
  *   val editor = new TabGroups[File](_.name, f => new TerminalView(f), _.path, allowsTwice = _ => true,
  *     sharesGroupContent = _.isText, groupContent = _ => new EditorView)
  *   editor.canClose @= (f => if (!editor.isDirty(f)) Task.pure(true) else Dialogs.saveChanges("Save " + f.name + "?", "")
  *     .map(c => c != SaveChoice.Cancel))
  *   editor.open(readme)
  *   editor.tabMenu @= (f => List(MenuItem("Reveal in tree", () => tree.reveal(f))))
  *   editor.addMenu @= Some(g => List(MenuItem("New file", () => editor.openIn(g, File.untitled()))))   // each group's "+"
  *   editor.commands(Keymap.global)
  * }}} */
class TabGroups[K](val label: K => String, val content: K => Component, val id: K => String,
                   val lead: K => TabLead = (_: K) => TabLead.None,
                   val allowsTwice: K => Boolean = (_: K) => false,
                   val sharesGroupContent: K => Boolean = (_: K) => false,
                   val groupContent: TabGroup[K] => GroupContent[K] = (_: TabGroup[K]) => GroupContent.empty[K],
                   val keepsMounted: K => Boolean = (_: K) => false)
  extends Container {
  /** Whether `k` may close: asked before its last tab closes, by the ×, the menu, the keys and `closeAllTabs`, and
    * answered by the app as it likes (asking whether to save it); a tab it answers false for stays. Always, by default. */
  val canClose: Var[K => Task[Boolean]] = own(Var((_: K) => Task.pure(true)))
  /** The keys marked as holding unsaved work (`dirty`). */
  val dirtyKeys: Var[Set[K]] = own(Var(Set.empty[K]))
  /** The app's own entries on a tab's menu, after the groups' own. */
  val tabMenu: Var[K => List[MenuItem]] = own(Var((_: K) => Nil))
  /** A "+" after each group's last tab that drops this menu, made for the group whose "+" was pressed (where the app
    * opens its new tabs: `openIn`), as a browser's new-tab button: none (no button) by default. */
  val addMenu: Var[Option[TabGroup[K] => List[MenuItem]]] = own(Var(None))
  /** What each group's "+" is called: its tooltip and its name to a screen reader. */
  val addLabel: Var[String] = own(Var(TabBar.addWord))
  /** What each group's "▾" is called (`TabBar.listLabel`): its tooltip and its name to a screen reader. */
  val listLabel: Var[String] = own(Var(TabBar.listWord))
  /** The app's own controls after each group's "+" (`TabBar.trailing`: a pin, a split), made for that group: each
    * group has its own, set apart from its last tab by the divider before them all. None by default. */
  val trailing: Var[TabGroup[K] => List[Component]] = own(Var((_: TabGroup[K]) => Nil))
  /** When each group has a "▾" at its strip's end listing every tab of the group, to show one (`TabBar.overflowList`):
    * while its tabs are wider than the group, by default. */
  val overflowList: Var[TabOverflow] = own(Var(TabOverflow.WhileOverflowing))
  /** Each tab's entry in its group's list, given EveryUI's own for it (`TabBar.entryOf`: its lead, its label, a dot
    * where it is `dirty`) to keep, add to (a `detail`, a `note` of the app's) or replace: EveryUI's own as it is, by
    * default. Choosing it shows the tab in its group, and then does the entry's own action, if any. */
  val listEntry: Var[(K, MenuItem) => MenuItem] = own(Var((_: K, m: MenuItem) => m))
  /** What fills the area under each group's tabs, where its tab shows its content: the theme's background by default
    * (None). An app showing a picture behind its screens (a `Backdrop`) sets `Some(Color.Clear)`, or a tint, and the
    * picture shows through every group, present and future; the strip of tabs stays on the theme's background
    * unless `barBackground` gives it its own. */
  val contentBackground: Var[Option[Color]] = own(Var(None))
  /** What fills each group's strip of tabs: the theme's background by default (None), or a colour given for every
    * group, present and future, one with some alpha letting a picture behind the screen show through it as
    * `contentBackground` does under the tabs. The tab shown keeps its own fill and mark over it. */
  val barBackground: Var[Option[Color]] = own(Var(None))
  /** Whether a group whose last tab closes, or moves away, stays as an empty pane, which only `closeGroup` (its button)
    * closes, and an empty group in a layout `restore`d is kept: off by default, a group left empty closing. Turned off,
    * groups empty already stay until they are closed or given a tab. */
  val keepEmptyGroups: Var[Boolean] = own(Var(false))
  /** Whether the groups show their strips of tabs: on by default. Off, as a phone shows one view at a time (the app
    * listing the open ones its own way, a drawer), no group draws its strip and what each shows fills the whole group;
    * its tabs, their order, the one shown, the groups and their splits stay as they are, `open`, `close` and the rest
    * work as ever, and nothing is dragged and no "+" drops its menu. A tab focused as it goes off gives the focus to what
    * it shows. */
  val barShown: Var[Boolean] = own(Var(true))
  /** The groups, first to last. */
  val groups: Var[List[TabGroup[K]]] = own(Var(Nil))
  /** Heard with the layout each time it changes: a tab opened, closed, moved or shown, a split made or undone, a
    * handle dragged. */
  val layoutChanged: Channel[TabLayout] = Channel[TabLayout]
  /** How long a tab's content may be out of sight before it is let go: disposed of, and made again through `content`
    * as its tab is next shown, so the app makes it from its own state. Out of sight is a tab not shown in its group, a
    * group hidden by another maximized (`maximize`), or all of them set aside (`setAside`, a `TabsAside` holding its
    * contents to that time too, its layout kept). Never the tab shown, one that keeps its place (`keepsMounted`), one
    * marked `dirty` or one `evictable` keeps; a group's shared view (`groupContent`) goes once every tab sharing it may
    * go and none has shown for that long, and is told the tab it shows (`GroupContent.show`) as it is made again.
    * Letting go changes no layout: `layoutChanged` hears nothing of it. Five minutes by default (`TabGroups.evictDefault`),
    * as memory is saved in EveryUI for every app; an app whose tab content holds what it cannot make again marks it
    * `dirty`, keeps it with `evictable`, or sets this to None, which lets nothing go and times nothing. */
  val evictAfter: Var[Option[FiniteDuration]] = own(Var[Option[FiniteDuration]](Some(TabGroups.evictDefault)))
  /** Which tabs' contents `evictAfter` may let go: every one, by default. */
  val evictable: Var[K => Boolean] = own(Var((_: K) => true))
  // the sets of groups put aside and not yet put back or disposed of, whose contents `evictAfter` times as well; when
  // the timer waiting for the next to fall due fires (Long.MaxValue: none waits); and whether they are being let go
  private var asides: List[TabsAside[K]] = Nil
  private var due: Long = Long.MaxValue
  private var sweeping = false
  // what a wait does as it falls due, held through this cell alone and emptied as this is taken apart: a wait cannot
  // be called off, and one still pending would keep every group and its contents alive until it fell due
  private val wake: Array[Option[Long => Unit]] = Array(Some((at: Long) => {
    if (due == at) due = Long.MaxValue
    sweep()
  }))

  private var tree: TabTree[K] = TabTree.Leaf(new TabGroup[K](this))
  /** The group the focus is in, or was in last. */
  val focusedGroup: Var[TabGroup[K]] = own(Var(TabTrees.groups(tree).head))
  private val alone: Var[Option[TabGroup[K]]] = own(Var(None))
  /** The group shown alone, taking the whole area, the others hidden (`maximize`); None while every group shows. */
  val maximized: Val[Option[TabGroup[K]]] = own(Val(alone()))
  private var root: Component = TabTrees.groups(tree).head
  private var quiet = false

  // what lights where a dragged tab would land
  private val zone: Container = new Container {
    backgroundColor := Theme.accent().withAlpha(0.22)
    borderColor := Theme.accent()
    borderWidth @= 2.0
    visible @= false
  }
  private val catcher: Container = new Container {
    size.width := window.root.size.width()
    size.height := window.root.size.height()
  }

  groups @= TabTrees.groups(tree)
  place()
  evictAfter.attach(_ => sweep())
  evictable.attach(_ => hid())
  dirtyKeys.attach(_ => hid())
  follow(Focus.focused, (f: Option[Component]) => f.foreach { c =>
    groups().find(g => Focus.within(c, g)).foreach(g => if (!(focusedGroup() eq g)) focusedGroup @= g)
  })
  // the strips gone, a drag under way stops and a tab focused gives the focus to what it shows
  barShown.attach(on => if (!on) {
    if (pressed.nonEmpty) {
      window.root.children -= catcher
      cancelDrag()
    }
    groups().find(g => Focus.focused().exists(c => Focus.within(c, g.bar))).foreach(_.focusTab())
  })

  // ---- tabs ----

  /** `k` opened in the focused group and shown, the focus on its tab (with `focus`); or, where it shows already in
    * another group and may not show twice, shown there. */
  def open(k: K, focus: Boolean = true): Unit = openIn(focusedGroup(), k, focus)

  /** `k` opened in `g` and shown, as `open` opens it in the focused group: what a group's "+" menu (`addMenu`) does.
    * Where that is a group hidden by `maximize`, the groups are laid out again first. */
  def openIn(g: TabGroup[K], k: K, focus: Boolean = true): Unit = {
    val target = if (g.has(k) || allowsTwice(k)) g else groups().find(_.has(k)).getOrElse(g)
    if (!alone().forall(_ eq target)) unmaximize()
    target.add(k)
    target.select(k)
    if (focus) target.focusTab()
    focusedGroup @= target
  }

  /** `k` closed in `g`, once `canClose` says it may be (asked where this is its last tab open), its content disposed
    * of; a group left empty closes, unless it is the last or `keepEmptyGroups` keeps it. Asked again while the answer
    * is awaited, it does nothing. */
  def close(g: TabGroup[K], k: K): Unit = closeInTurn(g, List(k), _ => ())

  /** Every other tab of `g` closed, one at a time, in order, each asked of `canClose` in turn: the first it will not let
    * close stays, with those after it, and those before it are closed. */
  def closeOthers(g: TabGroup[K], k: K): Unit = closeInTurn(g, g.keys().toList.filterNot(_ == k), _ => ())

  /** Every tab of `g` before `k` in the reading order, first to last, closed as `closeOthers` closes them, `k` and those
    * after it staying: the tabs to the left, or to the right where the reading runs right to left, as the menu says. */
  def closeBefore(g: TabGroup[K], k: K): Unit =
    if (g.has(k)) closeInTurn(g, g.keys().toList.takeWhile(_ != k), _ => ())

  /** Every tab of `g` after `k` in the reading order, first to last, closed as `closeOthers` closes them, `k` and those
    * before it staying: the tabs to the right, or to the left where the reading runs right to left. */
  def closeAfter(g: TabGroup[K], k: K): Unit =
    if (g.has(k)) closeInTurn(g, g.keys().toList.dropWhile(_ != k).drop(1), _ => ())

  /** Every tab of `g` closed, as `closeOthers` closes them, and `g` with them where none stays. */
  def closeAll(g: TabGroup[K]): Unit = closeInTurn(g, g.keys().toList, _ => ())

  /** `g` closed, its tabs first as `closeAll` closes them, and then the group where every one has, unless it is the
    * last: what an empty group's button does where `keepEmptyGroups` keeps it. */
  def closeGroup(g: TabGroup[K]): Unit = closeInTurn(g, g.keys().toList, all =>
    if (all && g.keys().isEmpty && groups().exists(_ eq g)) removeGroup(g, Focus.focused().exists(c => Focus.within(c, g))))

  /** Every tab of every group closed, group by group, as `closeAll` closes them: true once all have, false at the first
    * that stays. What an app asks before it lets its window go: disposing of this asks nothing, as it cannot wait. */
  def closeAllTabs(): Task[Boolean] = Task.async[Boolean] { done =>
    def next(rest: List[TabGroup[K]]): Unit = rest match {
      case Nil => done(true)
      case g :: more => closeInTurn(g, g.keys().toList, all => if (all) next(more) else done(false))
    }
    next(groups())
  }

  /** The tabs `ks` of `g` closed one after another, each once `canClose` lets it, stopping at the first it does not:
    * `done` hears whether all closed. One whose answer is still awaited stops it, and `done` is not told. */
  private def closeInTurn(g: TabGroup[K], ks: List[K], done: Boolean => Unit): Unit = ks match {
    case Nil => done(true)
    case k :: rest =>
      if (!g.has(k)) closeInTurn(g, rest, done)
      else if (!asking.exists(a => (a._1 eq g) && a._2 == k)) {
        val last = groups().forall(o => (o eq g) || !o.has(k))
        val answer = if (last) canClose()(k) else Task.pure(true)
        asking = (g, k) :: asking
        answer.map { ok =>
          asking = asking.filterNot(a => (a._1 eq g) && a._2 == k)
          if (ok) {
            discard(g, k)
            closeInTurn(g, rest, done)
          }
          else done(false)
        }.start()
      }
  }

  /** The tabs whose closing waits on `canClose`, by group. */
  private var asking: List[(TabGroup[K], K)] = Nil

  /** `k` taken out of `g` for good, its content disposed of; a group left empty closes, unless it is the last. */
  private def discard(g: TabGroup[K], k: K): Unit = if (g.has(k)) {
    val had = Focus.focused().exists(c => Focus.within(c, g))
    g.take(k).foreach(_.dispose())
    if (g.keys().isEmpty && !g.keeps) removeGroup(g, had) else if (had) g.focusTab()
  }

  /** The tab of `k` in each group it shows in, first to last: one, unless it may show twice. */
  def tab(k: K): List[TabItem] = groups().flatMap(g => if (g.has(k)) g.bar(id(k)).toList else Nil)

  /** `k` marked as holding unsaved work, or not: a dot after its label on every tab of it, and on any opened after. */
  def dirty(k: K, on: Boolean): Unit = {
    dirtyKeys @= (if (on) dirtyKeys() + k else dirtyKeys() - k)
    // (the dot it had let go: bound to the theme's colour, one dropped stayed held by it)
    tab(k).foreach { t =>
      val was = t.marker()
      t.marker @= (if (on) Some(TabGroups.dirtyDot()) else None)
      was.foreach(_.dispose())
    }
  }

  /** Whether `k` is marked as holding unsaved work (`dirty`). */
  def isDirty(k: K): Boolean = dirtyKeys().contains(k)

  /** `k` opened in a new group after `g` (`vertical`: below it): a second view of it where it may show twice, else
    * moved there. Nothing happens to a group's only tab that may not show twice, unless `keepEmptyGroups` keeps the
    * group it leaves. A group maximized, every group shows again first. */
  def split(g: TabGroup[K], k: K, vertical: Boolean, after: Boolean = true): Unit =
    if (g.has(k) && (allowsTwice(k) || canLeave(g))) {
      val made = splitOff(g, vertical, after)
      if (allowsTwice(k)) made.add(k) else made.add(k, content = g.take(k))
      made.select(k)
      made.focusTab()
    }

  def openRight(g: TabGroup[K], k: K): Unit = split(g, k, vertical = false)
  def openDown(g: TabGroup[K], k: K): Unit = split(g, k, vertical = true)

  /** `k` moved from `g` into `to` (at `at` among its tabs), with its content, and shown there. Into another group
    * while one is maximized, the groups are laid out again first; among `g`'s own tabs, they stay as they are. */
  def move(g: TabGroup[K], k: K, to: TabGroup[K], at: Int = -1): Unit = if (g.has(k)) {
    if (to eq g) {
      g.reorder(k, at)
      g.select(k)
    }
    else {
      unmaximize()
      val had = Focus.focused().exists(c => Focus.within(c, g))
      if (to.has(k)) g.take(k).foreach(_.dispose()) else to.add(k, at, g.take(k))
      to.select(k)
      to.focusTab()
      if (g.keys().isEmpty && !g.keeps) removeGroup(g, had = false)
      else if (had && !Focus.focused().exists(c => Focus.within(c, to))) g.focusTab()
    }
  }

  /** `k` moved from `g` to the group that way (`vertical`: below, else after it in the reading direction; before it
    * where not `after`), or, where there is none, into a new group split off `g` that way, as IntelliJ's Split and Move
    * Right does. A group's only tab with nowhere that way stays, its group only giving its place to the new one, unless
    * `keepEmptyGroups` keeps the group, empty. */
  def moveBeside(g: TabGroup[K], k: K, vertical: Boolean, after: Boolean): Unit = if (canMoveBeside(g, k, vertical, after)) {
    TabTrees.neighbour(tree, g, vertical, after) match {
      case Some(n) => move(g, k, n)
      case None => move(g, k, splitOff(g, vertical, after))
    }
  }

  /** Whether `moveBeside` would move `k`: there is a group that way, or `g` has another tab to keep. */
  def canMoveBeside(g: TabGroup[K], k: K, vertical: Boolean, after: Boolean): Boolean =
    g.has(k) && (canLeave(g) || TabTrees.neighbour(tree, g, vertical, after).nonEmpty)

  // whether a tab may leave `g` for a group split off: it has another, or it stays empty once it has none
  private def canLeave(g: TabGroup[K]): Boolean = g.keys().size > 1 || keepEmptyGroups()

  /** `g`'s tabs put into the group beside it, and `g` gone. A group maximized, every group shows again
    * first. */
  def unsplit(g: TabGroup[K]): Unit = TabTrees.sibling(tree, g).foreach { to =>
    unmaximize()
    val was = g.keyOf(g.shown())
    g.keys().foreach(k => if (to.has(k)) g.take(k).foreach(_.dispose()) else to.add(k, content = g.take(k)))
    was.foreach(to.select)
    to.focusTab()
    removeGroup(g, had = false)
  }

  /** `g` shown alone, taking the whole area: every other group, and the handles between them, hidden, not closed, their
    * tabs, the tab each shows, its content and every split's ratio kept as they were until `unmaximize`. The focus goes
    * into `g` where it was in another. Nothing happens where `g` is the only group. */
  def maximize(g: TabGroup[K]): Unit = if (groups().size > 1 && groups().exists(_ eq g) && !alone().exists(_ eq g)) {
    alone @= Some(g)
    calmly()
    focusedGroup @= g
    if (!Focus.focused().exists(c => Focus.within(c, g))) g.focusTab()
  }

  /** Every group laid out again, as it was before `maximize`, nested ratios and all. */
  def unmaximize(): Unit = if (alone().nonEmpty) {
    alone @= None
    calmly()
  }

  /** The focused group maximized, or every group shown again where one is. */
  def toggleMaximized(): Unit = if (alone().nonEmpty) unmaximize() else maximize(focusedGroup())

  // laid out afresh without telling `layoutChanged`, the layout being the same
  private def calmly(): Unit = {
    val was = quiet
    quiet = true
    place()
    quiet = was
  }

  /** The groups showing: the one maximized, or all. */
  private def showing: List[TabGroup[K]] = alone().map(g => List(g)).getOrElse(groups())

  /** The focus on the next group's tab (the first after the last), or the one before with `back`; with a group
    * maximized there is no other. */
  def nextGroup(back: Boolean = false): Unit = {
    val all = showing
    val i = all.indexWhere(_ eq focusedGroup())
    if (all.size > 1) all((i + (if (back) all.size - 1 else 1)) % all.size).focusTab()
  }

  /** The groups' own entries on `k`'s menu in `g`, and then the app's. */
  def menuFor(g: TabGroup[K], k: K): List[MenuItem] = {
    val many = groups().size > 1
    val movable = allowsTwice(k) || canLeave(g)
    def to(word: String, vertical: Boolean, after: Boolean): List[MenuItem] = List(MenuItem(word,
      () => moveBeside(g, k, vertical, after), enabled = canMoveBeside(g, k, vertical, after)))
    // the tabs to one side as seen: before it in the reading order to the left, or to the right reading right to left
    def side(word: String, before: Boolean): MenuItem = MenuItem(word,
      () => if (before) closeBefore(g, k) else closeAfter(g, k),
      enabled = !(if (before) g.keys().headOption else g.keys().lastOption).contains(k))
    val own = List(
      MenuItem(TabGroups.closeWord, () => close(g, k)),
      MenuItem(TabGroups.closeOthersWord, () => closeOthers(g, k), enabled = g.keys().size > 1),
      MenuItem(TabGroups.closeAllWord, () => closeAll(g)),
      side(TabGroups.closeLeftWord, before = !Direction.rtl()),
      side(TabGroups.closeRightWord, before = Direction.rtl()),
      MenuItem.separator,
      MenuItem(TabGroups.openRightWord, () => openRight(g, k), enabled = movable),
      MenuItem(TabGroups.openDownWord, () => openDown(g, k), enabled = movable)) ++
      to(TabGroups.moveRightWord, vertical = false, after = true) ++ to(TabGroups.moveLeftWord, vertical = false, after = false) ++
      to(TabGroups.moveDownWord, vertical = true, after = true) ++ to(TabGroups.moveUpWord, vertical = true, after = false) ++
      (if (!many) Nil else List(MenuItem(TabGroups.unsplitWord, () => unsplit(g)),
        if (alone().nonEmpty) MenuItem(TabGroups.unmaximizeWord, () => unmaximize())
        else MenuItem(TabGroups.maximizeWord, () => maximize(g))))
    val app = tabMenu()(k)
    if (app.isEmpty) own else own ++ (MenuItem.separator :: app)
  }

  /** The actions on `keymap`, as `prefix`.openRight, .openDown, .nextGroup, .previousGroup, .close and .maximize, on
    * the tab shown in the focused group, run by chords an app can `rebind`: Primary+\ to open right, Primary+Shift+\
    * down, Primary+Alt+Right and Left to the next and the previous group, Primary+W or Primary+F4 to close, and
    * Primary+Shift+Enter to maximize the focused group, or show every group again (`toggleMaximized`). */
  def commands(keymap: Keymap, prefix: String = "tabs"): List[Command] = {
    def shown(f: (TabGroup[K], K) => Unit): () => Unit = () => {
      val g = focusedGroup()
      g.keyOf(g.shown()).foreach(k => f(g, k))
    }
    List(
      new Command(prefix + ".openRight", TabGroups.openRightWord, List(Chord("\\", primary = true)), shown(openRight)),
      new Command(prefix + ".openDown", TabGroups.openDownWord,
        List(Chord("\\", primary = true, shift = true), Chord("|", primary = true, shift = true)), shown(openDown)),
      new Command(prefix + ".nextGroup", TabGroups.nextGroupWord, List(Chord("ArrowRight", primary = true, alt = true)),
        () => nextGroup()),
      new Command(prefix + ".previousGroup", TabGroups.previousGroupWord,
        List(Chord("ArrowLeft", primary = true, alt = true)), () => nextGroup(back = true)),
      new Command(prefix + ".close", TabGroups.closeWord, List(Chord("W", primary = true), Chord("F4", primary = true)),
        shown(close)),
      new Command(prefix + ".maximize", TabGroups.maximizeWord, List(Chord("Enter", primary = true, shift = true)),
        () => toggleMaximized())).map(c => keymap.add(c))
  }

  // ---- the layout ----

  /** How it all lies now. */
  def tabLayout: TabLayout = snapshot(tree)

  /** It laid out as `l` says, each tab's id found by `find` (one it no longer finds is left out); what was open is
    * closed. A layout with no tabs at all leaves one empty group; a group none of whose tabs is found is left out, or
    * kept empty where it keeps (its own `keepEmpty`, else `keepEmptyGroups`). Each group has its `keepEmpty` and
    * `data` back. */
  def restore(l: TabLayout, find: String => Option[K]): Unit = {
    quiet = true
    val old = groups()
    def build(t: TabLayout): Option[TabTree[K]] =
      if (t.isGroup) {
        val ks = t.tabs.flatMap(find)
        // (an empty group kept as it was kept: by its own say where it had one)
        if (ks.isEmpty && !t.keepEmpty.getOrElse(keepEmptyGroups())) None else {
          val g = new TabGroup[K](this)
          g.keepEmpty @= t.keepEmpty
          g.data @= t.data
          ks.foreach(k => g.add(k))
          ks.find(k => id(k) == t.selected).orElse(ks.headOption).foreach(g.select)
          Some(TabTree.Leaf(g))
        }
      }
      else t.parts.flatMap(build) match {
        case a :: b :: _ =>
          val ratio = Var(t.ratio)
          ratio.attach(_ => changed())
          Some(TabTree.Split(t.vertical, ratio, a, b))
        case one => one.headOption
      }
    tree = build(l).getOrElse(TabTree.Leaf(new TabGroup[K](this)))
    alone @= None
    quiet = false
    place()
    old.foreach { g =>
      g.disposeContents()
      g.dispose()
    }
    focusedGroup @= groups().head
    changed()
  }

  /** Every group, with its tabs, their contents and the splits between them, taken off the screen whole and kept as it
    * is, one empty group left in its place: `putBack` puts it all back as it was, nothing made again, where `restore`
    * of a `tabLayout` makes every group, tab and slot again and closes what was open. An app showing one workspace's
    * tabs at a time sets each aside as it leaves it and puts it back on its return; one it will not put back it
    * disposes of (`TabsAside.dispose`), or lets go once it has been aside long enough (`TabsAside.asideSince`). With
    * `evictAfter` the contents it holds are let go as those out of sight here are, its groups, tabs and splits kept, and
    * `putBack` makes them again through `content` as each shows. `layoutChanged` hears of the empty group, and
    * `tabLayout` is its layout.
    * {{{
    *   val kept = mutable.Map.empty[String, TabsAside[File]]
    *   def switchTo(next: String): Unit = {
    *     kept(current) = editor.setAside()
    *     kept.remove(next).foreach(editor.putBack)
    *     current = next
    *   }
    * }}} */
  def setAside(): TabsAside[K] = {
    val aside = new TabsAside[K](this, tree, alone(), focusedGroup(), root, TabGroups.clock())
    asides = aside :: asides
    TabTrees.groups(tree).foreach(_.setOut(true))
    // (the empty group last put back over, where there is one: an app setting aside and putting back makes none)
    val empty = spare.getOrElse(new TabGroup[K](this))
    spare = None
    tree = TabTree.Leaf(empty)
    alone @= None
    mount(TabTrees.groups(tree).head)
    focusedGroup @= groups().head
    hid()
    aside
  }

  /** What `setAside` took off the screen put back as it was: its groups with their tabs, contents and splits, the one
    * shown alone (`maximize`), and the group the focus was in as `focusedGroup`. What shows now is closed as `restore`
    * closes it, its contents disposed of. Each group and its contents are put back whole, not made again, and what was
    * measured in them is not measured again where their room is as wide as it was. One spent already (put back, or
    * disposed of) changes nothing. */
  def putBack(aside: TabsAside[K]): Unit = if (!aside.spent) {
    aside.spent = true
    forgetAside(aside)
    val old = groups()
    val was = root
    tree = aside.tree
    alone @= aside.alone
    mount(aside.root)
    // an empty group alone, as `setAside` leaves, is kept for the next; anything else is closed
    if (old.size == 1 && (old.head eq was) && old.head.keys().isEmpty && old.head.keepEmpty().isEmpty &&
      old.head.data().isEmpty) spare = Some(old.head)
    else old.foreach { g =>
      g.disposeContents()
      g.dispose()
    }
    was match {
      case s: SplitPane => s.dispose()
      case _ => ()
    }
    focusedGroup @= (if (groups().exists(_ eq aside.focused)) aside.focused else groups().head)
  }

  // an empty group put back over (`putBack`), for the next `setAside` to show rather than make another
  private var spare: Option[TabGroup[K]] = None

  // `r`, the groups as they lie (`tree`), shown as it is, splits and all, in place of what showed, which is left to the
  // caller: what `setAside` took off is put back whole, rather than its splits made again (`place`), which sized each
  // group to nothing and back as the new splits were sized
  private def mount(r: Component): Unit = {
    val focus = Focus.focused()
    root = r
    root.size.width := size.width()
    root.size.height := size.height()
    groups @= TabTrees.groups(tree)
    children @= Vector(root, zone)
    showGroups()
    focus.filter(c => Focus.showing(c)).foreach(c => if (!Focus.focused().contains(c)) c.focus())
    changed()
  }

  // each group out of sight where another is maximized, and in sight otherwise
  private def showGroups(): Unit = {
    groups().foreach(g => g.setOut(alone().exists(a => !(a eq g))))
    hid()
  }

  /** Something went out of sight: what has been out of sight long enough let go, where `evictAfter` is set. */
  private[kit] def hid(): Unit = if (evictAfter().nonEmpty) sweep()

  /** `aside` put back or disposed of: its contents no longer timed here. */
  private[kit] def forgetAside(aside: TabsAside[K]): Unit = asides = asides.filterNot(_ eq aside)

  // what has been out of sight for `evictAfter` let go, in every group and every set aside, and a timer set for the
  // next to fall due where none waits for it sooner: one timer for them all, and none while nothing is to let go
  private def sweep(): Unit = if (!takenApart && !sweeping) {
    val all = groups() ++ asides.flatMap(a => TabTrees.groups(a.tree))
    evictAfter() match {
      case None => all.foreach(_.forget())
      case Some(d) =>
        sweeping = true
        val now = TabGroups.clock()
        var next = Long.MaxValue
        all.foreach(g => next = math.min(next, g.evict(now, d.toMillis)))
        sweeping = false
        if (next < due) {
          due = next
          val h = wake
          TabGroups.after(math.max(0L, next - now).toDouble / 1000.0, () => h(0).foreach(_(next)))
        }
    }
  }

  /** The layout told, as it changes. */
  private[kit] def changed(): Unit = if (!quiet) layoutChanged @= tabLayout

  private def snapshot(t: TabTree[K]): TabLayout = t match {
    case TabTree.Leaf(g) => TabLayout(g.keys().map(id).toList, g.keyOf(g.shown()).map(id).getOrElse(""),
      keepEmpty = g.keepEmpty(), data = g.data())
    case TabTree.Split(v, r, a, b) => TabLayout(vertical = v, ratio = r(), parts = List(snapshot(a), snapshot(b)))
  }

  // ---- the groups ----

  /** A new group split off beside `g`: after it (by the reading direction, or below with `vertical`), or before. */
  private def splitOff(g: TabGroup[K], vertical: Boolean, after: Boolean): TabGroup[K] = {
    val made = new TabGroup[K](this)
    val ratio = Var(0.5)
    ratio.attach(_ => changed())
    alone @= None
    tree = TabTrees.replace(tree, g, leaf =>
      if (after) TabTree.Split(vertical, ratio, leaf, TabTree.Leaf(made)) else TabTree.Split(vertical, ratio, TabTree.Leaf(made), leaf))
    place()
    made
  }

  /** `g` gone, unless it is the last; the focus, where it was in it (`had`), on the group that takes its place. */
  private def removeGroup(g: TabGroup[K], had: Boolean): Unit = TabTrees.without(tree, g) match {
    case Some(rest) =>
      val next = TabTrees.sibling(tree, g)
      // the maximized group gone, or only one left, every group shows again
      if (alone().exists(a => (a eq g) || TabTrees.groups(rest).size < 2)) alone @= None
      tree = rest
      place()
      g.disposeContents()
      g.dispose()
      if (focusedGroup() eq g) focusedGroup @= next.getOrElse(groups().head)
      if (had || Focus.focused().isEmpty) focusedGroup().focusTab()
    case None => if (had) g.focusTab()
  }

  /** The splits made again for the tree as it is, the groups (and the focus in them) kept. */
  private def place(): Unit = {
    val focus = Focus.focused()
    groups().foreach(g => g.parent().foreach {
      case c: Container => c.children -= g
      case _ => ()
    })
    root match {
      case s: SplitPane => s.dispose()
      case _ => ()
    }
    def render(t: TabTree[K]): Component = t match {
      case TabTree.Leaf(g) => g
      case TabTree.Split(v, r, a, b) => new SplitPane(render(a), render(b), vertical = v, ratio = r)
    }
    root = alone().getOrElse(render(tree))
    root.size.width := size.width()
    root.size.height := size.height()
    groups @= TabTrees.groups(tree)
    children @= Vector(root, zone)
    showGroups()
    focus.filter(c => Focus.showing(c)).foreach(c => if (!Focus.focused().contains(c)) c.focus())
    changed()
  }

  // ---- dragging a tab ----

  private var pressed: Option[(TabGroup[K], K, Double, Double)] = None
  private var dragging = false
  private var ghost: Option[Container] = None
  private var landing: Option[(TabGroup[K], TabDropZone, Int)] = None

  /** `tab` (`k` in `g`) dragged by the pointer, onto another group or a group's edge. */
  private[kit] def draggable(g: TabGroup[K], k: K, tab: TabItem): Unit = {
    tab.event.pointer.down.attach { e =>
      val onClose = tab.closeHolds(e.x, e.y)
      if (e.button == PointerEvent.PrimaryButton && !onClose && pressed.isEmpty && barShown()) {
        e.consume()
        press(g, k, e.x, e.y)
      }
    }
    // (JavaFX goes on telling the tab pressed, the sheet over it or not)
    tab.event.pointer.move.attach(e => if (pressed.exists(_._2 == k)) dragTo(e.x, e.y))
    tab.event.pointer.up.attach(e => if (pressed.exists(_._2 == k)) drop(e.x, e.y))
  }
  /** `k` in `g` pressed at `x`, `y`: dragged once the pointer goes far enough, else shown as it lets go. */
  private[kit] def press(g: TabGroup[K], k: K, x: Double, y: Double): Unit = {
    pressed = Some((g, k, x, y))
    dragging = false
    window.root.children += catcher
  }
  catcher.event.pointer.move.attach(e => dragTo(e.x, e.y))
  catcher.event.pointer.up.attach(e => drop(e.x, e.y))

  /** The pointer at `x`, `y` with a tab held: once it has gone far enough, the tab is dragged and where it would land
    * is lit. */
  private[kit] def dragTo(x: Double, y: Double): Unit = pressed.foreach { case (_, k, x0, y0) =>
    if (!dragging && math.abs(x - x0) + math.abs(y - y0) > TabGroups.dragStart) {
      dragging = true
      // its room about the words (`Theme.density`), read as it is made
      val padX = Theme.density().of(10.0)
      val padY = Theme.density().of(5.0)
      val words = TextView.bound(label(k), Theme.typeScale().size(Theme.typeScale().small, 13.0), Theme.text())
      words.position.left @= padX
      words.position.top @= padY
      val tag = new Container {
        backgroundColor := Theme.raised()
        borderColor := Theme.accent()
        borderWidth @= 1.0
        radius @= Theme.shape().corner(Theme.shape().overlay, 4.0)
        shadow @= Some(Theme.elevation().of(Shadow(0.0, 2.0, 8.0, Theme.backdrop())))
        opacity @= 0.92
        size.width := words.size.width() + padX * 2.0
        size.height := words.size.height() + padY * 2.0
        children += words
      }
      ghost = Some(tag)
      window.root.children += tag
    }
    if (dragging) {
      ghost.foreach { t =>
        t.position.left @= x + 14.0
        t.position.top @= y + 10.0
      }
      landing = landingAt(x, y)
      light()
    }
  }

  /** Let go at `x`, `y`: the tab lands where it was lit, or, never dragged, is shown as a click shows it. */
  private[kit] def drop(x: Double, y: Double): Unit = pressed.foreach { case (g, k, _, _) =>
    window.root.children -= catcher
    if (dragging) {
      landingAt(x, y).foreach { case (to, where, at) =>
        if (where == TabDropZone.Into) move(g, k, to, at)
        else if (!(to eq g) || canLeave(g)) {
          val (vertical, after) = where match {
            case TabDropZone.Start => (false, false)
            case TabDropZone.End => (false, true)
            case TabDropZone.Top => (true, false)
            case _ => (true, true)
          }
          move(g, k, splitOff(to, vertical, after))
        }
      }
    }
    else if (g.has(k)) {
      g.select(k)
      g.bar(id(k)).foreach(_.focus())
    }
    cancelDrag()
  }

  private def cancelDrag(): Unit = {
    ghost.foreach(t => window.root.children -= t)
    ghost = None
    pressed = None
    dragging = false
    landing = None
    zone.visible @= false
  }

  /** Where a tab let go at `x`, `y` lands: the group under it, into it (at a place among its tabs) or at an edge. */
  private[kit] def landingAt(x: Double, y: Double): Option[(TabGroup[K], TabDropZone, Int)] =
    showing.find(g => x >= g.absoluteLeft && x < g.absoluteLeft + g.size.width() && y >= g.absoluteTop &&
      y < g.absoluteTop + g.size.height()).map { g =>
      val across = (x - g.absoluteLeft) / math.max(1.0, g.size.width())
      val down = (y - g.absoluteTop - g.bar.barLook.height) / math.max(1.0, g.body.size.height())
      val rtl = Direction.rtl()
      val edges = List(
        (across, if (rtl) TabDropZone.End else TabDropZone.Start),
        (1.0 - across, if (rtl) TabDropZone.Start else TabDropZone.End),
        (down, TabDropZone.Top), (1.0 - down, TabDropZone.Bottom)).filter(_._1 < TabGroups.edge)
      if (y < g.absoluteTop + g.bar.barLook.height || edges.isEmpty) {
        // among the tabs: before the first whose middle is past the pointer, in the reading direction
        val tabs = g.bar.tabs()
        val before = tabs.indexWhere { t =>
          val middle = t.absoluteLeft + t.size.width() / 2.0
          if (rtl) x > middle else x < middle
        }
        (g, TabDropZone.Into, if (before < 0) tabs.size else before)
      }
      else (g, edges.sortBy(_._1).head._2, -1)
    }

  private def light(): Unit = landing match {
    case Some((g, where, _)) =>
      val left = g.absoluteLeft - absoluteLeft
      val top = g.absoluteTop - absoluteTop + g.bar.barLook.height
      val w = g.size.width()
      val h = g.body.size.height()
      val atLeft = (where == TabDropZone.Start) != Direction.rtl()
      val (l, t, ww, hh) = where match {
        case TabDropZone.Into => (left, top, w, h)
        case TabDropZone.Top => (left, top, w, h / 2.0)
        case TabDropZone.Bottom => (left, top + h / 2.0, w, h / 2.0)
        case _ => (if (atLeft) left else left + w / 2.0, top, w / 2.0, h)
      }
      zone.position.left @= l
      zone.position.top @= t
      zone.size.width @= ww
      zone.size.height @= hh
      zone.visible @= true
    case None => zone.visible @= false
  }

  // Escape lets a drag go without moving anything
  private val escape = Focus.onKeyEvent(k => if ((k.key == Key.Escape || k.key == Key.Back) && pressed.nonEmpty) {
    window.root.children -= catcher
    cancelDrag()
    true
  } else false)
  onDispose(() => {
    escape()
    wake(0) = None
    asides = Nil
    groups().foreach(_.disposeContents())
    spare.foreach(_.dispose())
    // and what catches a drag, bound to the screen's size and on it only while a tab is dragged: left, the screen held
    // every tab groups ever taken apart, and what each had made
    catcher.dispose()
    // the groups a maximized one hides are not among its children to go with it
    alone().foreach(a => groups().filterNot(_ eq a).foreach(_.dispose()))
  })

  override def kind: String = "TabGroups"
}

object TabGroups {
  /** How long a tab's content may be out of sight before it is let go, unless the app says otherwise (`evictAfter`). */
  val evictDefault: FiniteDuration = 5.minutes
  /** How far a pressed tab moves before it is dragged. */
  val dragStart: Double = 6.0
  /** How near a group's edge, as a share of its size, a tab dragged over it splits it there. */
  val edge: Double = 0.25

  /** The clock (ms) contents out of sight are timed by (`evictAfter`), and how a wait is waited out: the platform's, or
    * a spec's own, which runs what falls due exactly when the spec says the time has passed (as `Ticker`'s). */
  private[everyui] var clock: () => Long = () => Clock.real()
  private[everyui] var after: (Double, () => Unit) => Unit = (seconds, f) => Platform.after(seconds, f)

  private def word(key: String, english: String): String = {
    val said = Words(key)
    if (said == key) english else said
  }

  def closeWord: String = word("tabs.close", "Close")
  def closeOthersWord: String = word("tabs.closeOthers", "Close Others")
  def closeAllWord: String = word("tabs.closeAll", "Close All")
  /** The tabs to the left of the one whose menu it is, and to the right, closed (`closeBefore`, `closeAfter`): the
    * words say the side as seen, and the menu picks which closes those before and which those after by `Direction`. */
  def closeLeftWord: String = word("tabs.closeLeft", "Close Tabs to the Left")
  def closeRightWord: String = word("tabs.closeRight", "Close Tabs to the Right")
  def openRightWord: String = word("tabs.openRight", "Open Right")
  def openDownWord: String = word("tabs.openDown", "Open Down")
  def moveRightWord: String = word("tabs.moveRight", "Move Right")
  def moveLeftWord: String = word("tabs.moveLeft", "Move Left")
  def moveDownWord: String = word("tabs.moveDown", "Move Down")
  def moveUpWord: String = word("tabs.moveUp", "Move Up")
  def unsplitWord: String = word("tabs.unsplit", "Unsplit")
  /** What an empty group's button says, where `keepEmptyGroups` keeps it (`closeGroup`). */
  def closeGroupWord: String = word("tabs.closeGroup", "Close Group")
  def nextGroupWord: String = word("tabs.nextGroup", "Next Group")
  def previousGroupWord: String = word("tabs.previousGroup", "Previous Group")
  /** A group maximized (`maximize`), and every group shown again (`unmaximize`), as the menu says them. */
  def maximizeWord: String = word("tabs.maximize", "Hide Other Groups")
  def unmaximizeWord: String = word("tabs.unmaximize", "Show All Groups")
  /** The dot after the label of a tab holding unsaved work (`TabGroups.dirty`). */
  def dirtyDot(): Component = new Container {
    // (its size under `Theme.density`, read as it is made)
    private val across = Theme.density().of(8.0)
    size.width @= across
    size.height @= across
    radius @= across / 2.0
    backgroundColor := Theme.text()
  }

  /** What an empty group says. */
  def noTabs: String = word("tabs.none", "No tabs open")
}

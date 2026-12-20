package everyui.kit

import everyui.Color
import everyui.component.*
import everyui.event.Key
import everyui.focus.Focus
import everyui.menu.MenuItem
import everyui.theme.Theme
import reactify.*

/** One group of a `TabGroups`: a `TabBar` over what its tab being shown shows. Each tab's content is made the first
  * time it is shown and kept, the tabs not shown off the screen but alive, until the tab closes (disposed of) or moves
  * to another group (taken along), or is let go after it has been out of sight a while (`TabGroups.evictAfter`) and
  * made again as it is next shown. What is out of sight lets its pictures go (`ImageView.showing`), and draws them
  * again as it shows. A tab that keeps its place (`TabGroups.keepsMounted`) stays where it is, hidden. An
  * empty group says so, and that is where the focus lands in it; one `TabGroups.keepEmptyGroups` keeps, while there is
  * another, has a button under its words closing it, which takes the focus instead. */
class TabGroup[K](owner: TabGroups[K]) extends Container {
  // out of the splits while another group is maximized, and while the splits are made again: kept, not left
  Component.heldAside(this)
  /** Its tabs, in order. */
  val keys: Var[Vector[K]] = own(Var(Vector.empty[K]))
  /** The id of the tab being shown (the bar's `current`). */
  val shown: Var[String] = own(Var(""))
  /** The tab being shown. */
  val selected: Val[Option[K]] = own(Val(keys().find(k => owner.id(k) == shown())))
  /** Whether it stays as an empty pane once its last tab goes: None, the default, as `TabGroups.keepEmptyGroups` says
    * for every group; `Some(true)` keeps this one (a pinned group), `Some(false)` closes it whatever that says. Kept
    * in its layout (`TabLayout.keepEmpty`). */
  val keepEmpty: Var[Option[Boolean]] = own(Var(None))
  /** The app's own words about this group, kept in its layout (`TabLayout.data`) and given back as it is restored: a
    * name, a mark that it is pinned, what it was opened for. */
  val data: Var[Map[String, String]] = own(Var(Map.empty))
  /** Whether it stays as an empty pane: `keepEmpty`, else the groups' `keepEmptyGroups`. */
  private[kit] def keeps: Boolean = keepEmpty().getOrElse(owner.keepEmptyGroups())
  keepEmpty.attach(_ => owner.changed())
  data.attach(_ => owner.changed())
  val bar: TabBar = new TabBar(shown, size.width(), showOnFocus = false)
  bar.visible := owner.barShown()
  // the height of the strip over the body: none while the groups show no strip (`TabGroups.barShown`)
  private def barHeight: Double = if (owner.barShown()) bar.barLook.height else 0.0
  /** Where the tab being shown shows its content. */
  val body: Container = new Container {
    size.width := TabGroup.this.size.width()
    size.height := math.max(0.0, TabGroup.this.size.height() - barHeight)
    position.top := barHeight
  }
  body.size.width.attach(_ => body.clipTo(body.size.width(), body.size.height()))
  body.size.height.attach(_ => body.clipTo(body.size.width(), body.size.height()))
  // the gap between the words of an empty group and the button that closes it (`Theme.density`), read as it is made
  private val closerGap: Double = Theme.density().of(8.0)
  private val empty: TextView = new TextView {
    content := TabGroups.noTabs
    font.size @= Theme.typeScale().size(Theme.typeScale().body, 14.0)
    color := Theme.muted()
    focusable @= true
    visible := keys().isEmpty
  }
  empty.position.center := body.size.width() / 2.0
  empty.position.middle := body.size.height() / 2.0
  private val closer: Button = new Button(TabGroups.closeGroupWord, () => owner.closeGroup(this), ButtonStyle.Text) {
    label := TabGroups.closeGroupWord
    visible := keys().isEmpty && keepEmpty().getOrElse(owner.keepEmptyGroups()) && owner.groups().size > 1
  }
  closer.position.center := body.size.width() / 2.0
  // (over the body rather than in it, which holds the words and the tabs' contents)
  closer.position.top := body.position.top() + empty.position.top() + empty.size.height() + closerGap

  // (each held aside: kept out of the body while another tab shows, not left)
  private var made: Map[K, Component] = Map.empty
  // the contents of the tabs that stay in place while another shows (`TabGroups.keepsMounted`), in the order they were
  // first shown, which never changes: a frame moved in the page loads again
  private var mounted: Vector[Component] = Vector.empty
  /** The one view this group shows its tabs that share one in (`TabGroups.sharesGroupContent`), once it has shown one,
    * and the tab it was last told it shows. */
  private var shared: Option[GroupContent[K]] = None
  private var told: Option[K] = None
  // what shows in the body now, its pictures drawn; whether the group is out of sight whole (hidden by another group
  // maximized, or set aside), and whether what it showed was let go meanwhile, to be made again as it comes back
  private var current: Option[Component] = None
  private var out = false
  private var stale = false
  // while `TabGroups.evictAfter` is set: since when each content made here, and the shared view, has been out of sight
  private var away: Map[K, Long] = Map.empty
  private var sharedAway: Long = -1L

  backgroundColor := (if (owner.contentBackground().isEmpty && owner.barBackground().isEmpty) Theme.background()
    else Color.Clear)
  // given their own, the strip and the area under the tabs each take theirs, or the theme's, made once one is first given
  private var apart = false
  private def part(c: Option[Color]): Unit = if (c.nonEmpty && !apart) {
    apart = true
    bar.backgroundColor := owner.barBackground().getOrElse(Theme.background())
    body.backgroundColor := owner.contentBackground().getOrElse(Theme.background())
  }
  part(owner.contentBackground().orElse(owner.barBackground()))
  follow(owner.contentBackground, (c: Option[Color]) => part(c))
  follow(owner.barBackground, (c: Option[Color]) => part(c))
  children ++= List(bar, body, closer)
  body.children += empty
  bar.tabMenu := ((id: String) => keyOf(id).map(k => owner.menuFor(this, k)).getOrElse(Nil))
  bar.closing.attach(id => keyOf(id).foreach(k => owner.close(this, k)))
  // the groups' "+", its menu made for this group, and what it is called
  private def addFor(m: Option[TabGroup[K] => List[MenuItem]]): Unit = bar.addMenu @= m.map(f => () => f(this))
  addFor(owner.addMenu())
  follow(owner.addMenu, (m: Option[TabGroup[K] => List[MenuItem]]) => addFor(m))
  bar.addLabel @= owner.addLabel()
  follow(owner.addLabel, (w: String) => bar.addLabel @= w)
  bar.listLabel @= owner.listLabel()
  follow(owner.listLabel, (w: String) => bar.listLabel @= w)
  // the app's own controls after the "+", made for this group
  bar.trailing @= owner.trailing()(this)
  follow(owner.trailing, (f: TabGroup[K] => List[Component]) => bar.trailing @= f(this))
  // the groups' "▾" listing this group's tabs, and each one's entry in it, the app's way
  bar.overflowList @= owner.overflowList()
  follow(owner.overflowList, (o: TabOverflow) => bar.overflowList @= o)
  private def entriesBy(f: (K, MenuItem) => MenuItem): Unit = bar.listEntry @= ((t: TabItem) => {
    val own = TabBar.entryOf(t)
    keyOf(t.key).map(k => f(k, own)).getOrElse(own)
  })
  entriesBy(owner.listEntry())
  follow(owner.listEntry, (f: (K, MenuItem) => MenuItem) => entriesBy(f))
  // between the tabs and what the one shown shows, said rather than found by where they lie
  bar.exitAction(Key.ArrowDown, () => Focus.candidates(body).headOption.foreach(_.focus()))
  body.exitAction(Key.ArrowUp, () => if (owner.barShown()) focusTab())
  shown.attach(_ => show())
  keys.attach(_ => show())

  /** The tab with id `id`. */
  def keyOf(id: String): Option[K] = keys().find(k => owner.id(k) == id)

  def has(k: K): Boolean = keys().contains(k)

  /** `k` added at `at` (at the end where not given), with its content where it brings one along from another group. */
  def add(k: K, at: Int = -1, content: Option[Component] = None): Unit = if (!has(k)) {
    content.foreach { c =>
      fit(c)
      made = made + (k -> Component.heldAside(c))
    }
    val tab = bar.add(owner.id(k), owner.label(k), closable = true, at = at, lead = owner.lead(k))
    owner.draggable(this, k, tab)
    if (owner.isDirty(k)) tab.marker @= Some(TabGroups.dirtyDot())
    val all = keys() :+ k
    keys @= bar.tabs().flatMap(t => all.find(x => owner.id(x) == t.key)).toVector
  }

  /** `k` shown. */
  def select(k: K): Unit = if (has(k)) shown @= owner.id(k)

  /** `k` taken out, with its content where it was made, which is now the caller's (to dispose of, or to take along). */
  def take(k: K): Option[Component] = if (!has(k)) None else {
    val content = made.get(k)
    made = made - k
    content.foreach { c =>
      body.children -= c
      mounted = mounted.filterNot(_ eq c)
      // (the caller's now, and told of if it is left)
      c.keptAside = false
      c.visible @= true
      Activity.hide(c, RestCause.Tab, false)
      if (current.exists(_ eq c)) current = None
    }
    away = away - k
    bar.remove(owner.id(k))
    keys @= keys().filterNot(_ == k)
    content
  }

  /** `k` moved to `at` among the tabs. */
  def reorder(k: K, at: Int): Unit = if (has(k)) {
    bar.move(owner.id(k), at)
    keys @= bar.tabs().flatMap(t => keys().find(x => owner.id(x) == t.key)).toVector
  }

  /** The view this group shows its tabs that share one in, once it has shown one. */
  def groupView: Option[GroupContent[K]] = shared

  /** The content made for `k` here, where it has been shown and not let go since (`TabGroups.evictAfter`): none for a
    * tab that shares the group's view. */
  def contentOf(k: K): Option[Component] = made.get(k)

  /** The focus on the tab being shown, or on the empty group's button, or its words where it has none; with no strip
    * (`TabGroups.barShown` off), on the first thing that takes it in what the tab shown shows, else as an empty group. */
  def focusTab(): Unit = {
    val tab = if (owner.barShown()) bar(shown()) else None
    // (no strip, the focus goes into what the tab shown shows)
    def inside: Option[Component] = if (owner.barShown()) None else Focus.candidates(body).find(c => !(c eq empty))
    tab.map(_.focus()).orElse(inside.map(_.focus())).getOrElse(if (closer.visible()) closer.focus() else empty.focus())
  }

  // what the tab being shown shows, made the first time (or again, let go while it was out of sight); the rest off the
  // screen, alive, or where they keep their place (`TabGroups.keepsMounted`), there but hidden. `tell` says the layout
  // changed: not as what was let go is made again, which changes nothing of it
  private def show(tell: Boolean = true): Unit = {
    // (read afresh: `selected` may not have heard the change yet)
    val on = keys().find(k => owner.id(k) == shown())
    val content: Option[Component] = on.map { k =>
      if (owner.sharesGroupContent(k)) {
        val view = shared.getOrElse {
          val fresh = owner.groupContent(this)
          fit(fresh)
          shared = Some(fresh)
          fresh
        }
        if (!told.contains(k)) {
          told = Some(k)
          view.show(k)
        }
        view
      }
      else made.getOrElse(k, {
        val c = owner.content(k)
        fit(c)
        made = made + (k -> Component.heldAside(c))
        c
      })
    }
    // the shared view told it shows none of its tabs now
    if (told.nonEmpty && !on.exists(owner.sharesGroupContent)) {
      told = None
      shared.foreach(_.hide())
    }
    on.foreach(k => if (!owner.sharesGroupContent(k) && owner.keepsMounted(k))
      content.foreach(c => if (!mounted.exists(_ eq c)) mounted = mounted :+ c))
    // what shows wakes before it is put on the body, and what does not rests (`Activity`)
    rest(content)
    mounted.foreach(c => c.visible @= content.exists(_ eq c))
    val keep = Vector(empty) ++ mounted ++ content.toVector.filterNot(c => mounted.exists(_ eq c))
    if (body.children().size != keep.size || !body.children().zip(keep).forall { case (a, b) => a eq b })
      body.children @= keep
    // the pictures of what went out of sight let go, and those of what came drawn
    if (!current.exists(c => content.exists(_ eq c))) {
      current.foreach(c => ImageView.showing(c, false))
      content.foreach(c => ImageView.showing(c, !out))
      current = content
    }
    if (tell) owner.changed()
    owner.hid()
  }

  /** The whole group out of sight (hidden by another group maximized, or set aside), or back: what it shows lets its
    * pictures go, or, back, draws them again, made again first where it was let go meanwhile. */
  private[kit] def setOut(on: Boolean): Unit = if (on != out) {
    out = on
    if (!on && stale) {
      stale = false
      show(tell = false)
    }
    else {
      rest(current)
      current.foreach(c => ImageView.showing(c, !on))
    }
  }

  // each content made here, and the shared view, at rest but what shows (`content`), and that too while the group is
  // out of sight (`Activity`): what is written to a tab not in front is laid out and drawn once, as it comes to the
  // front
  private def rest(content: Option[Component]): Unit = {
    def behind(c: Component): Boolean = out || !content.exists(_ eq c)
    made.values.foreach(c => Activity.hide(c, RestCause.Tab, behind(c)))
    shared.foreach(v => Activity.hide(v, RestCause.Tab, behind(v)))
  }

  // whether `k`'s content may be let go, by the groups' say: not one that keeps its place, holds unsaved work, or that
  // the app keeps
  private def mayGo(k: K): Boolean = !owner.keepsMounted(k) && !owner.isDirty(k) && owner.evictable()(k)
  private def holdsFocus(c: Component): Boolean = Focus.focused().exists(f => Focus.within(f, c))

  /** Each content out of sight `after` ms or more by `now` let go (disposed of, to be made again through `content`
    * as its tab is next shown), and the time the next of those it may let go falls due (Long.MaxValue for none). What
    * shows is never let go, and the shared view only once every tab sharing it may be. */
  private[kit] def evict(now: Long, after: Long): Long = {
    val on = if (out) None else keyOf(shown())
    var next = Long.MaxValue
    made.toList.foreach { case (k, c) =>
      if (on.contains(k)) away = away - k
      else {
        val since = away.getOrElse(k, now)
        away = away.updated(k, since)
        if (mayGo(k) && !holdsFocus(c)) {
          if (now - since >= after) letGo(c, () => {
            made = made - k
            away = away - k
          })
          else next = math.min(next, since + after)
        }
      }
    }
    shared.foreach { view =>
      if (on.exists(owner.sharesGroupContent)) sharedAway = -1L
      else {
        if (sharedAway < 0L) sharedAway = now
        if (keys().filter(owner.sharesGroupContent).forall(mayGo) && !holdsFocus(view)) {
          if (now - sharedAway >= after) letGo(view, () => {
            shared = None
            told = None
            sharedAway = -1L
          })
          else next = math.min(next, sharedAway + after)
        }
      }
    }
    next
  }

  // `c` let go: off the body where it is on it (all a group out of sight shows), forgotten, and disposed of
  private def letGo(c: Component, forget: () => Unit): Unit = {
    forget()
    if (current.exists(_ eq c)) {
      current = None
      stale = true
    }
    body.children -= c
    c.dispose()
  }

  /** The times each content went out of sight forgotten, as `TabGroups.evictAfter` is unset. */
  private[kit] def forget(): Unit = {
    away = Map.empty
    sharedAway = -1L
  }

  private def fit(c: Component): Unit = {
    c.size.width := body.size.width()
    c.size.height := body.size.height()
  }

  /** Every content made here disposed of, as the group goes for good. */
  private[kit] def disposeContents(): Unit = {
    made.values.foreach(_.dispose())
    made = Map.empty
    mounted = Vector.empty
    shared.foreach(_.dispose())
    shared = None
    told = None
    current = None
    stale = false
    forget()
  }

  override def kind: String = "TabGroup"
}

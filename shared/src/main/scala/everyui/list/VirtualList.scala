package everyui.list

import everyui.component.{Component, Container}
import everyui.file.Files
import everyui.event.{DragAxis, Flick, Gliding, Key, KeyEvent, Modifiers, Pointer, PointerEvent, ScrollPress, Stretch}
import everyui.i18n.Direction
import everyui.render.Platform
import everyui.i18n.Words
import everyui.keymap.Chord
import everyui.seam.{KeyCommand, Keys, Policy}
import everyui.theme.{Lighting, Theme}
import reactify.*

/** A list of any length that makes only the rows that can be seen: as it scrolls, a row leaving one end is handed the
  * item arriving at the other (`ListRow.item`), so fifty thousand items cost what a screenful does.
  *
  * `items` is the app's, and the list follows it; each item has a `key`, by which the cursor, the selection and the
  * scroll are kept while items come and go around them. Rows are `rowHeight` tall, or with `measuredRows` as tall as
  * each one draws itself (`rowHeight` is then the guess for one not yet drawn): a row that grows or shrinks where it
  * is (a card unfolded) keeps its top where it is and moves the rows after it, and one above the view moves nothing
  * that shows. `gap`
  * sets rows apart, and `padding` (a container's) is room round them all, the rows that much narrower than the list.
  * `nearEnd` asks for more as the end comes near, and `replace` puts a changed item in, drawing only its row again.
  *
  * The list takes the focus as one component, with a cursor (`current`) among its rows: the arrows, Page Up and Down,
  * Home and End move it (Shift extends the selection, the primary modifier moves it alone), Enter activates the row
  * (`activated`), and a letter jumps to the next row whose label starts with it. At either end an arrow leaves the list
  * as the focus layer says. A click picks a row, Shift+click a range, Primary+click one more; Primary+A picks them all.
  * `selection` is the app's to read and set; a part of a row made its checkbox (`ListRow.checks`) adds or takes away
  * its row with no modifier (`toggleRow`). On a remote only one row is chosen, and it follows the cursor.
  *
  * Given a `source`, the rows are read from it by place instead of from `items`, and only those in view are asked
  * for: a server's millions, paged (`everyui.paging.PagedSource`). A row not here yet is drawn by `placeholder` (a
  * faint bar) rather than by the app's row, until it comes; `loadingView` shows in the list's box while the source
  * looks for the first rows of a query, and `emptyView` where there are none. There the rows are `rowHeight` tall (or as
  * tall as a `sized` source says: a log's wrapped lines), a letter does not jump, and Primary+A chooses every row,
  * those never loaded among them (`Selection.all`).
  *
  * {{{
  *   val list = VirtualList.text(files, (f: File) => f.path, (f: File) => f.name)
  *   list.size.width @= 320.0
  *   list.size.height := panel.size.height()
  *   list.activated.attach(f => open(f))
  *   list.scrollTo(list.indexOf(path))
  * }}} */
class VirtualList[T](val items: Var[Vector[T]], val keyOf: T => String, val labelOf: T => String,
                     val rowHeight: Double = VirtualList.defaults.look().rowHeight, measuredRows: Boolean = false,
                     val source: Option[ListSource[T]] = None)
                    (makeRow: () => ListRow[T]) extends Container {
  override def kind: String = "VirtualList"
  // the sizes it is drawn at (`VirtualList.defaults.look`), read as it is made
  private val listLook: ListLook = VirtualList.defaults.look()
  // a list a screen reader moves through by its cursor: a list box of options, unless it says otherwise (a tree, a
  // table, a conversation)
  override private[everyui] def impliedRole: String = "listbox"
  // the key of the row last said to be the cursor's (`RenderNode.setActiveRow`), while the list has the focus
  private var toldRow: String = ""
  // rows at heights of their own are the items' alone: a source's are `rowHeight` tall, or as tall as it says (`sized`)
  private val ownHeights = measuredRows && source.isEmpty
  // rows at heights the source knows (a log's wrapped lines)
  private def sizedSource: Boolean = source.exists(_.sized)

  /** How far the rows are scrolled, in pixels. */
  val offset: Var[Double] = own(Var(0.0))
  /** The key of the row under the cursor. */
  val current: Var[Option[String]] = own(Var(None))
  val selection: Selection = new Selection(!Platform.remoteNavigation())
  /** A row activated: Enter on it (let go, since a held OK asks for its menu), a double click, or a single click that
    * activates (`clickActivates`: a finger's tap). */
  val activated: Channel[T] = Channel[T]
  /** A context menu asked for on a row: the secondary button, the menu key, Shift+F10, or OK held. */
  val menu: Channel[ListPoint[T]] = Channel[ListPoint[T]]
  /** A finger dragged across the rows, by how far: for a list whose rows scroll sideways (a log's long lines). Up and
    * down are the list's own. */
  val dragAcross: Channel[Double] = Channel[Double]
  /** Whether a single click activates the row it puts the cursor on, as a tap does on a phone, rather than only
    * choosing it (a double click activates either way). None, by default, lets each click say: a finger's tap
    * activates, on any device, a touch laptop's as much as a phone's, while a mouse's click chooses, unless the device
    * has no pointer of its own (a phone, a television), where every click activates. `Some(true)` makes every click
    * activate, a mouse's too (a picker's choice, made and done with), and `Some(false)` none, a finger's neither. */
  val clickActivates: Var[Option[Boolean]] = own(Var(None))
  /** Which items are the one in use, of a "pick one of these" list (the model a conversation runs on, the topic shown):
    * their rows are drawn as it (`ListRow.inUse`), apart from the cursor and the selection. None, by default. */
  val inUse: Var[T => Boolean] = own(Var((_: T) => false))
  /** Whether the chosen rows are drawn as chosen: true by default. A list whose one chosen row is only where its cursor
    * is, what Enter takes (a picker's: `everyui.picker.FilterPicker`), draws it only once the keys have moved it, where
    * a pointer is used, so that a list a click or a tap put up shows nothing lit. */
  val selectionShown: Var[Boolean] = own(Var(true))
  /** Whether the row a hovering pointer is on, a mouse rather than a finger, is shaded (`ListRow.hovered`): false by
    * default. A picker's list, a `RichList`'s and a `VirtualTable`'s say so wherever a pointer is used: the list follows
    * the pointer over its rows, so no row listens for one (one that did kept its light after a finger's tap, and on
    * Android took the tap from the list). */
  val hoverShades: Var[Boolean] = own(Var(false))
  /** When its cursor is drawn lit (`Lighting`): as the app says (`Theme.lighting`) until it is given its own. Its rows
    * are lit by it (`ListRow.cursorShown`), and a list that shades the row under a mouse does so where it says. */
  val lighting: Policy[Lighting] = own(Policy.follow(Theme.lighting))
  /** How far a mouse wheel's notch and a touchpad's turn scroll its rows, as multiples of the platform's own
    * distances: the app's (`ScrollContainer.defaults.wheelSpeed` and `touchpadSpeed`, 1) until it is given its own,
    * which takes the app's place, as a ScrollContainer's do (`ScrollContainer.wheelSpeed`). The list scrolls its
    * rows itself on every platform, the web too, where a touchpad's turn goes by `wheelSpeed` (a browser does not
    * tell it from a wheel's). */
  val wheelSpeed: Policy[Double] = own(Policy.follow(everyui.component.ScrollContainer.defaults.wheelSpeed))
  val touchpadSpeed: Policy[Double] = own(Policy.follow(everyui.component.ScrollContainer.defaults.touchpadSpeed))
  /** What the wheel's turn `e` is multiplied by here (`wheelSpeed`, `touchpadSpeed`): for what scrolls with the rows
    * by it (a table's columns, a log's long lines, sideways). */
  def wheelSped(e: PointerEvent): Double = everyui.component.ScrollContainer.speed(e, wheelSpeed(), touchpadSpeed())
  /** Whether a finger held on a row shows its tip (`ListRow.tip`) where that opens no menu. None, by default, lets
    * each hold say: a finger's does, on any device, as does any on a touch screen with no pointer of its own (a
    * phone); `Some` says for every hold. */
  val holdTips: Var[Option[Boolean]] = own(Var(None))
  /** Rows made beyond each end of what shows, so a short scroll has them ready: half as many at Reduced, and one at
    * Minimal (`everyui.perf.Quality`). */
  val overscan: Var[Int] = own(Var(4))
  /** Room between one row and the next, in pixels: a list of cards set apart from each other. 0 by default. A click
    * in it picks no row. */
  val gap: Var[Double] = own(Var(0.0))
  /** Told, with how many items there are, as the rows shown come within `nearEndScreens` of the list's height of the
    * end of its items: once for each count, so an app reads its next page here and appends it to `items` (what shows
    * stays where it is). Not told of a list over a `source`, which pages itself. */
  val nearEnd: Channel[Int] = Channel[Int]
  /** How near the end, in the list's heights, `nearEnd` is told: 1 by default, a screen ahead. */
  val nearEndScreens: Var[Double] = own(Var(1.0))
  /** Whether the rows are kept scrolled to their end as they come, go and are drawn at heights of their own, rather
    * than with the first that shows kept where it is: a chat's transcript while its newest message is in view. */
  val followsEnd: Var[Boolean] = own(Var(false))
  /** Whether each row stays with its item, by its key (`keyOf`), as `items` change, rather than with its place: an item
    * put in, taken out or moved before a row leaves the row showing what it showed, moved to the item's new place and
    * not handed anything, so a workspace added near the top of a switcher makes one row (or takes one put away) and
    * rebinds none. A row whose item is gone is put away; one whose item changed under the same key is handed the new
    * value where it is, as `replace` does. The first row that shows keeps its place on the screen as rows come and go
    * above it, and a list at its very start stays there, so an item put in at the top is shown. Items with a key twice
    * are told once to `everyui.error.Errors` and handed to the rows by place. Off by default: rows by place, as they
    * always were (CONSUMING.md, "Rows kept by key"). Not for a list over a `source`, whose rows are its places. */
  val rowsByKey: Var[Boolean] = own(Var(false))
  /** What stands in a row whose item has not come from the `source`, sized to the row, which draws the cursor and the
    * selection under it (a `PlaceholderRow`): by default a faint bar (`VirtualList.blank`). None hands the app's own
    * row no item instead (`ListRow.item` None, `present` false), for a row that draws its own placeholder. */
  val placeholder: Var[Option[() => Component]] = own(Var[Option[() => Component]](Some(() => VirtualList.blank())))
  /** Shown in the middle of the list's box, in place of its rows, while the source looks for the first rows of a query
    * (`ListSource.searching`): `VirtualList.loading()`, say. None by default: the rows stand in until they come. */
  val loadingView: Var[Option[Component]] = own(Var(None))
  /** Shown in the middle of the list's box when there are no rows (a query that found none, once it has answered):
    * `VirtualList.empty()`, say. */
  val emptyView: Var[Option[Component]] = own(Var(None))

  /** A click at `x` (from the row's start edge: its right, right to left) on row `index` that a list built on this
    * one takes itself (a tree's chevron). */
  var clicks: (Int, Double) => Boolean = (_, _) => false

  private var shown: Vector[T] = Vector.empty
  // (immutable maps: a Roku keeps one keyed by strings as an associative array, and has no mutable one)
  private var indexes: Map[String, Int] = Map.empty
  private var heights: Map[String, Double] = Map.empty
  /** How many rows' heights the list keeps, for a spec: one for each item drawn that is still in it. */
  private[everyui] def keptHeights: Int = heights.size

  /** The heights its rows were drawn at forgotten, and its guesses (`estimate`) asked again: the rows are to draw at
    * other heights (a transcript's conversation drawn in another look): those of the rows placed now kept until they are
    * drawn again (each made again then, and heard at its new height), the rest guessed until they are drawn. The first
    * row showing is kept where it is, or the end where it follows it (`followsEnd`). */
  private[everyui] def forgetHeights(): Unit = if (ownHeights && (heights.nonEmpty || guesses.length > 0)) {
    keepingPlace {
      val showing: Set[String] = placed.values.flatMap(_.item().map(keyOf)).toSet
      heights = heights.filter { case (k, _) => showing.contains(k) }
      guesses = new Array[Double](0)
      stale(0)
      // (room kept for a row as it was drawn is not the room it would take now)
      keptRoom = 0.0
      roomWaits = false
    }
    // (the rows placed read again once they are drawn, whatever they came out at)
    later()
  }
  private var tops: Array[Double] = Array(0.0)
  private var topsStale = false
  // the first row whose top may have moved, while `topsStale`
  private var staleFrom = 0
  private var placed: Map[Int, ListRow[T]] = Map.empty
  private var spare: List[ListRow[T]] = Nil
  private var spareStands: List[ListRow[T]] = Nil
  // whether a row has been handed a place it did not have since the rows were last put in reading order
  private var shuffled = false
  // whether the loading view shows in place of the rows
  private var blank = false
  private var currentAt = -1
  // the count `nearEnd` was last told of; and whether an item is being put in place of another (`replace`)
  private var toldNear = -1
  private var replacing = false
  private var laying = false
  private var again = false

  // the rows' tips (ListRow.tip)
  private val tips = new RowTips[T](this)

  private val thumb = new Container {
    size.width @= 6.0
    radius @= Theme.shape().of(3.0)
    backgroundColor := Theme.muted().withAlpha(0.45)
  }

  focusable @= true
  sayRole()
  clickFocus @= true
  size.width @= 320.0
  size.height @= 400.0

  // ---- the items, by index and by key ----

  def count: Int = source match {
    case Some(s) => s.count
    case None => shown.length
  }
  /** The item at `index` (which, from a source, has come: see `itemAt`). */
  def apply(index: Int): T = itemAt(index).get
  /** The item at `index`, where it is here: always from `items`, and from a source once its row has come. */
  def itemAt(index: Int): Option[T] = source match {
    case Some(s) => s.at(index)
    case None => if (index >= 0 && index < shown.length) Some(shown(index)) else None
  }
  def keyAt(index: Int): String = source match {
    case Some(s) => s.keyAt(index)
    case None => keyOf(shown(index))
  }
  /** Where `key` is in the list, -1 where it is not. */
  def indexOf(key: String): Int = source match {
    case Some(s) => s.indexOf(key)
    case None => indexes.getOrElse(key, -1)
  }
  /** The item under the cursor. */
  def currentItem: Option[T] = current().map(indexOf).flatMap(itemAt)
  /** The chosen items, in the list's order: from a source, those that are here. */
  def selectedItems: Vector[T] = source match {
    case Some(s) => if (selection.isEmpty) Vector.empty else s.here.filter(t => selection.contains(keyOf(t)))
    case None =>
      val keys = selection.keys()
      if (keys.isEmpty) Vector.empty else shown.filter(t => keys.contains(keyOf(t)))
  }

  /** Where row `index` starts, from the top of the list's content: its padding, then the rows before it and the gap
    * after each. */
  def top(index: Int): Double = padding() + along(index)
  // where row `index` starts from the first's top, the gaps between those before it among it
  private def along(index: Int): Double = {
    val before =
      if (sizedSource) source.get.top(math.max(0, math.min(index, count)))
      else if (!ownHeights) index * rowHeight
      else {
        if (topsStale) retop()
        tops(math.max(0, math.min(index, math.min(shown.length, tops.length - 1))))
      }
    before + math.max(0, math.min(index, count)) * gap()
  }
  def heightAt(index: Int): Double =
    if (sizedSource) source.get.top(index + 1) - source.get.top(index)
    else if (!ownHeights) rowHeight else heights.getOrElse(keyOf(shown(index)), guessAt(index))
  /** How tall all the rows are together, with the gaps between them, the padding round them and the room kept under the
    * last (`roomBelow`). */
  def total: Double = if (count == 0) 0.0 else if (keptRoom <= 0.0) rowsEnd else roomEnd
  // how far down the last row ends, with the padding after it
  private def rowsEnd: Double = top(count) - gap() + padding()

  // ---- room kept under the last row ----

  // room kept under the row `roomKey`, which the rows after it take up before any of it is empty (0: none), and how
  // tall that row was as the room was last reckoned (-1: not drawn yet), so that what it grows by comes out of the room
  private var keptRoom = 0.0
  private var roomKey = ""
  private var roomOver = -1.0
  // whether rows new there are still to draw themselves: until they have, the end stays where it is (moved by a guess,
  // it moved back once they had), and how much the rows after `roomKey` that have drawn themselves take up
  private var roomWaits = false
  private var roomTaken = 0.0

  // how far down the content ends with the room kept
  private def roomEnd: Double = {
    val i = indexOf(roomKey)
    if (i < 0) rowsEnd
    else {
      val from = top(i) + heights.getOrElse(roomKey, if (roomOver >= 0.0) roomOver else heightAt(i))
      if (roomWaits) from + math.max(keptRoom, roomTaken) + padding()
      else math.max(rowsEnd, from + keptRoom + padding())
    }
  }

  /** How much empty room is kept under the last row, in pixels: none, unless `keepRoom` kept some. It is part of
    * `total`, so the rows scroll to its end, but it is no row: it has no place, and nothing for the cursor, a click or
    * a screen reader. */
  def roomBelow: Double = if (count == 0 || keptRoom <= 0.0) 0.0 else math.max(0.0, roomEnd - rowsEnd)

  /** The room the rows after row `key` take up kept under it, as some of them are about to go, so that nothing before
    * them moves as they do: called just before the change. What then comes after it, and what it grows by itself, takes
    * from the room first, and only what does not fit moves the rows. What of it is scrolled out of sight is let go, now
    * and at each scroll; the rest stays until it is taken, `letRoomGo`, the row goes, or the list's width changes.
    * Whether any was kept. */
  def keepRoom(key: String): Boolean = {
    val i = indexOf(key)
    if (i < 0) false
    else {
      val all = total
      val under = all - padding() - top(i) - heightAt(i)
      // (what is out of sight below the view holds nothing still)
      keptRoom = math.max(0.0, under - math.max(0.0, all - offset() - size.height()))
      roomKey = key
      roomOver = heights.getOrElse(key, -1.0)
      roomWaits = false
      keptRoom > 0.0
    }
  }

  /** The room kept under the last row let go: the rows end where the last does again. */
  def letRoomGo(): Unit = if (keptRoom > 0.0) {
    val was = total
    keptRoom = 0.0
    roomWaits = false
    if (total != was) {
      offset @= (if (followsEnd()) furthest else math.max(0.0, math.min(furthest, offset())))
      refresh()
    }
  }

  /** The room kept under row `key` from now on, the row it was under about to go: `key` put in its place (`instead`),
    * what it is taller by coming out of the room, or a row there was already. */
  private[everyui] def moveRoom(key: String, instead: Boolean): Unit = if (keptRoom > 0.0) {
    if (!instead) roomOver = heights.getOrElse(key, -1.0)
    roomKey = key
  }

  /** What of the room is scrolled out of sight below the view let go, which moves nothing. */
  private[everyui] def trimRoom(): Unit = if (keptRoom > 0.0) {
    val out = math.min(roomBelow, total - offset() - size.height())
    if (out > 0.0) keptRoom = math.max(0.0, keptRoom - out)
  }

  // the room as the items changed: gone with the row it was under, and the end held where it is while rows new there
  // are still to draw themselves
  private def roomed(): Unit = if (keptRoom > 0.0) {
    val at = indexes.getOrElse(roomKey, -1)
    roomWaits = false
    if (at < 0) keptRoom = 0.0
    else if (ownHeights) {
      var fresh = false
      roomTaken = 0.0
      var i = at + 1
      while (i < shown.length) {
        val h = heights.getOrElse(keyOf(shown(i)), -1.0)
        if (h < 0.0) fresh = true else roomTaken += h + gap()
        i += 1
      }
      roomWaits = (fresh && roomTaken < keptRoom) || (roomOver >= 0.0 && !heights.contains(roomKey))
      if (roomWaits) later()
    }
  }

  // the room once the rows' heights are in: the end no longer held, and what the row over the room grew by
  // taken from it
  private def reckonRoom(): Unit = if (keptRoom > 0.0) {
    roomWaits = false
    val h = heights.getOrElse(roomKey, -1.0)
    if (h >= 0.0) {
      if (roomOver >= 0.0 && h > roomOver) keptRoom = math.max(0.0, keptRoom - (h - roomOver))
      roomOver = h
    }
  }

  /** The row at `y` down the list's content (0 at its top, above its padding), kept within the list. */
  def indexAt(y: Double): Int = if (count == 0) -1 else {
    val down = y - padding()
    if (sizedSource && gap() == 0.0) math.max(0, math.min(count - 1, source.get.indexAt(down)))
    else if (!ownHeights && !sizedSource) math.max(0, math.min(count - 1, (down / (rowHeight + gap())).toInt))
    else {
      var low = 0
      var high = count - 1
      while (low < high) {
        val mid = (low + high + 1) / 2
        if (along(mid) <= down) low = mid else high = mid - 1
      }
      low
    }
  }

  // whether `down` (as `indexAt` takes it) is on row `index`, not in a gap or the padding
  private def onRow(index: Int, down: Double): Boolean = down >= top(index) && down < top(index) + heightAt(index)

  /** How tall a row is taken to be until it has drawn itself, where the rows are as tall as each draws (`measuredRows`):
    * `rowHeight` unless the list is told better (a chat's message by its length), so that the rows made first are about
    * those that show, and the scroll is about as long as it will be. Asked once for each item at each width. */
  var estimate: T => Double = _ => rowHeight
  // the estimates by place, while the items and the width stay as they are (0 for one not asked yet)
  private var guesses: Array[Double] = new Array[Double](0)
  private def guessAt(i: Int): Double = {
    if (guesses.length < shown.length) guesses = new Array[Double](shown.length)
    if (guesses(i) <= 0.0) guesses(i) = math.max(1.0, estimate(shown(i)))
    guesses(i)
  }

  // the rows' tops worked out again from the first that may have moved (`staleFrom`), in place where the rows are as
  // many: the last row growing as a reply streams into it works out one top, not every row's
  private def retop(): Unit = {
    // (room for more kept past the end, so that rows added at the end take no new array each)
    val from = if (tops.length >= shown.length + 1) math.max(0, math.min(staleFrom, shown.length)) else 0
    if (tops.length < shown.length + 1) tops = new Array[Double](shown.length + 1)
    var i = from
    while (i < shown.length) {
      tops(i + 1) = tops(i) + heights.getOrElse(keyOf(shown(i)), guessAt(i))
      i += 1
    }
    topsStale = false
    staleFrom = Int.MaxValue
  }
  // the tops from row `i` on to be worked out again
  private def stale(i: Int): Unit = {
    topsStale = true
    staleFrom = math.min(staleFrom, math.max(0, i))
  }

  // ---- scrolling ----

  private def furthest: Double = math.max(0.0, total - size.height())
  override private[everyui] def barDown: Boolean = thumb.visible()

  // the rows following a finger, and gliding on once it lifts; and whether the press last put down caught a glide
  private val flick = new Flick((d: Double) => {
    val was = offset()
    scrollBy(d)
    offset() - was
  })
  // the rows given past their ends as they are dragged, or flicked into one, where the platform's own lists do so (an
  // iPhone's, an iPad's: `Stretch`), and how much further than the offset they are drawn
  private val stretch: Option[Stretch] =
    if (Stretch.on()) Some(new Stretch(() => size.height(), () => refresh(), v => flick.go(v))) else None
  private def pulled: Double = if (stretch.isEmpty) 0.0 else stretch.get.pulled
  stretch.foreach { s =>
    flick.edge = v => s.hit(v)
    Gliding.follow(node, flick, s)
  }
  private var caught = false

  /** A flick still carrying the rows on stops where it is: the app scrolling them itself, its newest row brought into
    * view, say. A row brought into view, the wheel and a press put down stop it already. */
  def stopFling(): Unit = flick.stop()

  /** Whether a flick is still carrying the rows on, after the finger that flicked them lifted. */
  def gliding: Boolean = flick.gliding

  /** Scrolled `delta` pixels on from where it is, from the place kept first where rows above it were just drawn at
    * heights of their own. A row whose place is still to be kept keeps it, moved by as far as this went: a flick or a
    * wheel turning as an earlier page of a chat comes in above would otherwise have the rows jump by however much
    * taller those drew than they were guessed. */
  def scrollBy(delta: Double): Unit = {
    // (before the place is kept, so that it is kept for the way it now goes. More than half the view at once is a
    // leap, a page by the keys, not a scroll the eye follows: placed as `scrollTop` places it)
    if (delta != 0.0) {
      scrolledAt = if (math.abs(delta) * 2.0 > size.height()) VirtualList.never else VirtualList.ticks()
      rising = delta < 0.0
    }
    settle()
    val anchor = held
    val part = heldPart
    val from = offset()
    scrollTop(from + delta)
    if (anchor.nonEmpty) {
      held = anchor.map { case (key, dy) => (key, dy - (offset() - from)) }
      heldPart = part
    }
  }
  // when it was last scrolled by a wheel, a finger or a glide (`scrollBy`), and whether that was up
  private var scrolledAt = VirtualList.never
  private var rising = false
  // whether it is being scrolled: by the last of them a moment ago, its next on the way
  private def beingScrolled: Boolean = VirtualList.ticks() - scrolledAt < VirtualList.scrollRest
  // whether a finger that went down on the rows is down still
  private var touched = false
  /** Whether the rows are under somebody's hand: a finger down on them, a glide, or a scroll a moment ago. */
  private[everyui] def inHand: Boolean = touched || flick.gliding || beingScrolled
  // what waits for the rows to be out of hand
  private var untilStill: Vector[() => Unit] = Vector.empty
  /** `change`, which makes a row taller or shorter, made now, or while the rows are in hand (`inHand`) once they no
    * longer are, with all that waited: nothing moves under the finger. */
  private[everyui] def whenStill(change: () => Unit): Unit =
    if (!inHand) change()
    else {
      untilStill = untilStill :+ change
      if (untilStill.length == 1) stillSoon()
    }
  private def stillSoon(): Unit = Platform.after(VirtualList.scrollRest / 1000.0, () => {
    if (takenApart) untilStill = Vector.empty
    else if (inHand) stillSoon()
    else {
      val due = untilStill
      untilStill = Vector.empty
      everyui.layout.LayoutPass.batch(due.foreach(f => f()))
    }
  })
  /** Whether it is being scrolled up (a wheel, a finger, a glide), what is above on its way into the view. */
  private[everyui] def scrollingUp: Boolean = rising && beingScrolled

  /** Scrolled `to` pixels down, within the rows. (Where the rows showed before some were drawn at heights of their own
    * is let go: they are to show from here now.) */
  def scrollTop(to: Double): Unit = {
    held = None
    heldPart = None
    aimed = None
    offset @= math.max(0.0, math.min(furthest, to))
  }

  /** Row `index` brought to `align` of the view: 0 at the top, 0.5 in the middle, 1 at the bottom, and kept there as
    * the rows around it draw at heights of their own, until the rows are scrolled some other way. `covered` is how much
    * of the view's top something drawn over the rows hides (a sticky header): the row is aligned in the rest. */
  def scrollTo(index: Int, align: Double = 0.0, covered: Double = 0.0): Unit = if (index >= 0 && index < count) {
    stopFling()
    val to = aimAt(index, align, covered)
    scrollTop(to)
    // (where the rows end before it could get there, the first that shows is kept instead, as ever)
    if (offset() == to) aimed = Some((keyAt(index), align, covered))
  }
  // where row `index` is at `align` of the view less the `covered` top
  private def aimAt(index: Int, align: Double, covered: Double): Double =
    top(index) - covered - (size.height() - covered - heightAt(index)) * align

  /** Scrolled the least that shows all of row `index`. */
  def reveal(index: Int): Unit = if (index >= 0 && index < count) {
    stopFling()
    // (the padding shown with the first and the last)
    val start = if (index == 0) 0.0 else top(index)
    val end = if (index == count - 1) rowsEnd else top(index) + heightAt(index)
    if (start < offset()) scrollTop(start)
    else if (end > offset() + size.height()) scrollTop(end - size.height())
  }

  // ---- the cursor and the selection ----

  /** The cursor onto row `index`, which is shown: with `extend`, the selection runs to it from the anchor; with `keep`,
    * only the cursor moves; else it is the one row chosen. On a list of one choice, it is always chosen. */
  def moveTo(index: Int, extend: Boolean = false, keep: Boolean = false): Unit = if (index >= 0 && index < count) {
    val key = keyAt(index)
    val multi = selection.multiple()
    if (multi && extend) {
      val from = selection.anchor().map(indexOf).filter(_ >= 0).getOrElse(math.max(0, currentAt))
      selectRange(from, index)
    }
    else if (!(multi && keep)) selection.only(key)
    current @= Some(key)
    reveal(index)
  }

  /** The rows from `from` to `to` chosen, and only those; the anchor stays at `from`. From a source, those of them that
    * are here and the two ends: a row between never loaded has no key to choose it by. */
  def selectRange(from: Int, to: Int): Unit = if (count > 0) {
    val a = math.max(0, math.min(from, to))
    val b = math.min(count - 1, math.max(from, to))
    var keys = Set.empty[String]
    source match {
      case Some(s) =>
        s.here.foreach { t =>
          val key = keyOf(t)
          val at = indexOf(key)
          if (at >= a && at <= b) keys += key
        }
        keys = keys + keyAt(a) + keyAt(b)
      case None =>
        var i = a
        while (i <= b) {
          keys += keyAt(i)
          i += 1
        }
    }
    selection.all @= false
    selection.keys @= keys
    selection.anchor @= Some(keyAt(math.max(0, math.min(count - 1, from))))
  }

  /** Every row chosen, where more than one may be: from a source, those not loaded among them (`Selection.all`). */
  def selectAll(): Unit = if (selection.multiple() && count > 0) {
    val anchor = selection.anchor()
    if (source.nonEmpty) selection.everything() else selection.keys @= shown.map(keyOf).toSet
    selection.anchor @= anchor.orElse(Some(keyAt(0)))
  }

  /** The cursor on `key`, which is chosen alone and scrolled into view. */
  def select(key: String): Unit = {
    val i = indexOf(key)
    if (i >= 0) moveTo(i)
  }

  /** Row `index` put among the chosen rows, or taken out of them, the others left as they are, with no modifier held:
    * what a row's checkbox does (an avatar standing for one, `ListRow.checks`). With `range`, every row from the anchor
    * to it is put in, as Shift with a checkbox does. The anchor and the cursor go to it. */
  def toggleRow(index: Int, range: Boolean = false): Unit = if (index >= 0 && index < count) {
    val key = keyAt(index)
    if (!selection.multiple()) selection.only(key)
    else {
      val from = if (range) selection.anchor().map(indexOf).filter(_ >= 0) else None
      from match {
        case Some(a) =>
          var keys = selection.keys()
          var i = math.min(a, index)
          while (i <= math.max(a, index)) {
            val k = keyAt(i)
            // (put in: in `keys`, or out of them where every row is chosen but those)
            if (!selection.contains(k)) keys = if (keys.contains(k)) keys - k else keys + k
            i += 1
          }
          selection.keys @= keys
          selection.anchor @= Some(key)
        case None => selection.toggle(key)
      }
    }
    current @= Some(key)
  }

  /** `item` in place of the item with its key, and only its row drawn again: the others keep what they show, and the
    * list's places and the scroll are kept as they are (a card's new state, a message marked read). `items` changes
    * with it. Whether an item had its key; nothing changes where none had, or over a `source`. */
  def replace(item: T): Boolean = source.isEmpty && {
    val key = keyOf(item)
    val i = indexes.getOrElse(key, -1)
    val base = items()
    val at = if (i < 0) -1 else if (standIn.isEmpty && i < base.length && keyOf(base(i)) == key) i
      else base.indexWhere(t => keyOf(t) == key)
    at >= 0 && {
      replacing = true
      try items @= base.updated(at, item) finally replacing = false
      if (i >= 0) {
        shown = shown.updated(i, item)
        if (i < guesses.length) guesses(i) = 0.0
        stale(i)
      }
      refresh()
      true
    }
  }

  /** Row `index` activated, as Enter or a double click does. */
  def activate(index: Int): Unit = if (index >= 0 && index < count) itemAt(index).foreach(t => activated @= t)

  /** The context menu asked for on row `index`, at `x`, `y`, the pointer's place (the row's start, where not given: the
    * keys asking), with the link the pointer is on in the row's words, where it is on one (`ListPoint.link`). */
  def menuAt(index: Int, x: Double = -1.0, y: Double = -1.0): Unit = if (index >= 0 && index < count) {
    val atX = if (x < 0.0) absoluteLeft + editStartOf(index) else x
    val atY = if (y < 0.0) absoluteTop + top(index) - offset() + heightAt(index) else y
    val link = if (x < 0.0) None else placed.get(index).flatMap(row => everyui.component.Link.under(row, x, y))
    itemAt(index).foreach(t => menu @= ListPoint(t, keyAt(index), atX, atY, x >= 0.0, link))
  }

  private def editStartOf(index: Int): Double = placed.get(index).map(_.editStart).getOrElse(listLook.inset)

  // ---- keys ----

  // the list's keys as commands (`VirtualList.keys`, its kind's, or a list built on it: a tree's, a transcript's)
  private var listKeys: ListKeys = new ListKeys(this, VirtualList.keys)
  /** What a list built on this one acts on with its keys (a tree, a transcript): the list, unless one says. */
  private[everyui] var host: AnyRef = this

  /** This list's keys as commands (`everyui.seam.Keys`): its kind's (`VirtualList.keys`, or those of the list it is
    * part of, `Tree.keys`) unless rebound, unbound or added to here. `list.keys.rebind("list.down", Chord("J"))`;
    * `list.keys(e)` is what they do with a press. */
  def keys: ListKeys = listKeys

  /** Keys answered before the list's own, as one function (the "legacy" command, which sees every press): the action
    * for a press, if it takes it. A command (`keys.add`) is the better way: rebindable, and listed. */
  def keys_=(f: KeyEvent => Option[() => Unit]): Unit = listKeys.legacy(f)

  /** This list's keys following `kind`'s: a list built on this one gives its own kind's keys as it is made. */
  private[everyui] def keysOfKind(kind: everyui.seam.Keys[VirtualList.KeyCtx]): Unit =
    listKeys = new ListKeys(this, kind)

  override def keysFor(e: KeyEvent): Option[() => Unit] =
    listKeys.find(e, new VirtualList.KeyCtx(this, e)).map(f => () => keyed(f))

  // its keys are its own alone: none for what is in a row (an app's button)
  override def keysWithin(e: KeyEvent): Option[() => Unit] = None

  override def keysListed: List[everyui.keymap.Command] =
    listKeys.listed(new VirtualList.KeyCtx(this, KeyEvent(Key.Other, ""))).filterNot(_.id == ListKeys.legacyId)

  // a letter jumps to the row it begins: not a command, typed
  override def keepsEvent(e: KeyEvent): Boolean = keysFor(e).nonEmpty || typing(e).nonEmpty

  private def typing(e: KeyEvent): Option[() => Unit] =
    if (count == 0 || blank || source.nonEmpty || e.key != Key.Other || e.name.length != 1 || e.ctrl || e.meta || e.alt)
      None
    else Some(() => typeAhead(e.name))

  private def primary(ctrl: Boolean, meta: Boolean): Boolean = if (Platform.commandKey()) meta else ctrl

  // (for the commands)
  private[list] def keysIdle: Boolean = count == 0 || blank
  private[list] def cursorAt: Int = currentAt
  private[list] def keyPage: Int = math.max(1, (size.height() / rowHeight).toInt - 1)
  private[list] def enterKey(): Unit = enterDown()

  // Enter activates as it is let go, so that held it can ask for the menu instead
  private var entering = false
  private var enterHeld = false
  private var enters = 0

  private def enterDown(): Unit = if (!entering) {
    entering = true
    enterHeld = false
    enters += 1
    val mine = enters
    val at = currentAt
    Platform.after(VirtualList.holdSeconds, () => if (entering && mine == enters && at == currentAt) {
      enterHeld = true
      menuAt(at)
    })
  }

  // whether the keys are moving the cursor now: its row's tip follows it then
  private var keying = false
  private def keyed(f: () => Unit): Unit = {
    keying = true
    try f() finally keying = false
  }
  // (a press given straight to the list: through the focus layer, a command runs where `keysFor` finds it)
  event.key.down.attach { e =>
    if (e.key != Key.Enter || !entering) keysFor(e).orElse(typing(e)).foreach(f => keyed(f))
  }
  event.key.up.attach { e =>
    if (e.key == Key.Enter && entering) {
      entering = false
      if (!enterHeld) activate(currentAt)
    }
  }
  focused.attach(on => if (!on) entering = false)

  // letters typed within a moment of each other are one word to find
  private var typed = ""
  private var typedAt = 0.0

  private def typeAhead(letter: String): Unit = {
    val now = Platform.ticks()
    typed = (if (now - typedAt > 800.0) "" else typed) + letter.toLowerCase
    typedAt = now
    val from = if (typed.length == 1) currentAt + 1 else math.max(0, currentAt)
    var i = 0
    var found = -1
    while (found < 0 && i < count) {
      val at = (from + i) % count
      if (labelOf(shown(at)).toLowerCase.startsWith(typed)) found = at
      i += 1
    }
    if (found >= 0) moveTo(found)
  }

  // ---- the pointer ----

  // the key of the row a hovering pointer is on, where the rows shade under it (`hoverShades`): followed over the
  // list, by the list's own pointer, so that no row listens for one (a row hearing presses took a finger's tap from the
  // list on Android); none once the pointer leaves, or a finger is put down
  private var hoverKey: Option[String] = None
  // where that pointer is, in the root's coordinates, so that the row under it is found again as the list scrolls
  private var hoverY: Option[Double] = None
  private var hoverHeard = false

  private def hoverTo(key: Option[String]): Unit = if (key != hoverKey) {
    hoverKey = key
    refresh()
  }

  private def heedHover(): Unit = if (!hoverHeard) {
    hoverHeard = true
    event.pointer.move.attach(e => if (hoverShades()) {
      hoverY = if (e.finger) None else Some(e.y)
      hoverTo(hoverY.flatMap(keyAtPoint))
    })
    event.pointer.leave.attach { _ =>
      hoverY = None
      hoverTo(None)
    }
    event.pointer.down.attach(e => if (e.finger) {
      hoverY = None
      hoverTo(None)
    })
  }

  // the key of the row at `y`, in the root's coordinates, where there is one
  private def keyAtPoint(y: Double): Option[String] = {
    val down = y - absoluteTop + offset()
    if (count == 0 || blank || down < 0.0 || down >= total) None
    else {
      val i = indexAt(down)
      if (i >= 0 && onRow(i, down)) Some(keyAt(i)) else None
    }
  }

  private var lastClick = -1
  private var lastClickAt = 0.0

  /** A click at `x`, `y` in the root's coordinates: the row under it, picked as the modifiers held say; `finger` is a
    * finger's tap (`PointerEvent.finger`), which activates it where `clickActivates` leaves it to each click. */
  private[everyui] def clickAt(x: Double, y: Double, held: Modifiers, finger: Boolean = false): Unit = {
    val down = y - absoluteTop + offset()
    if (down >= 0.0 && down < total && !blank && onRow(indexAt(down), down)) {
      val i = indexAt(down)
      val along = if (Direction.rtl()) absoluteLeft + size.width() - x else x - absoluteLeft
      if (!clicks(i, along)) press(i, held, finger)
    }
  }

  /** Row `index` clicked with `held` down, by a finger's tap where `tap`. */
  private[everyui] def press(index: Int, held: Modifiers, tap: Boolean = false): Unit = if (index >= 0 && index < count) {
    val key = keyAt(index)
    val multi = selection.multiple()
    val now = Platform.ticks()
    val double = lastClick == index && now - lastClickAt < VirtualList.doubleSeconds * 1000.0
    lastClick = index
    lastClickAt = if (double) 0.0 else now
    if (multi && held.shift) {
      val from = selection.anchor().map(indexOf).filter(_ >= 0).getOrElse(index)
      selectRange(from, index)
      current @= Some(key)
    }
    else if (multi && primary(held.ctrl, held.meta)) {
      selection.toggle(key)
      current @= Some(key)
    }
    else {
      moveTo(index)
      if (double || activates(tap)) activate(index)
    }
  }

  // whether a single click activates its row: as the app says, else a finger's tap, or any where there is no pointer
  private def activates(finger: Boolean): Boolean = clickActivates().getOrElse(finger || !Platform.pointerSupport())

  // a press on words that can be selected: the rows in the order they read, for the selection a drag makes
  event.pointer.down.attach(e => if (e.button == PointerEvent.PrimaryButton && Pointer.onText) inReadingOrder())
  // and before that, as a resting pointer moves over them: put in order on the press, the row pressed was out of the page
  // for a moment, and the browser made no click of the press (a click on a chat's message, once it had scrolled, did
  // not put the cursor there). By any mouse, not only where one is the main pointer: a touch laptop's, a headless
  // browser's; not a finger, whose moves are a scroll, and whose tap is judged where it went down
  if (Platform.selectsText())
    event.pointer.move.attach(e => if (shuffled && !e.finger) inReadingOrder())
  // (not the click a drag ends in)
  event.click.attach(e => if (!DragDrop.justEnded && !caught) clickAt(e.x, e.y, e.modifiers, e.finger))
  // the secondary button: the row under it chosen (unless it already is) where it is, which is in view, and its menu
  // asked for; the page's own menu shows unless something answered (Pointer.menuAnswered)
  event.pointer.menu.attach { e =>
    val down = e.y - absoluteTop + offset()
    if (down >= 0.0 && down < total && !blank && onRow(indexAt(down), down)) {
      val i = indexAt(down)
      if (!selection.contains(keyAt(i))) selection.only(keyAt(i))
      current @= Some(keyAt(i))
      val dialogs = everyui.component.Modal.opened
      menuAt(i, e.x, e.y)
      // a finger held where that put no menu up shows the row's tip instead (any hold, on a phone)
      val tip = holdTips().getOrElse(e.finger || (Platform.touchSupport() && !Platform.pointerSupport()))
      if (tip && everyui.component.Modal.opened == dialogs && !Pointer.menuAnswered) tips.heldOn(i)
    }
  }
  cursor @= "default"
  event.pointer.wheel.attach(wheeled)
  private def wheeled(e: PointerEvent): Unit = {
    stopFling()
    scrollBy(e.y * wheelSped(e))
  }
  /** The rows scrolled from `over` as well, which is drawn over them and is not in the list (a button in a corner, a header
    * across the top, which what holds the list puts beside it): the wheel turned over it scrolls them, where it went
    * nowhere, since a turn goes from what is under the pointer to what that is in; and so does a finger's drag that
    * begins on it. What in it hears a wheel itself and consumes the turn keeps it. Once for each. */
  def scrollsFrom(over: Component): Unit = {
    // (taken here: one of these in another is not to scroll them twice, nor the page the list is in with them)
    over.event.pointer.wheel.attach { e =>
      wheeled(e)
      e.consume()
    }
    over.node.setTouchScrolls(true)
    over.event.pointer.down.attach(e => if (e.finger && e.button == PointerEvent.PrimaryButton && !touched) {
      stopFling()
      fingerScroll(e.x, e.y)
    })
  }
  // a finger drags the rows along, one for one, each move from the last (so rows put in above while it drags, an
  // earlier page of a chat, do not move what is under it), and a flick carries on once it lifts, slowing as a phone's
  // own lists do. Whether it is a finger is each press's own (`PointerEvent.finger`), not the device's: a touch laptop,
  // a tablet with a trackpad and a browser's phone emulation have both, and a mouse there drags as a mouse does. Up and
  // down are the list's, never the page's: a page given them took the finger for its own pan a few pixels in, and the
  // list heard no more of it.
  node.setTouchScrolls(true)
  event.pointer.down.attach { e =>
    // a finger put down on rows still gliding stops them, and is no tap on the row under it; any press stops them
    caught = e.finger && (flick.gliding || stretch.exists(_.springing))
    stopFling()
    // (a row that can be dragged is held a moment first, and scrolls only once the finger moves: see below)
    if (e.finger && e.button == PointerEvent.PrimaryButton && !dragsRow(e)) fingerScroll(e.x, e.y)
  }

  // the rows following a finger that went down at `pressX`, `pressY`, and gliding on from how fast it went as it lifts;
  // once it has gone further from there than a tap may it is a scroll, whose lift taps no row. Up and down from its
  // first move, as a finger's drag always moved them, until the drag settles across (DragAxis): then the rows go back
  // to where the press found them, and sideways (`dragAcross`) is the drag's from then on, so a swipe across a code
  // block in a row scrolls the code and leaves the rows. `now` is a move the finger has made already.
  private def fingerScroll(pressX: Double, pressY: Double, now: Option[PointerEvent] = None): Unit = {
    var at = pressY
    var across = pressX
    val axis = new DragAxis(true)
    axis.down(pressX, pressY)
    flick.down(at)
    stretch.foreach(_.hold())
    def moved(m: PointerEvent): Unit = {
      val was = axis.across
      axis.move(m.x, m.y)
      if (ScrollPress.beyond(pressX, pressY, m.x, m.y)) ScrollPress.scrolled()
      if (!axis.across) {
        dragBy(at - m.y)
        at = m.y
        flick.at(at)
      }
      else {
        if (!was) {
          dragBy(at - pressY)
          at = pressY
        }
        if (m.x != across) dragAcross @= across - m.x
        across = m.x
      }
    }
    now.foreach(moved)
    touched = true
    Pointers.track(moved, _ => {
      touched = false
      if (stretch.exists(_.pulled != 0.0)) stretch.foreach(_.release(if (axis.across) 0.0 else flick.thrown))
      else if (!axis.across) flick.lift()
    })
  }
  // the rows dragged `by` on under a finger, and past an end by what they cannot go, where they give there
  private def dragBy(by: Double): Unit = stretch match {
    case None => scrollBy(by)
    case Some(s) =>
      val left = s.take(by)
      if (left != 0.0) {
        val to = offset() + left
        scrollBy(left)
        if (furthest > 0.5) s.more(if (to < 0.0) to else if (to > furthest) to - furthest else 0.0)
      }
  }
  thumb.event.pointer.down.attach(e => if (e.button == PointerEvent.PrimaryButton) {
    e.consume()
    val from = e.y
    val was = offset()
    val room = math.max(1.0, size.height() - thumb.size.height())
    Pointers.track(m => scrollTop(was + (m.y - from) * furthest / room), _ => ())
  })
  thumb.event.click.attach(_.consume())

  // ---- dragging and dropping ----

  /** Whether rows can be dragged out of this list with the pointer (never where a remote drives the app). */
  val draggable: Var[Boolean] = own(Var(false))
  /** Whether rows may land where a drop says: the app's rule, for each place the pointer passes. None may by default. */
  val accepts: Var[Drop => Boolean] = own(Var((_: Drop) => false))
  /** Rows dropped here, where `accepts` let them. */
  val dropped: Channel[Drop] = Channel[Drop]
  /** What a drag out of this list says it came from (`Drop.from`): a tree built on a list names itself. */
  var owner: Component = this
  /** Whether a row takes rows dropped into it (a folder), rather than only before or after it. */
  var holds: T => Boolean = _ => false
  /** How the rows being dragged are named beside the pointer. */
  val dragLabel: Var[Vector[T] => String] = own(Var((rows: Vector[T]) =>
    rows.headOption.map(labelOf).getOrElse("") + (if (rows.size > 1) "  +" + (rows.size - 1).toString else "")))
  /** Where a drop over this list would land now, if it may: the row's key and the place against it. */
  val dropHover: Var[Option[Drop]] = own(Var(None))

  private val dropLine = new Container {
    size.height @= 2.0
    backgroundColor := Theme.accent()
    visible @= false
  }
  private var pressedAt: Option[(Int, Double, Double)] = None

  // whether a press at `e` may drag a row out (not from words that can be selected, where a drag selects them)
  private def dragsRow(e: PointerEvent): Boolean = {
    val down = e.y - absoluteTop + offset()
    e.button == PointerEvent.PrimaryButton && draggable() && !Platform.remoteNavigation() && editing().isEmpty &&
      !Pointer.onText && down >= 0.0 && down < total - roomBelow
  }

  event.pointer.down.attach { e =>
    if (dragsRow(e)) {
      pressedAt = Some((indexAt(e.y - absoluteTop + offset()), e.x, e.y))
      val pressed = Platform.ticks()
      Pointers.track(m => pressedAt.foreach { case (i, x, y) =>
        if (DragDrop.dragging().nonEmpty) DragDrop.move(m.x, m.y)
        else if (math.abs(m.x - x) + math.abs(m.y - y) > VirtualList.dragStart) {
          // a finger drags a row only once held on it a moment, as a phone's lists have it; moved at once, it scrolls
          if (!e.finger || Platform.ticks() - pressed >= VirtualList.holdSeconds * 1000.0) startDrag(i, m.x, m.y)
          else {
            pressedAt = None
            fingerScroll(x, y, Some(m))
          }
        }
      }, u => {
        pressedAt = None
        DragDrop.end(u.x, u.y)
      })
    }
  }

  private def startDrag(index: Int, x: Double, y: Double): Unit = if (index < count) {
    val key = keyAt(index)
    if (!selection.contains(key)) moveTo(index)
    val rows = if (selection.contains(key)) selectedItems else itemAt(index).toVector
    if (rows.nonEmpty) DragDrop.begin(Dragged(owner, rows.map(keyOf).toList), dragLabel()(rows), x, y)
  }

  /** Where rows dragged to `x`, `y` would land, if `accepts` lets them (files from outside the app, `outside`). */
  private def dropFor(x: Double, y: Double, rows: Dragged, outside: Boolean = false): Option[Drop] = {
    val down = y - absoluteTop + offset()
    val drop = if (count == 0) Drop(rows.from, rows.keys, None, DropPosition.After, outside)
    else if (down >= total) Drop(rows.from, rows.keys, Some(keyAt(count - 1)), DropPosition.After, outside)
    else {
      val i = indexAt(down)
      val along = (down - top(i)) / math.max(1.0, heightAt(i))
      val place = if (itemAt(i).exists(holds)) {
        if (along < 0.25) DropPosition.Before else if (along > 0.75) DropPosition.After else DropPosition.Into
      } else if (along < 0.5) DropPosition.Before else DropPosition.After
      Drop(rows.from, rows.keys, Some(keyAt(i)), place, outside)
    }
    Some(drop).filter(d => accepts()(d))
  }

  /** Files dragged in from outside the app (a file manager, another app) taken into its rows, as its own rows' drags
    * are: while they are held the row under them is lit as `accepts` lets them land there (a `Drop` that is
    * `outside`, `from` the list, with no keys), and once let go `dropped` hears where, with the files. Nothing
    * where files cannot be dropped (`Files.droppable`). Once taken, always.
    *
    * {{{
    *   folders.takeFiles()
    *   folders.accepts @= (d => !d.outside || d.position == DropPosition.Into)
    *   folders.dropped.attach(d => if (d.outside) upload(d.files, d.target))
    * }}} */
  def takeFiles(): Unit = if (!takingFiles) {
    takingFiles = true
    val rows = Dragged(owner, Nil)
    Files.dropTargetAt(this) { over =>
      if (over.nonEmpty) hoverDrop(absoluteLeft + over.get.x, absoluteTop + over.get.y, rows, outside = true)
      else leaveDrop()
    } { landed =>
      val drop = dropFor(absoluteLeft + landed.at.x, absoluteTop + landed.at.y, rows, outside = true)
      leaveDrop()
      drop.foreach(d => dropped @= d.copy(files = landed.files))
    }
  }
  private var takingFiles = false

  private[list] def hoverDrop(x: Double, y: Double, rows: Dragged, outside: Boolean = false): Unit = {
    val drop = dropFor(x, y, rows, outside)
    if (dropHover() != drop) dropHover @= drop
    // near an end, the rows scroll under the pointer
    val edge = math.min(VirtualList.scrollEdge, size.height() / 4.0)
    val from = y - absoluteTop
    scrolling = if (from < edge) -(edge - from) / 2.0 else if (from > size.height() - edge) (from - size.height() + edge) / 2.0 else 0.0
    if (scrolling != 0.0 && !scrollRunning) {
      scrollRunning = true
      Platform.after(VirtualList.scrollTick, () => scrollOn())
    }
  }

  private var scrolling = 0.0
  private var scrollRunning = false

  private def scrollOn(): Unit = if (scrolling != 0.0 && DragDrop.hovering(this)) {
    scrollBy(scrolling)
    DragDrop.again()
    Platform.after(VirtualList.scrollTick, () => scrollOn())
  } else scrollRunning = false

  private[list] def leaveDrop(): Unit = {
    scrolling = 0.0
    if (dropHover().nonEmpty) dropHover @= None
  }

  private[list] def dropAt(x: Double, y: Double, rows: Dragged): Unit = {
    val drop = dropFor(x, y, rows)
    leaveDrop()
    drop.foreach(d => dropped @= d)
  }

  /** The chosen rows (else the one under the cursor) held to be put somewhere with `paste`: the keyboard's drag. */
  def cut(): Unit = {
    val keys = if (selection.keys().nonEmpty) selectedItems.map(keyOf).toList else current().toList
    DragDrop.held @= (if (keys.isEmpty) None else Some(Dragged(owner, keys)))
  }

  /** The rows `cut` (here or in another list) put against the row under the cursor: into it where it holds rows, else
    * after it, or where `position` says; if `accepts` lets them. Whether they went. */
  def paste(position: Option[DropPosition] = None): Boolean = DragDrop.held().exists { rows =>
    val target = current().filter(k => indexOf(k) >= 0)
    val place = position.getOrElse(target.flatMap(k => itemAt(indexOf(k))) match {
      case Some(t) if holds(t) => DropPosition.Into
      case _ => DropPosition.After
    })
    val drop = Drop(rows.from, rows.keys, target, place)
    val may = accepts()(drop)
    if (may) {
      DragDrop.held @= None
      dropped @= drop
    }
    may
  }

  private def placeDropLine(width: Double): Unit = dropHover() match {
    case Some(d) if d.position != DropPosition.Into =>
      val i = d.target.map(indexOf).getOrElse(-1)
      val y = if (i < 0) 0.0 else if (d.position == DropPosition.Before) top(i) else top(i) + heightAt(i)
      val start = if (i < 0) listLook.inset else placed.get(i).map(_.editStart).getOrElse(listLook.inset)
      dropLine.position.left @= ListRow.along(start, math.max(0.0, width - start - listLook.editAfter), width)
      dropLine.size.width @= math.max(0.0, width - start - listLook.editAfter)
      dropLine.position.top @= y - offset() - pulled - 1.0
      dropLine.visible @= true
    case _ => dropLine.visible @= false
  }

  // ---- the rows ----

  /** Every row made so far, those out of use (hidden) and those standing in for rows not come among them. */
  def rows: Vector[ListRow[T]] = {
    rowsNow()
    children().collect { case r: ListRow[T] @unchecked => r }
  }

  /** The row showing `key` made again from its item, now: for what it shows that comes from outside the item (a
    * status the app keeps elsewhere). A change to the item itself (a new value in `items`) redraws its row anyway. */
  def redecorate(key: String): Unit = {
    rowsNow()
    placed.values.filter(_.item().exists(t => keyOf(t) == key)).foreach(redraw)
  }

  /** Every row showing made again from its item (see `redecorate`). */
  def redecorateAll(): Unit = {
    rowsNow()
    placed.values.foreach(redraw)
  }

  private def redraw(row: ListRow[T]): Unit = {
    val was = row.item()
    row.item @= None
    row.item @= was
  }

  /** The row showing `index`, if it is made. */
  def rowAt(index: Int): Option[ListRow[T]] = {
    rowsNow()
    placed.get(index)
  }

  /** Every word in the rows made selected (`Component.selectable`), in the order they read, where the platform selects
    * text: those in view and the few made either side. */
  def selectText(): Unit = {
    // (the words of a very long message still being made, made first)
    everyui.component.Gradual.finishIn(this)
    inReadingOrder()
    node.selectText()
  }

  /** The rows put in the order they read among the list's nodes, where scrolling (a row leaving one end handed the item
    * arriving at the other) shuffled them: a platform selects text in the nodes' order, so a drag from one row to the
    * next took in the rows made out of sight as well. Only the rows' places change; nothing else moves.
    *
    * The order is made from the rows the children hold as they are read here (after a place still owed is made, which
    * can add rows), each once, the rows placed among them first: it is those rows in another order, never more, so
    * there is a row for every row's place it fills (the children read before the place was made had fewer places than
    * the rows, and a row held twice made fewer rows than places: both indexed past the order as the pointer moved). */
  private[everyui] def inReadingOrder(): Unit = {
    rowsNow()
    shuffled = false
    val all = children()
    var made = Vector.empty[ListRow[T]]
    var places = 0
    var i = 0
    while (i < all.size) {
      all(i) match {
        case r: ListRow[T] @unchecked =>
          places += 1
          if (!made.exists(_ eq r)) made = made :+ r
        case _ => ()
      }
      i += 1
    }
    val shown = placed.toVector.sortBy(_._1).map(_._2).filter(r => made.exists(_ eq r))
    val order = shown ++ made.filterNot(r => shown.exists(_ eq r))
    var same = places == order.size
    var at = 0
    i = 0
    while (same && i < all.size) {
      all(i) match {
        case r: ListRow[T] @unchecked =>
          same = r eq order(at)
          at += 1
        case _ => ()
      }
      i += 1
    }
    if (!same) {
      // (a place past the order is a second place of a row held twice: left out)
      var out = Vector.empty[Component]
      var next = 0
      i = 0
      while (i < all.size) {
        all(i) match {
          case _: ListRow[T] @unchecked =>
            if (next < order.size) out = out :+ order(next)
            next += 1
          case c => out = out :+ c
        }
        i += 1
      }
      children @= out
    }
  }

  // whether the row `take` last handed out was made for it, and is to join the list: one taken from those put away is
  // in it already, whether or not it has been told so (`parent`), which it is only once a change of the list's
  // children made while another is being placed is placed in turn: a list placed during its own children's change (a
  // row read as they changed) put a row made, put away and taken again in that time among them twice, and its rows
  // no longer matched their places (`inReadingOrder` indexed past them as the pointer moved)
  private var takenNew = false

  private def take(stand: Boolean): ListRow[T] = if (stand) spareStands match {
    case row :: rest =>
      takenNew = false
      spareStands = rest
      row
    case Nil =>
      takenNew = true
      new PlaceholderRow[T](placeholder().map(make => make()).getOrElse(new Container))
  } else spare match {
    case row :: rest =>
      takenNew = false
      spare = rest
      row
    case Nil =>
      takenNew = true
      val row = makeRow()
      if (ownHeights) row.size.height.attach(_ => note(row))
      row
  }

  // a row put away rests (`Activity`) until it is placed again: what it is handed meanwhile (no item, as here) is kept
  // and written once, as it shows, rather than written to a row the page has no box for (a workspace's switch wrote
  // hundreds of styles to rows put away)
  private def putAway(row: ListRow[T]): Unit = {
    row.visible @= false
    everyui.component.Activity.hide(row, everyui.component.RestCause.Hidden, true)
    row.item @= None
    if (row.standsIn) spareStands = row :: spareStands else spare = row :: spare
  }

  // the rows standing in let go, for another `placeholder`
  private def dropStands(): Unit = {
    val stood = placed.values.filter(_.standsIn).toList ++ spareStands
    placed = placed.filter { case (_, r) => !r.standsIn }
    spareStands = Nil
    if (stood.nonEmpty) {
      children @= children().filterNot(c => stood.exists(_ eq c))
      stood.foreach(_.dispose())
    }
  }

  // a row drawn at a height of its own: the rows after it move (the first that showed is noted first, as it was, for
  // `later` to keep it there: a row above it drawn taller or shorter must not move it)
  // `later` too, once the sizes asked for are all read (MeasuredFeature.settled): until then a row made for an item is a
  // step on the way, a message as tall as its padding with its words still to be read, and the list made more rows to
  // fill the room it seemed to leave. Kept there, not here: a row on its way to the height it had (a reply streaming
  // in, its line wrapped at the width it had until the width its new words measure is read) moved every row twice
  private def note(row: ListRow[T]): Unit = if (!everyui.component.feature.MeasuredFeature.settled) later()
    else if (moved(row)) later()

  // whether the row is drawn at a height other than the one kept for it
  private def moved(row: ListRow[T]): Boolean = {
    val h = row.size.height()
    h > 0.0 && row.item().exists(t => !heights.get(keyOf(t)).contains(h))
  }

  // the row's height kept, where it has one and it changed
  private def record(row: ListRow[T]): Boolean = {
    val h = row.size.height()
    h > 0.0 && row.item().exists { t =>
      val key = keyOf(t)
      !heights.get(key).contains(h) && {
        // the first that shows kept where it is, as it was before any row changed this turn: a row changing in view
        // (at or after it) keeps its top and grows or shrinks downward, one above the view moves nothing that shows,
        // and one below it nothing at all; where several change, the topmost in view is where the rows move from
        if (held.isEmpty) held = firstShowing()
        heights = heights.updated(key, h)
        stale(indexes.getOrElse(key, 0))
        true
      }
    }
  }

  /** The rows placed again: those that can be seen, handed their items, the rest put aside. */
  def refresh(): Unit = if (takenApart) ()
    else if (laying) again = true
    // at rest (a tab behind, a view set aside: `Activity`), placed once as it wakes (`woke`), not at each change
    // meanwhile: a workspace's kept conversations, set aside, placed their rows again at every switch
    else if (laid && (restsUnder != null || restState != null) && everyui.component.Activity.restsNow(this))
      everyui.component.Activity.oweLayout(this)
    // in a batch (`LayoutPass.batch`), placed once as it closes, with all the batch changed
    else if (everyui.layout.LayoutPass.holding) {
      if (aheadDue) aheadOwed = true
      if (!layOwed) {
        layOwed = true
        everyui.layout.LayoutPass.whenClosed(() => if (layOwed) {
          layOwed = false
          ahead(refresh())
        })
      }
    }
    else refreshNow()
  // placed now: once it is in the page (or the turn is over), or made where it is
  private def refreshNow(): Unit = if (laid && hiddenHere) {
      // hidden, by itself or what it is in (a Folders tree hidden where a workspace has none): placed as it shows, not
      // its rows put away and handed nothing, written to with no box to show them in
      if (!placeOnShow) {
        placeOnShow = true
        if (showWatch == null) showWatch = isActive.attach(on => if (on && placeOnShow) {
          placeOnShow = false
          refresh()
        })
      }
    }
    else if (!laid && !rooted) awaitRoot()
    else if (!node.onPage) {
      // out of the page (a view built before it is shown, on the web), the rows wait for the end of the turn, by which
      // an app has put it there: made in the page, their sizes are read in the turn's one batch, where out of it each
      // read laid the page out again (a chat's transcript of long answers took seconds). Still out of it then, they are
      // made where they are. The rows beyond the view asked for meanwhile (`makeAhead`) are made then too: without
      // them, the lay made none, asked for them again, and a list kept out of the page placed its rows every frame
      if (aheadDue) aheadOwed = true
      if (!offPage) {
        offPage = true
        Platform.afterTurn(() => {
          offPage = false
          ahead(lay())
        })
      }
    }
    else lay()
  private var offPage = false
  private var aheadOwed = false
  // a place waiting for it to show (`refreshNow`)
  private var placeOnShow = false
  private var showWatch: reactify.reaction.Reaction[Boolean] = null
  // whether it or anything it is in is hidden (`visible`), read without following anything
  private def hiddenHere: Boolean = {
    var at: Component = this
    var hidden = false
    while (!hidden && at != null) {
      hidden = !at.shownNow
      at = at.parent.get match {
        case Some(p) => p
        case None => null
      }
    }
    hidden
  }
  // a place waiting for the batch under way to close (`refresh`)
  private var layOwed = false
  /** The rows as the list stands now: a place still waiting for its batch to close is made at once, for what reads
    * them in the batch (a row to focus, to decorate). */
  private def rowsNow(): Unit = if (layOwed && !laying) {
    layOwed = false
    ahead(refreshNow())
  }
  // `f`, with the rows beyond the view made too where they were asked for while it waited (`makeAhead`)
  private def ahead(f: => Unit): Unit = if (!aheadOwed) f else {
    aheadOwed = false
    aheadDue = true
    try f finally aheadDue = false
  }
  override private[everyui] def woke(): Unit = refresh()

  // whether the rows have been placed once: until then, a list out of `ui` waits to be put in it (or for the end of
  // the turn) rather than making rows for each size it passes through as what it is in is made and bound (a chat's
  // view made its first screen of messages at its default size, at no width and again at the screen's)
  private var laid = false
  private var rootWatch: List[() => Unit] = Nil
  private def rooted: Boolean = {
    var at: Component = this
    while (at.parent.get.nonEmpty) at = at.parent.get.get
    at.isInstanceOf[everyui.WindowRoot]
  }
  // each of it and what it is in listened to for being put somewhere, until it is in `ui`: listened to again up the
  // new line as one is put in something that is not
  private def awaitRoot(): Unit = if (rootWatch.isEmpty) watchRoot()
  private def watchRoot(): Unit = {
    var at: Option[Component] = Some(this)
    while (at.nonEmpty) {
      val c = at.get
      val heard = c.parent.attach(_ => if (rooted) rootFound() else {
        unwatchRoot()
        watchRoot()
      })
      rootWatch = (() => c.parent.reactions -= heard) :: rootWatch
      at = c.parent.get
    }
    // (still out of it at the turn's end, they are made where they are; not those let go, made again only as it is put
    // back)
    val asked = rootWatch
    if (!heldBack) Platform.afterTurn(() => if (rootWatch eq asked) rootFound())
  }
  private def unwatchRoot(): Unit = {
    rootWatch.foreach(f => f())
    rootWatch = Nil
  }
  private def rootFound(): Unit = {
    unwatchRoot()
    laid = true
    heldBack = false
    refresh()
  }
  // whether its rows were let go (`letGo`) and wait to be put in `ui` to be made again
  private var heldBack = false

  /** Every row let go, taken apart, as a list out of sight a while lets them go (a transcript's, `Transcript.evictAfter`):
    * the heights they were drawn at are kept, so the scroll is where it was, and the rows are made again (a slice at a
    * time, where they are sliced) once it is in `ui` again, or as `prepare` asks. */
  def letGo(): Unit = if (!takenApart) {
    val all = placed.values.toList ++ spare ++ spareStands
    placed = Map.empty
    spare = Nil
    spareStands = Nil
    slicing = false
    if (all.nonEmpty) {
      // (each handed no item first, so what it hands back is handed back, not taken apart with it)
      all.foreach(_.item @= None)
      children @= children().filterNot(c => all.exists(_ eq c))
      all.foreach(_.dispose())
    }
    laid = false
    heldBack = true
  }

  /** Its rows made now, in `ui` or out of it (a view made ahead, off the screen, to be shown later): what waited to be
    * put in `ui` waits no longer. */
  def prepare(): Unit = if (!takenApart) {
    unwatchRoot()
    laid = true
    heldBack = false
    refresh()
  }

  /** How many rows it has made, shown or kept to be handed another item: for a spec. */
  private[everyui] def rowsMade: Int = {
    rowsNow()
    placed.size + spare.size + spareStands.size
  }
  onDispose(() => unwatchRoot())

  // (nothing once it is taken apart: a turn it waited for, as it was, made a screenful of rows again that nothing
  // would take apart)
  private def lay(): Unit = if (takenApart) () else if (laying) again = true else {
    laid = true
    laying = true
    // (a slice's time counted from the first placing of the turn, however many follow in it)
    if (sliced && !sliceOpen) {
      sliceOpen = true
      sliceFrom = Platform.ticks()
      handedNow = 0
      Platform.afterTurn(() => sliceOpen = false)
    }
    try {
      again = true
      var turns = 0
      while (again && turns < 4) {
        again = false
        turns += 1
        place()
      }
    } finally laying = false
    // where rows are sliced (`VirtualList.slice`, sizes read as they are asked for), the place is kept for the heights
    // found at once, before the frame is drawn, rather than on a turn of its own after it
    // (and where rows new over room kept have now drawn themselves, `roomWaits`: they take from it as tall as they are)
    if ((sliced || (roomWaits && !everyui.layout.LayoutPass.holding)) && waiting && !settling &&
      everyui.component.feature.MeasuredFeature.settled) {
      settling = true
      try settle() finally settling = false
    }
  }
  private var settling = false

  private def place(): Unit = {
    val height = size.height()
    val width = size.width()
    val pad = padding()
    val rowWidth = math.max(0.0, width - pad * 2.0)
    val searching = source.exists(_.searching())
    blank = searching && loadingView().nonEmpty
    // fewer beyond on a slower device (`everyui.perf.Quality`)
    val beyond = everyui.perf.Quality.overscan(overscan())
    val shownFirst = if (count == 0) 0 else indexAt(offset())
    val shownLast = if (count == 0) -1 else indexAt(offset() + height)
    val first = math.max(0, shownFirst - beyond)
    val near = if (count == 0) -1 else math.min(count - 1, shownLast + beyond)
    // where the rows are as tall as each draws and the sizes are read in a batch (a chat's messages, on the web), those
    // beyond the view not made yet are made after the next frame is drawn, so the rows that show are drawn first
    val later = ownHeights && Platform.measuresInBatches && !aheadDue
    // while it is scrolled, one row beyond the view a frame (`beyondNext`): an earlier page of a chat come in above had the
    // rows beyond the view's edge made at once, four long answers in one frame
    // (and as items come in above the rows, scrolled or not: on the web too, where those beyond the view are made after
    // the frame, one a frame then)
    val sparing = ownHeights && (if (Platform.measuresInBatches) aheadDue && tookAbove else beingScrolled || tookAbove)
    val pick = if (!sparing || beyondTaken) -1 else nextBeyond(first, shownFirst, shownLast, near)
    var owed = false
    // (the rows the source is to fetch are asked for even while the loading view hides them)
    val last = if (blank) -1 else near
    if (placed.exists { case (i, _) => i < first || i > last }) {
      shuffled = true
      placed.foreach { case (i, r) => if (i < first || i > last) putAway(r) }
      placed = placed.filter { case (i, _) => i >= first && i <= last }
    }
    var made: List[Component] = Nil
    val chosen = selection.keys()
    val everyRow = selection.all()
    val cursor = current()
    val lit = focused()
    val shown = lighting().lit(lit, focusShown())
    source.foreach(s => if (near >= first) s.showing(first, near))
    val stands = source.nonEmpty && placeholder().nonEmpty
    // a row not come stands in until it does, and the row then takes its place (and back, as rows are let go)
    var i = first
    var ahead = false
    while (i <= last) {
      val stand = stands && itemAt(i).isEmpty
      placed.get(i) match {
        case Some(r) if r.standsIn == stand => ()
        case None if later && (i < shownFirst || i > shownLast) => ahead = true
        case None if sparing && i != pick && (i < shownFirst || i > shownLast) => owed = true
        case other =>
          other.foreach(putAway)
          shuffled = true
          val r = take(stand)
          if (takenNew) made = r :: made
          placed = placed.updated(i, r)
      }
      i += 1
    }
    // the rows made join the list before they are handed their items, and are as wide as it and know their place
    // first: what they make for an item is then made in the page, as wide as it will be drawn (where the web reads its
    // sizes in one batch), rather than made and measured out of it at no width and made again
    if (made.nonEmpty) children ++= made.reverse
    if (ahead) makeAhead()
    if (sparing) {
      if (Platform.measuresInBatches) { if (owed) makeAhead() }
      else if (owed || made.nonEmpty || pick >= 0) beyondNext(owed)
    }
    if (!ahead && !owed) tookAbove = false
    // a whole screen to hand items to (the first, or one jumped to), where rows are sliced: made a slice at a time
    if (sliced && !slicing && shownLast >= shownFirst &&
      (shownFirst to shownLast).forall(k => placed.get(k).forall(r => r.item() != itemAt(k)))) slicing = true
    var deferred = false
    // (what a row makes for its item goes into the page with it: its sizes are read there, with the turn's batch)
    everyui.component.feature.MeasuredFeature.withBatch {
      val order = if (slicing) VirtualList.nearestFirst(first, shownFirst, shownLast, last, followsEnd())
        else Vector.empty[Int]
      var n = 0
      while (n <= last - first) {
        val at = if (slicing) order(n) else first + n
        n += 1
        placed.get(at).foreach { row =>
          val item = itemAt(at)
          val key = keyAt(at)
          val handed = row.item() != item
          // past the slice's time, a row handed a new item waits for the next frame (one is always made)
          if (slicing && handed && handedNow > 0 &&
            Platform.ticks() - sliceFrom > VirtualList.slice.get.getOrElse(0.0)) {
            putAway(row)
            placed = placed - at
            deferred = true
          } else {
            if (handed) handedNow += 1
            VirtualList.sized(row.size.width, rowWidth)
            VirtualList.placed(row.position.left, pad)
            if (row.index.get != at) row.index @= at
            if (handed) row.item @= item
            if (RowTips.has(row)) tips.watch(row)
            if (ownHeights) note(row)
            VirtualList.flag(row.selected, selectionShown() && (everyRow != chosen.contains(key)))
            VirtualList.flag(row.hovered, hoverShades() && hoverKey.contains(key))
            VirtualList.flag(row.current, cursor.contains(key))
            VirtualList.flag(row.active, lit)
            VirtualList.flag(row.cursorShown, shown)
            VirtualList.flag(row.inUse, item.exists(inUse()))
            VirtualList.flag(row.editing, editing().contains(key))
            if (row.drop.get.nonEmpty || dropHover().nonEmpty)
              row.drop @= dropHover().filter(_.target.contains(key)).map(_.position)
            if (sizedSource) VirtualList.sized(row.size.height, heightAt(at))
            else if (!ownHeights) VirtualList.sized(row.size.height, rowHeight)
            VirtualList.placed(row.position.top, top(at) - offset() - pulled)
            if (row.restState != null) everyui.component.Activity.hide(row, everyui.component.RestCause.Hidden, false)
            VirtualList.flag(row.visible, true)
          }
        }
      }
    }
    if (deferred) nextSlice() else slicing = false
    // the row under the cursor told to a screen reader as it moves, while the list has the focus
    if (!lit) toldRow = ""
    else cursor.foreach(k => if (k != toldRow) placed.values.find(_.current()).foreach { row =>
      toldRow = k
      node.setActiveRow(row.node, () => everyui.access.Access.toldOf(row))
    })
    placeEditor(width, height)
    placeDropLine(width)
    // near the end of the items, the app told, once for each count, to bring more
    if (source.isEmpty && height > 0.0 && count > 0 && count != toldNear &&
      offset() + height * (1.0 + nearEndScreens()) >= total - roomBelow) {
      toldNear = count
      nearEnd @= count
    }
    // the drop line and the thumb last, over the rows
    if (children().lastOption.forall(c => !(c eq thumb)))
      children @= children().filterNot(c => (c eq thumb) || (c eq dropLine)) :+ dropLine :+ thumb
    loadingView().foreach(_.visible @= blank)
    emptyView().foreach(_.visible @= count == 0 && !searching)
    val all = total
    // (not where the platform marks where the rows are itself: `RenderNode.setScrolled`)
    VirtualList.flag(thumb.visible, !blank && all > height + 0.5 && stretch.isEmpty)
    val length = math.max(24.0, height * height / math.max(1.0, all))
    VirtualList.sized(thumb.size.height, length)
    VirtualList.placed(thumb.position.left, if (Direction.rtl()) 2.0 else width - 8.0)
    VirtualList.placed(thumb.position.top, if (furthest <= 0.0) 0.0 else offset() / furthest * (height - length))
    node.setScrolled(offset() + pulled, furthest)
  }

  // the rows beyond the view made one a frame while it is scrolled (see `place`): whether this frame has made its one,
  // and whether more are wanted, on the frame after
  private var beyondTaken = false
  // whether items have come in above the rows, those of them beyond the view still to be made
  private var tookAbove = false
  private var beyondOwed = false
  private def beyondNext(owed: Boolean): Unit = {
    if (owed) beyondOwed = true
    if (!beyondTaken) {
      beyondTaken = true
      Platform.nextFrame(() => {
        beyondTaken = false
        if (beyondOwed) {
          beyondOwed = false
          refresh()
        }
      })
    }
  }
  // the row beyond the view to be made next, -1 where all are: the nearest the way it is scrolled, then the other way
  private def nextBeyond(first: Int, shownFirst: Int, shownLast: Int, last: Int): Int = {
    var before = shownFirst - 1
    while (before >= first && placed.contains(before)) before -= 1
    var after = shownLast + 1
    while (after <= last && placed.contains(after)) after += 1
    if (before >= first && (rising || after > last)) before else if (after <= last) after else -1
  }

  // the rows beyond the view still to be made (see `place`): after the next frame is drawn, and while they are made
  private var aheadWaiting = false
  private var aheadDue = false
  private def makeAhead(): Unit = if (!aheadWaiting) {
    aheadWaiting = true
    Platform.afterFirstPaint(() => {
      aheadWaiting = false
      if (!takenApart) {
        aheadDue = true
        try refresh() finally aheadDue = false
      }
    })
  }

  // rows made a slice at a time (`VirtualList.slice`): the first screen of a list as tall as its rows draw, nearest the
  // end it follows first, on platforms that read sizes as they are asked for, its rest in the frames after
  private def sliced: Boolean = ownHeights && !Platform.measuresInBatches && VirtualList.slice.get.nonEmpty
  private var slicing = false
  private var sliceFrom = 0.0
  private var handedNow = 0
  private var sliceWaiting = false
  private var sliceOpen = false
  // the next slice on the frame after the one that draws this: asked for from a frame's slice, the next frame; from
  // anything else (the tap that opened it), the frame after the next, which draws what was made so far
  private def nextSlice(): Unit = if (!sliceWaiting) {
    sliceWaiting = true
    val slice: () => Unit = () => {
      sliceWaiting = false
      sliceOpen = false
      inSlice = true
      try refresh() finally inSlice = false
    }
    if (inSlice) Platform.nextFrame(slice) else Platform.nextFrame(() => Platform.nextFrame(slice))
  }
  private var inSlice = false

  private var waiting = false
  // the place kept once the rows drawn at heights of their own are all in, before anything is drawn where the platform
  // can say (Platform.afterTurn): a page drew a frame with the rows moved by heights the place had not yet been kept
  // from, an earlier page of a chat coming in, before the place was kept in the next
  private def later(): Unit = if (!waiting) {
    waiting = true
    Platform.afterTurn(() => settle())
  }
  private def settle(): Unit = if (waiting) {
    waiting = false
    if (!everyui.component.feature.MeasuredFeature.settled && unsettled < VirtualList.settleTries) {
      // the turn's sizes are still to be read: after them
      unsettled += 1
      later()
    } else {
      unsettled = 0
      if (ownHeights) placed.values.foreach(r => if (!r.standsIn) record(r))
      val waited = roomWaits
      reckonRoom()
      // (nothing to place again where no row came out at another height: a row's height heard on its way to the
      // same again, a reply streaming in, placed every row again for nothing)
      if (!ownHeights || topsStale || held.nonEmpty || waited) {
        keepingPlace(())
        refresh()
      }
    }
  }
  private var unsettled = 0

  // the first row that shows and how far above the top it starts, unless the rows are at their very top
  // While it is scrolled up, the last row that starts in the view: the rows coming in are at its top, and one drawn
  // taller than it was guessed, or whose picture comes as it does, grows up out of the view rather than pushing down
  // everything already there, which is what is being read on the way
  private def firstShowing(): Option[(String, Double)] = if (count == 0 || offset() <= 0.0) None else {
    val i = if (scrollingUp && ownHeights) indexAt(offset() + math.max(0.0, size.height() - 1.0)) else indexAt(offset())
    Some((keyAt(i), top(i) - offset()))
  }
  private var held: Option[(String, Double)] = None
  // the part of the row `held` that is kept where it is, and how far down the row it was, where it is a part that is kept
  // rather than the row's top (`keepPart`)
  private var heldPart: Option[(Component, Double)] = None
  // the row `scrollTo` brought to a place of the view, and where (its `align`), while the rows are not scrolled since
  private var aimed: Option[(String, Double, Double)] = None

  /** `change` made with the first row that shows kept where it is, when it is still in the list: where it was before
    * rows were drawn at heights of their own, if they were since; or the row `scrollTo` brought into view, where it
    * was brought. */
  private def keepingPlace(change: => Unit, fromStart: Boolean = false): Unit = {
    val anchor = held.orElse(firstShowing())
    val part = heldPart
    held = None
    heldPart = None
    change
    if (ownHeights && topsStale) retop()
    // set once, where it ends up: whatever follows the scroll hears one move, not a step on the way (and a list kept by
    // key at its very start kept there, `rowsByKey`, whatever `scrollTo` aimed at, so an item put in at the top shows)
    val kept = if (followsEnd()) furthest else if (fromStart) 0.0
      else aimed.flatMap { case (key, align, covered) => Some(indexOf(key))
      .filter(_ >= 0).map(i => aimAt(i, align, covered)) }.orElse(anchor.flatMap { case (key, dy) =>
      Some(indexOf(key)).filter(_ >= 0).map(i => top(i) - dy + movedIn(i, part)) }).getOrElse(offset())
    offset @= math.max(0.0, math.min(furthest, kept))
  }

  /** `part`, which is in `row`, kept where it is in the view while what is over it in the row is drawn taller or shorter
    * than it was: called before that changes, the place is kept as the row's new height is taken (`settleNow`), or by
    * any scroll before then. A row whose place is to be kept already is kept as it was asked. What the list keeps
    * otherwise comes first, as ever: its end where it follows it (`followsEnd`), and a row `scrollTo` brought somewhere. */
  private[everyui] def keepPart(row: ListRow[?], part: Component): Unit = if (ownHeights && held.isEmpty) {
    val i = row.index.get
    if (i >= 0 && i < count && placed.get(i).exists(_ eq row)) inRow(row, part).foreach { down =>
      held = Some((keyAt(i), top(i) - offset()))
      heldPart = Some((part, down))
      later()
    }
  }
  // how far down `row` its part `part` starts, where it is in it
  private def inRow(row: Component, part: Component): Option[Double] = {
    var down = 0.0
    var at = part
    while (at != null && !(at eq row)) {
      down += at.position.top.get
      at = at.parent.get match {
        case Some(p) => p
        case None => null
      }
    }
    if (at == null) None else Some(down)
  }
  // how much further down row `i` the part kept in it is than it was
  private def movedIn(i: Int, part: Option[(Component, Double)]): Double = part match {
    case Some((c, was)) => placed.get(i).flatMap(row => inRow(row, c)).map(_ - was).getOrElse(0.0)
    case None => 0.0
  }

  /** The place kept for the heights rows were drawn at since it last was, now rather than at the turn's end, where every
    * size asked for has been read: before the frame this is made in is drawn. */
  private[everyui] def settleNow(): Unit = if (waiting && !settling && !laying && !takenApart &&
    !everyui.layout.LayoutPass.holding && everyui.component.feature.MeasuredFeature.settled) {
    settling = true
    try settle() finally settling = false
  }

  /** What shows of `row`, for what is made in it at most `wide` wide (`Sight`). */
  private[everyui] def sightOf(row: ListRow[?], wide: () => Double): everyui.component.Sight =
    new RowSight(this, row, wide)

  // ---- renaming in place ----

  /** The key of the row being named, if one is. */
  val editing: Var[Option[String]] = own(Var(None))
  /** What the app does with a name typed in a row: `None` when it has taken it (and changed its items to match), or a
    * message saying why not, shown under the field, which stays open. By default every name is taken, and nothing
    * changes. */
  val commit: Var[ListEdit[T] => everyui.async.Task[Option[String]]] =
    own(Var((_: ListEdit[T]) => everyui.async.Task.pure(None: Option[String])))
  /** Whether F2 renames the row under the cursor. */
  val renames: Var[Boolean] = own(Var(false))
  private var editor: Option[RowEditor] = None
  private var editorAt = -1

  /** Row `key`'s name typed in place: a field over its label, holding it, all chosen. Enter commits, Escape cancels,
    * leaving the field commits; the app's `commit` takes the name or says why not. Where the platform has no field of
    * its own (a Roku, an Apple TV), its keyboard asks for the name instead, and a refusal is toasted. */
  def edit(key: String, text: Option[String] = None): Unit = {
    val i = indexOf(key)
    if (i >= 0) {
      dropField()
      val initial = text.getOrElse(if (standIn.exists(p => keyOf(p._2) == key)) "" else itemAt(i).map(labelOf).getOrElse(""))
      current @= Some(key)
      reveal(i)
      if (!Platform.nativeInput()) Platform.editText("", initial, false, v => submit(None, v, false))
      else {
        val field = new RowEditor(initial)
        field.submitted.attach(v => submit(Some(field), v, false))
        field.left.attach(v => submit(Some(field), v, true))
        field.cancelled.attach(_ => if (editor.exists(_ eq field)) closeEditor(true))
        editor = Some(field)
        editing @= Some(key)
        children += field
        refresh()
        field.start()
      }
    }
  }

  /** A new row at `index`, `stand` standing in for the item until its name is typed (see `edit`): the app's `commit`
    * hears it with `created`, and adds the item itself; cancelled, the row goes. */
  def insertEditing(index: Int, stand: T): Unit = {
    closeEditor(false)
    standIn = Some((index, stand))
    reindex()
    edit(keyOf(stand), Some(""))
  }

  /** The name being typed let go, unchanged. */
  def cancelEdit(): Unit = closeEditor(focused() || editor.exists(_.focused()))

  private var committing = false

  private def submit(field: Option[RowEditor], text: String, left: Boolean): Unit =
    if (!committing && field.forall(f => editor.exists(_ eq f))) {
      val key = if (field.isEmpty) current() else editing()
      key.map(indexOf).filter(_ >= 0).foreach(i => itemAt(i).foreach { t =>
        val created = standIn.exists(p => keyOf(p._2) == keyAt(i))
        committing = true
        commit()(ListEdit(t, keyAt(i), i, text, created)).map { verdict =>
          committing = false
          if (field.forall(f => editor.exists(_ eq f))) verdict match {
            case None => closeEditor(!left)
            case Some(message) => field match {
              case Some(f) =>
                f.error @= message
                if (!left) f.start()
              case None => everyui.kit.Toast.show(message)
            }
          }
        }.start()
      })
    }

  // the field taken away, and the row it was over shown again
  private def dropField(): Unit = {
    val field = editor
    editor = None
    field.foreach { f =>
      f.stop()
      children -= f
      f.dispose()
    }
    if (editing().nonEmpty) editing @= None
  }

  private def closeEditor(refocus: Boolean): Unit = {
    dropField()
    if (standIn.nonEmpty) {
      standIn = None
      reindex()
    }
    if (refocus) focus()
  }

  private def placeEditor(width: Double, height: Double): Unit = editor.foreach { f =>
    val i = editing().map(indexOf).getOrElse(-1)
    if (i < 0) f.visible @= false
    else {
      val start = placed.get(i).map(_.editStart).getOrElse(listLook.inset) - listLook.editBefore
      val y = top(i) - offset() - pulled
      f.visible @= y + heightAt(i) > 0.0 && y < height
      f.position.left @= ListRow.along(start, width - start - listLook.editAfter, width)
      f.position.top @= y
      f.size.width @= width - start - listLook.editAfter
      f.size.height @= heightAt(i)
      f.above @= y + heightAt(i) * 2.5 > height
    }
  }

  // ---- editing (see `edit`) ----
  // a row put in for a new item while its name is being typed: where, and what stands for it
  private[list] var standIn: Option[(Int, T)] = None

  /** The items again, as they are now, with the cursor, the selection and the scroll kept by key. */
  def reindex(): Unit = if (source.nonEmpty) reread() else {
    val was = currentAt
    val before = shown
    val keyed = rowsByKey()
    keepingPlace({
      val base = items()
      shown = standIn match {
        case Some((at, t)) => base.patch(math.max(0, math.min(at, base.length)), Vector(t), 0)
        case None => base
      }
      // the items both lead with: a few changed after them (an entry added to a chat) are taken in place, the keys,
      // heights, guesses and tops of those before kept, so that an entry added to a long transcript costs that entry
      // (made again in one go after items with a key twice, whose places the keys kept in place no longer say)
      val same = VirtualList.leading(before, shown)
      if (!(keyed && twice) && before.length + shown.length - same * 2 <= VirtualList.inPlace) {
        var i = same
        while (i < before.length) {
          val key = keyOf(before(i))
          if (indexes.getOrElse(key, -1) == i) indexes = indexes - key
          i += 1
        }
        i = same
        while (i < shown.length) {
          indexes = indexes.updated(keyOf(shown(i)), i)
          i += 1
        }
        i = same
        while (i < before.length) {
          val key = keyOf(before(i))
          if (!indexes.contains(key)) heights = heights - key
          i += 1
        }
        guesses = VirtualList.resized(guesses, shown.length, same)
        tops = VirtualList.resized(tops, shown.length + 1, same + 1)
        if (ownHeights) stale(same)
      }
      else {
        // the guesses for the items both end with kept (a page of history before them all): asked of each item again, a
        // conversation of a thousand read every message it had not drawn for each page that came in above
        val ends = if (guesses.length < before.length) 0
          else VirtualList.trailing(before, shown, math.min(before.length, shown.length) - same)
        val kept = if (ends == 0) new Array[Double](0) else new Array[Double](shown.length)
        var g = 1
        while (g <= ends) {
          kept(shown.length - g) = guesses(before.length - g)
          g += 1
        }
        // made in one go: a Roku's map copies itself for each key added, and 5000 rows added a key at a time took
        // minutes
        indexes = (0 until shown.length).toVector.map(i => keyOf(shown(i)) -> i).toMap
        // and the heights of items gone let go: a transcript switched between conversations kept every message it had
        // drawn
        if (heights.nonEmpty) heights = heights.filter { case (k, _) => indexes.contains(k) }
        if (ownHeights) stale(0)
        guesses = kept
      }
      roomed()
      // with rows kept by key, a key held twice (one place in `indexes` for two items) told once, and the rows handed
      // out by place this time (where none is, the places kept in place from items that had one made again)
      twice = false
      if (keyed && indexes.size != shown.length) {
        VirtualList.twiceIn(shown, keyOf) match {
          case Some(key) =>
            twice = true
            if (!toldTwice) {
              toldTwice = true
              everyui.error.Errors.report("VirtualList.rowsByKey", "the key \"" + key + "\" is held by more than one " +
                "item: the rows are handed out by place while it is")
            }
          case None => indexes = (0 until shown.length).toVector.map(i => keyOf(shown(i)) -> i).toMap
        }
      }
      // items put in before the rows made, all of them moved on by as many (an earlier page of a chat): each row
      // keeps its item at its new place, where each was handed the item now at its own and made again (a message's
      // words being selected by a drag were made again under the pointer, and the selection went). Items moved any
      // other way are handed to the rows at their places, as before, unless the rows are kept by key (`rowsByKey`).
      if (placed.nonEmpty && same < before.length) {
        if (keyed && !twice) rekey()
        else {
          val shifts = placed.toList.map { case (i, r) =>
            r.item().map(keyOf).flatMap(indexes.get).map(_ - i).getOrElse(0)
          }
          val by = shifts.head
          if (by != 0 && shifts.forall(_ == by)) placed = placed.map { case (i, r) => (i + by, r) }
          if (by > 0) tookAbove = true
        }
      }
    }, fromStart = keyed && offset() <= 0.0)
    // (with rows kept by key, a cursor on a chosen row that goes takes the choice with it, where nothing else chosen
    // stays)
    val choiceGoes = keyed && current().exists(k => !indexes.contains(k) && selection.contains(k))
    selection.keep(k => indexes.contains(k))
    current() match {
      // the row under the cursor gone, the cursor goes to what took its place: the first after it still here, else the
      // last before it
      case Some(key) if !indexes.contains(key) =>
        // (one new in its place, a row renamed, is what took it)
        val had = if (was >= 0 && was < count) before.map(keyOf).toSet else Set.empty[String]
        val renamed = if (was >= 0 && was < count && !had.contains(keyAt(was))) Some(keyAt(was)) else None
        val after = before.drop(math.max(0, was)).find(t => indexes.contains(keyOf(t))).map(keyOf)
        val earlier = before.take(math.max(0, was)).reverse.find(t => indexes.contains(keyOf(t))).map(keyOf)
        current @= renamed.orElse(after).orElse(earlier).orElse(if (count == 0) None else Some(keyAt(math.max(0, math.min(was, count - 1)))))
        if (!selection.multiple() || (choiceGoes && selection.isEmpty)) current().foreach(k => selection.only(k))
      case _ => ()
    }
    currentAt = current().flatMap(indexes.get).getOrElse(-1)
    refresh()
  }

  // whether the items last taken in had a key twice, with rows kept by key (`rowsByKey`), and whether that was told
  private var twice = false
  private var toldTwice = false

  // the rows kept with their items (`rowsByKey`): each row moved to its item's new place, untouched, and one whose item
  // is gone (or that has none) put away; the places of the items new are given rows by `place`, from those put away
  // first. Only `placed` changes here: a row moved is placed (its top) and handed its item, where it changed, there.
  private def rekey(): Unit = {
    var next = Map.empty[Int, ListRow[T]]
    var moved = false
    placed.foreach { case (i, r) =>
      val j = r.item().map(keyOf).flatMap(indexes.get).getOrElse(-1)
      if (j >= 0 && !next.contains(j)) {
        if (j != i) moved = true
        next = next.updated(j, r)
      } else {
        putAway(r)
        moved = true
      }
    }
    if (moved) shuffled = true
    placed = next
  }

  // a source's rows again: the cursor and the chosen keys that stood for places moved onto the rows come there, and the
  // cursor on a row no longer known (let go by the source) kept at its place
  private def reread(): Unit = {
    val was = currentAt
    keepingPlace(())
    val chosen = selection.keys()
    if (chosen.nonEmpty) {
      val moved = chosen.map { k =>
        val i = indexOf(k)
        if (i >= 0) keyAt(i) else k
      }
      if (moved != chosen) selection.keys @= moved
    }
    current().foreach { key =>
      val i = indexOf(key)
      if (i >= 0 && keyAt(i) != key) current @= Some(keyAt(i))
      else if (i < 0 && was >= 0 && count > 0) current @= Some(keyAt(math.min(was, count - 1)))
    }
    currentAt = current().map(indexOf).getOrElse(-1)
    refresh()
  }

  editing.attach(_ => refresh())
  inUse.attach(_ => refresh())
  current.attach { c =>
    currentAt = c.map(indexOf).getOrElse(-1)
    refresh()
    tips.cursor(keying)
  }
  // arriving, the focus lands on the row it left, else the first chosen, else the first
  focused.attach { on =>
    if (on && current().isEmpty && count > 0) {
      current @= selection.keys().headOption.filter(k => indexOf(k) >= 0).orElse(Some(keyAt(0)))
      if (!selection.multiple()) current().foreach(k => selection.only(k))
    }
    refresh()
    // (arriving by the keys, not the pointer)
    tips.cursor(!Pointer.recent)
  }
  // the cursor drawn as the keys come to move the focus, and no longer once a pointer is put down (Focus.visible)
  if (!Platform.remoteNavigation()) focusShown.attach(_ => refresh())
  lighting.attach(_ => refresh())
  items.attach(_ => if (!replacing) reindex())
  source.foreach(s => follow(s.changed, (_: Unit) => reindex()))
  follow(Direction.rtl, (_: Boolean) => refresh())
  selection.keys.attach(_ => refresh())
  selection.all.attach(_ => refresh())
  selectionShown.attach(_ => refresh())
  hoverShades.attach { on =>
    if (on) heedHover()
    refresh()
  }
  offset.attach { _ =>
    trimRoom()
    if (hoverShades()) hoverY.foreach(y => hoverKey = keyAtPoint(y))
    refresh()
    tips.scrolled()
  }
  onDispose(() => tips.hide())
  size.width.attach { _ =>
    // (room kept for a row as tall as it was at the width before)
    letRoomGo()
    // (an estimate is for a width: the rows above are guessed again with the first that shows kept where it is, or the
    // end, at once, before the rows are placed for the width)
    if (ownHeights && guesses.length > 0) keepingPlace {
      guesses = new Array[Double](0)
      stale(0)
    }
    clip()
  }
  size.height.attach { _ =>
    clip()
    offset @= (if (followsEnd()) furthest else math.max(0.0, math.min(furthest, offset())))
  }
  followsEnd.attach(on => if (on) offset @= furthest)
  private def clip(): Unit = {
    clipTo(size.width(), size.height())
    refresh()
  }

  children ++= List(dropLine, thumb)
  // the loading and empty views, in the middle of the list's box, under the drop line and the thumb
  private var views: List[Component] = Nil
  private def showViews(): Unit = {
    val now = loadingView().toList ++ emptyView().toList
    now.foreach { v =>
      v.visible @= false
      v.position.left := math.max(0.0, (size.width() - v.size.width()) / 2.0)
      v.position.top := math.max(0.0, (size.height() - v.size.height()) / 2.0)
    }
    children @= children().filterNot(c => views.exists(_ eq c) || (c eq dropLine) || (c eq thumb)) ++ now ++
      List(dropLine, thumb)
    views = now
    refresh()
  }
  loadingView.attach(_ => showViews())
  emptyView.attach(_ => showViews())
  placeholder.attach { _ =>
    dropStands()
    refresh()
  }
  dropHover.attach(_ => refresh())
  gap.attach(_ => refresh())
  padding.attach(_ => refresh())
  clip()
  reindex()
}

object VirtualList {
  // a row's property written only where it changes (a size once it has been set): a list placing its rows again as
  // the last grows, a reply streaming into it, wrote every property of every row each time, each write a value made
  // and heard, where almost none had changed
  private[list] def flag(v: Var[Boolean], b: Boolean): Unit = if (v.get != b) v @= b
  private[list] def placed(v: Var[Double], d: Double): Unit = if (v.get != d) v @= d
  private[list] def sized(v: Var[Double], d: Double): Unit = v match {
    case s: everyui.component.types.SizeProperty if !s.explicit => s @= d
    case _ => if (v.get != d) v @= d
  }

  /** What a list's key commands act on: the list, and the press (whose modifiers some read: the primary modifier moves
    * the cursor without choosing). A list built on one (a tree) is its `host`. */
  final class KeyCtx(val list: VirtualList[?], val event: KeyEvent) {
    /** What the list is part of, which a kind built on lists acts on (a `Tree`, a `Transcript`): the list, alone. */
    def host: AnyRef = list.host
  }

  // a command of a list kind: its words by key (`Words`), its chords written out ("Shift+ArrowDown")
  private[everyui] def command(id: String, word: String, chords: String*)(
    run: KeyCtx => Option[() => Unit]): KeyCommand[KeyCtx] =
    new KeyCommand[KeyCtx](id, () => Words(word), chords.toList.map(Chord.parse), run)

  // the cursor moved to `to` (where it is somewhere to go), choosing as it goes where `extend`, and with the primary
  // modifier held, moving alone
  private def moving(c: KeyCtx, to: Int, extend: Boolean): Option[() => Unit] =
    if (c.list.keysIdle) None else Some(() => c.list.moveTo(to, extend, c.event.primary))

  private def up(c: KeyCtx, extend: Boolean): Option[() => Unit] = {
    val at = c.list.cursorAt
    if (c.list.keysIdle || at == 0) None
    else if (at < 0) Some(() => c.list.moveTo(0))
    else moving(c, at - 1, extend)
  }

  private def down(c: KeyCtx, extend: Boolean): Option[() => Unit] = {
    val at = c.list.cursorAt
    if (c.list.keysIdle || at >= c.list.count - 1) None else moving(c, at + 1, extend)
  }

  private def page(c: KeyCtx, by: Int, extend: Boolean): Option[() => Unit] =
    moving(c, math.max(0, math.min(c.list.count - 1, c.list.cursorAt + by * c.list.keyPage)), extend)

  // the row under the cursor, for a command on it
  private def onRow(c: KeyCtx)(f: Int => Unit): Option[() => Unit] = {
    val at = c.list.cursorAt
    if (c.list.keysIdle || at < 0) None else Some(() => f(at))
  }

  /** Every list's keys (`everyui.seam.Keys`), and so a tree's, a log's and a transcript's under theirs: the arrows,
    * Page Up and Down, Home and End move the cursor ("list.down"; with Shift, "list.extendDown", choosing as it
    * goes; with the primary modifier held, moving it alone), Enter activates the row ("list.activate"; held, its
    * menu), Primary+Space chooses or unchooses it ("list.toggle"), F2 renames it ("list.rename"), the menu key or
    * Shift+F10 opens its menu ("list.menu"), Primary+A chooses every row ("list.selectAll"). A letter jumps to the next
    * row it begins, typed rather than a command. */
  val keys: Keys[KeyCtx] = Keys[KeyCtx](
    command("list.up", "keys.up", "ArrowUp", "Primary+ArrowUp")(c => up(c, extend = false)),
    command("list.extendUp", "keys.extendUp", "Shift+ArrowUp", "Primary+Shift+ArrowUp")(c => up(c, extend = true)),
    command("list.down", "keys.down", "ArrowDown", "Primary+ArrowDown")(c => down(c, extend = false)),
    command("list.extendDown", "keys.extendDown", "Shift+ArrowDown", "Primary+Shift+ArrowDown")(
      c => down(c, extend = true)),
    command("list.pageUp", "keys.pageUp", "PageUp", "Primary+PageUp")(c => page(c, -1, extend = false)),
    command("list.extendPageUp", "keys.extendPageUp", "Shift+PageUp", "Primary+Shift+PageUp")(
      c => page(c, -1, extend = true)),
    command("list.pageDown", "keys.pageDown", "PageDown", "Primary+PageDown")(c => page(c, 1, extend = false)),
    command("list.extendPageDown", "keys.extendPageDown", "Shift+PageDown", "Primary+Shift+PageDown")(
      c => page(c, 1, extend = true)),
    command("list.activate", "keys.activate", "Enter", "Shift+Enter", "Primary+Enter")(c =>
      onRow(c)(_ => c.list.enterKey())),
    command("list.toggle", "keys.toggle", "Primary+Space", "Primary+Shift+Space")(c =>
      if (c.list.selection.multiple()) onRow(c)(at => c.list.selection.toggle(c.list.keyAt(at))) else None),
    command("list.rename", "keys.rename", "F2")(c =>
      if (c.list.renames()) onRow(c)(at => c.list.edit(c.list.keyAt(at))) else None),
    command("list.menu", "keys.menu", "ContextMenu", "Shift+F10")(c => onRow(c)(at => c.list.menuAt(at))),
    command("list.first", "keys.first", "Home", "Primary+Home")(c => moving(c, 0, extend = false)),
    command("list.extendFirst", "keys.extendFirst", "Shift+Home", "Primary+Shift+Home")(c => moving(c, 0, extend = true)),
    command("list.last", "keys.last", "End", "Primary+End")(c => moving(c, c.list.count - 1, extend = false)),
    command("list.extendLast", "keys.extendLast", "Shift+End", "Primary+Shift+End")(
      c => moving(c, c.list.count - 1, extend = true)),
    command("list.selectAll", "selectAll", "Primary+A", "Primary+Shift+A")(c =>
      if (c.list.keysIdle || !c.list.selection.multiple()) None else Some(() => c.list.selectAll())))

  /** A row's height unless the list says. */
  val rowHeight: Double = 28.0

  object defaults {
    /** The sizes every list and its plain rows are drawn at (`ListLook`): EveryUI's own under the app's tokens,
      * followed as they change, until the app gives its own. */
    val look: Policy[ListLook] = new Policy(ListLook.fromTokens)
  }

  /** How long OK is held before it asks for the menu, in seconds. */
  val holdSeconds: Double = 0.5
  /** How close two clicks come to be a double click, in seconds. */
  val doubleSeconds: Double = 0.45
  /** How far the pointer moves, held down on a row, before it is dragging it. */
  val dragStart: Double = 6.0
  /** How near an end a drag scrolls the rows, and how often, in seconds. */
  val scrollEdge: Double = 28.0
  val scrollTick: Double = 0.03
  // how many turns a list waits for the sizes asked for to be read before it takes its rows' heights as they are
  private[list] val settleTries: Int = 8
  /** How long after a turn of the wheel, a finger's move or a glide's step a list counts as still being scrolled, in
    * milliseconds: longer than between the eighths of a notch turned slowly. */
  private[list] val scrollRest: Double = 400.0
  // when a list was last scrolled that never was, on that clock
  private[list] val never: Double = -1000000000.0
  /** The clock that is told by: `Platform.ticks`, which a spec may set. */
  private[everyui] var ticks: () => Double = () => Platform.ticks()
  // how many items may change after those two lists lead with for the rest to be kept as they were (`reindex`); more
  // (a conversation switched, a page of history) and all of it is made again in one go
  private[list] val inPlace: Int = 16

  /** How many items `a` and `b` start with in common. */
  private[everyui] def leading[T](a: Vector[T], b: Vector[T]): Int = {
    val n = math.min(a.length, b.length)
    var k = 0
    while (k < n && a(k) == b(k)) k += 1
    k
  }

  /** How many items, at most `most`, `a` and `b` end with in common. */
  private[everyui] def trailing[T](a: Vector[T], b: Vector[T], most: Int): Int = {
    var k = 0
    while (k < most && a(a.length - 1 - k) == b(b.length - 1 - k)) k += 1
    k
  }

  /** The first key (`keyOf`) held by more than one of `items`, if one is. */
  private[list] def twiceIn[T](items: Vector[T], keyOf: T => String): Option[String] = {
    var seen = Set.empty[String]
    var found: Option[String] = None
    var i = 0
    while (found.isEmpty && i < items.length) {
      val key = keyOf(items(i))
      if (seen.contains(key)) found = Some(key) else seen = seen + key
      i += 1
    }
    found
  }

  /** `a` with room for `length`, its first `keep` kept and the rest to `length` 0: `a` itself where it has the room,
    * else half as long again, so that rows added one at a time take a new array now and then, not each time. */
  private[list] def resized(a: Array[Double], length: Int, keep: Int): Array[Double] = {
    val out = if (a.length >= length) a else new Array[Double](math.max(length, a.length + a.length / 2))
    val kept = math.min(keep, math.min(a.length, length))
    var i = 0
    while (i < length) {
      if (i >= kept) out(i) = 0.0
      else if (!(out eq a)) out(i) = a(i)
      i += 1
    }
    out
  }

  /** How long, in milliseconds, a list whose rows are as tall as each draws (`measuredRows`: a chat's transcript) spends
    * on a frame making a whole screen of rows (its first, or one it jumps to), where the platform reads sizes as they
    * are asked for: the rows nearest the end it follows (the bottom of a transcript) first, the screen drawn with those
    * that were made, and the rest in the frames after, the end held where it is as they come. At least one row is made
    * a frame, however long it takes. None makes a whole screen at once. 8 ms on Android, where a long conversation's
    * first screen held the main thread for a tenth of a second and more; None elsewhere (the web makes the rows beyond
    * the view after the first frame on its own). An app may set it for every list. */
  val slice: Var[Option[Double]] = Var(if (Platform.kind == everyui.PlatformKind.Android) Some(8.0) else None)

  /** The places `first` to `last` in the order a sliced screen makes them: those shown (`shownFirst` to `shownLast`)
    * from the end the list follows (the last, `fromEnd`) or from the first, then those after, then those before, each
    * nearest the view first. */
  private[list] def nearestFirst(first: Int, shownFirst: Int, shownLast: Int, last: Int, fromEnd: Boolean): Vector[Int] = {
    var out = Vector.empty[Int]
    var i = 0
    while (i <= shownLast - shownFirst) {
      out = out :+ (if (fromEnd) shownLast - i else shownFirst + i)
      i += 1
    }
    var after = shownLast + 1
    while (after <= last) {
      out = out :+ after
      after += 1
    }
    var before = shownFirst - 1
    while (before >= first) {
      out = out :+ before
      before -= 1
    }
    out
  }

  /** A list of text rows: each item's label, dressed as `decorate` says. */
  def text[T](items: Var[Vector[T]], key: T => String, label: T => String,
              decorate: T => Decoration = (_: T) => Decoration.plain,
              rowHeight: Double = VirtualList.defaults.look().rowHeight): VirtualList[T] =
    new VirtualList[T](items, key, label, rowHeight)(() => new TextRow[T](label, decorate))

  /** A row still to come, as `placeholder` draws it by default: a faint bar where its words will be. */
  def blank(): Component = new Container {
    // its bar's height and inset (`ListLook`), read as it is made
    private val blankLook = VirtualList.defaults.look()
    private val bar = new Container {
      size.height @= blankLook.placeholderBar
      radius @= blankLook.placeholderBar / 2.0
      backgroundColor := Theme.muted().withAlpha(0.18)
    }
    bar.size.width := math.max(0.0, math.min(240.0, size.width() * 0.4))
    bar.position.left := ListRow.along(blankLook.inset, bar.size.width(), size.width())
    bar.position.top := (size.height() - blankLook.placeholderBar) / 2.0
    children += bar
  }

  /** A spinner in the theme's accent, for `loadingView`. */
  def loading(): Component = new everyui.kit.Spinner(Theme.density().of(28.0), () => Theme.accent())

  /** `words` (by default "No results" in the language in use, `Words("noResults")`, which an app may reword with
    * `Words.add`), muted, for `emptyView`. */
  def empty(words: => String = everyui.i18n.Words("noResults")): Component =
    everyui.component.TextView.bound(words, Theme.typeScale().size(Theme.typeScale().body, 14.0), Theme.muted())
}

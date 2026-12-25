package everyui.list

import everyui.component.{Component, Container, ImageView}
import everyui.event.Key
import everyui.i18n.Direction
import everyui.layout.{Layout, MasonryPlaces, Neighbours}
import everyui.perf.Quality
import everyui.render.Platform
import everyui.theme.Theme
import reactify.*

/** Cards of different heights in columns, as a `MasonryLayout` places them, each made only as it comes near the view: a
  * picker of hundreds of pictures, a board of thousands of cards. `height` says how tall an item's card is in a column
  * of a width (a picture of known shape: the width by its height over its width), so every card's place is known
  * before any is made, and the scroll is as long as it will be from the first. As many columns as `columns` says for the
  * width (`GridColumns.adaptive`: as many as fit at a least width), `gap` apart across and down, the first at the start
  * of the reading direction.
  *
  * A card is made by `cell` once the view comes within `ahead` views of it, and given its column's width and its height
  * (what it holds follows its `size`). It scrolls with whatever it is in, as a `LazyColumn` does: the nearest
  * ScrollContainer scrolling up and down, or the screen. Give it a width; it is as tall as its longest column. As its
  * width changes the made cards stay and are given their new sizes and places, and the first card that starts in the
  * view stays where it is on the screen.
  *
  * Appending to `cells` moves nothing placed before. Left and Right move the focus along the items' order, Up and Down
  * to the card above or below in the same column, making it first where it is not made yet. `nearEnd` asks for more as
  * the end comes near. Each item's key (`keyOf`) should be its own, as a `LazyRail`'s.
  *
  * {{{
  *   val grid = new VirtualMasonry(found, (g: Gif) => g.id, GridColumns.adaptive(160.0), 8.0)(
  *     (g, w) => w * g.height / g.width)(g => new GifCard(g))
  *   grid.size.width := page.size.width()
  *   grid.nearEnd.attach(_ => more())
  * }}} */
class VirtualMasonry[T](val cells: Var[Vector[T]], val keyOf: T => String, val columns: GridColumns,
                        val gap: Double = Theme.density().of(16.0))
                       (height: (T, Double) => Double)(cell: T => Component) extends Container {
  override def kind: String = "VirtualMasonry"

  /** How far beyond each end of the view cards are made, in views: a half at Full, a quarter at Reduced and a tenth at
    * Minimal (`LazyColumn.ahead`). */
  val ahead: Var[Double] = own(Var(0.5))
  /** How far beyond each end of the view, in views, a made card is taken apart, to be made again as it comes back: 0,
    * by default, keeps every card made once it is, not drawn while out of sight. Never the card the focus is in. */
  val releaseBeyond: Var[Double] = own(Var(0.0))
  /** Told, with how many items there are, as the cards made reach the last: once for each count, so an app reads its
    * next page here and appends it to `cells`. */
  val nearEnd: Channel[Int] = Channel[Int]

  private var shown: Vector[T] = Vector.empty
  // each item's key, made unique (LazyKeys): what its made card is held by
  private var shownKeys: Vector[String] = Vector.empty
  private var indexes: Map[String, Int] = Map.empty
  private var made: Map[String, Component] = Map.empty
  // the made cards out of sight, not drawn
  private var unseen: Set[Component] = Set.empty
  // where every item's card goes, for the width it was worked out at (0 before there is one)
  private var places: MasonryPlaces = MasonryPlaces.empty(1, gap)
  private var laidWidth = 0.0
  private var across = 1
  private var wide = 0.0
  private val length: Var[Double] = own(Var(0.0))
  private var toldNear = -1
  private var filling = false
  private var again = false
  // the card the view is kept by while cards are placed anew, until the scroll has followed it: its key, how far the
  // view starts below its top, and how tall it was
  private var held: Option[(String, Double, Double)] = None
  private var asked = false

  private val view = new ViewWindow(this, () => fill())
  onDispose(() => view.stop())
  size.height := length()
  // (heard before the layout hears it, so the cards are placed for the width they have)
  size.width.attach(_ => widened())
  layout @= Some(new LazyLayout(() => place(), (from: Component, key: Key) => beside(from, key), false))
  cells.attach(_ => reread())
  ahead.attach(_ => fill())
  releaseBeyond.attach(_ => fill())
  follow(Direction.rtl, (_: Boolean) => requestLayout())
  widened()
  reread()

  /** How many items there are. */
  def count: Int = shown.length
  /** How many cards are made now. */
  def madeCount: Int = made.size
  /** How many columns there are now. */
  def columnCount: Int = across
  /** How wide each card is now: 0 before it has a width. */
  def cellWidth: Double = wide
  /** Where the item of `key` is, -1 where none is. */
  def indexOf(key: String): Int = indexes.getOrElse(key, -1)
  /** The card at `index`, where it is made. */
  def cellAt(index: Int): Option[Component] =
    if (index < 0 || index >= shown.length) None else made.get(shownKeys(index))
  /** The card at `index`, made now where it is not yet, and drawn (to put the focus on it): None past the items. */
  def makeCell(index: Int): Option[Component] = if (index < 0 || index >= shown.length) None else {
    val c = build(index)
    seen(c, true)
    Some(c)
  }
  /** Where the card at `index` starts, down the grid: 0 past the items, or before it has a width. */
  def top(index: Int): Double = if (index < 0 || index >= places.count) 0.0 else places.topOf(index)
  /** The scroll it is in moved to show the card at `index` at the top of the view. */
  def scrollTo(index: Int): Unit = if (index >= 0 && index < places.count) {
    held = None
    view.scrollTo(places.topOf(index))
  }
  /** Every item's `height` asked again, where what it goes by has changed (the size of a caption's words): the cards
    * placed by them, the first that starts in the view kept where it is. */
  def refresh(): Unit = if (laidWidth > 0.0) {
    hold()
    placeAll()
    requestLayout()
    fill()
  }

  /** Whether `c`, one of its made cards, is out of sight now (`LazyColumn.outOfView`). */
  private[everyui] def outOfView(c: Component): Boolean = unseen.contains(c)

  // its width as it is now: the cards placed for it, and the view kept by the card it starts with
  private def widened(): Unit = {
    val width = size.width()
    if (width > 0.0 && width != laidWidth && !takenApart) {
      if (laidWidth > 0.0) hold()
      laidWidth = width
      across = columns.across(width, gap)
      wide = columns.cellWidth(width, gap)
      placeAll()
      fill()
    }
  }

  // every item's height for the width now, and the cards placed by them: only those after the ones placed before,
  // where those are as tall as they were and in as many columns
  private def placeAll(): Unit = if (laidWidth > 0.0) {
    val w = wide
    val tall = shown.map { t =>
      val h = height(t, w)
      // (none, where the app divided by a width it did not know)
      if (h > 0.0 && h < 1.0e7) h else 0.0
    }
    var same = places.columns == across && places.count <= tall.length
    var i = 0
    while (same && i < places.count) {
      if (places.heightOf(i) != tall(i)) same = false
      i += 1
    }
    places = if (same) places.added(tall.drop(places.count)) else MasonryPlaces.empty(across, gap).added(tall)
    length @= places.length
  }

  // the items read again: what left is taken apart, what stays keeps its card
  private def reread(): Unit = {
    shown = cells()
    shownKeys = LazyKeys.unique(shown.map(keyOf), kind)
    var next = Map.empty[String, Int]
    var i = 0
    while (i < shown.length) {
      next = next.updated(shownKeys(i), i)
      i += 1
    }
    indexes = next
    var gone: List[Component] = Nil
    made.foreach { case (k, c) => if (!next.contains(k)) gone = c :: gone }
    made = made.filter { case (k, _) => next.contains(k) }
    unseen = unseen.filter(c => !gone.exists(_ eq c))
    placeAll()
    order()
    gone.foreach(_.dispose())
    requestLayout()
    fill()
  }

  // the made cards as the children, in the items' order (the order they read in, and Tab moves through)
  private def order(): Unit = {
    val now = made.toVector.map { case (k, c) => (indexes(k), c) }.sortBy(_._1).map(_._2)
    val was = children()
    if (now.length != was.length || !now.indices.forall(i => now(i) eq was(i))) children @= now
  }

  // card `index` made, where it is not, at its place
  private def build(index: Int, alone: Boolean = true): Component = {
    val key = shownKeys(index)
    made.get(key) match {
      case Some(c) => c
      case None =>
        val c = cell(shown(index))
        put(c, index)
        made = made.updated(key, c)
        if (alone) order()
        c
    }
  }

  // card `index` at its size and place (once there is a width to place it for)
  private def put(c: Component, index: Int): Unit = if (index < places.count) {
    val from = places.columnOf(index) * (wide + gap)
    c.size.width @= wide
    c.size.height @= places.heightOf(index)
    Layout.place(c.position.left, if (Direction.rtl()) laidWidth - from - wide else from)
    Layout.place(c.position.top, places.topOf(index))
  }

  // the made cards placed, and the scroll moved with the card the view is kept by: again once the pass is done, when
  // what it is in is as long as it will be
  private def place(): Unit = {
    widened()
    made.foreach { case (k, c) => put(c, indexes(k)) }
    if (held.nonEmpty) {
      keep()
      if (!asked) {
        asked = true
        Platform.afterTurn(() => {
          asked = false
          if (!takenApart) {
            keep()
            held = None
            fill()
          }
        })
      }
    }
  }

  // the view kept by the first card that starts in it, once it has scrolled into the grid
  private def hold(): Unit = if (held.isEmpty) {
    val at = view.start
    if (at > 0.0) {
      val i = places.leading(at, at + view.length)
      if (i >= 0) held = Some((shownKeys(i), at - places.topOf(i), places.heightOf(i)))
    }
  }

  // where the view starts: where it is to be, while the scroll has yet to follow the card it is kept by (one that
  // started above the view, as far into it as it was)
  private def start: Double = held match {
    case Some((key, into, was)) if indexes.contains(key) =>
      val i = indexes(key)
      val by = if (into > 0.0 && was > 0.0) into * places.heightOf(i) / was else into
      math.max(0.0, places.topOf(i) + by)
    case _ => view.start
  }

  private def keep(): Unit = {
    val to = start
    if (math.abs(to - view.start) >= 0.5) view.scrollTo(to)
  }

  // the cards near the view made, those far from it let go, and the app told as the end comes near
  private def fill(): Unit = if (!takenApart) {
    if (filling) again = true
    else {
      filling = true
      try {
        again = true
        while (again) {
          again = false
          fillOnce()
        }
      }
      finally filling = false
    }
  }

  private def fillOnce(): Unit = if (places.count > 0) {
    val along = view.length
    val at = start
    // (none beyond the view before it is on the screen, where it will show is a guess)
    val beyond = if (view.onScreen) along * ahead() * Quality.slack / 0.5 else 0.0
    var changed = false
    places.within(at - beyond, at + along + beyond).foreach { i =>
      if (!made.contains(shownKeys(i))) {
        build(i, false)
        changed = true
      }
    }
    val kept = LazyColumn.focusIn(this)
    var gone: List[Component] = Nil
    if (releaseBeyond() > 0.0) {
      // (never one just made, however short a way it says)
      val far = math.max(beyond, along * releaseBeyond())
      made.foreach { case (k, c) =>
        if (!near(indexes(k), at - far, at + along + far) && !kept.exists(_ eq c)) gone = c :: gone
      }
      if (gone.nonEmpty) {
        made = made.filter { case (_, c) => !gone.exists(_ eq c) }
        unseen = unseen.filter(c => !gone.exists(_ eq c))
        changed = true
      }
    }
    // (the made and let go put in at once, in one layout of them all)
    if (changed) order()
    gone.foreach(_.dispose())
    // each made card drawn where it is in sight, or half a view beside it (less below Full), and where it holds the
    // focus; the rest not, their pictures let go, as a LazyColumn's rows
    val slack = along * Quality.slack
    made.foreach { case (k, c) =>
      seen(c, near(indexes(k), at - slack, at + along + slack) || kept.exists(_ eq c))
    }
    val n = places.count
    if (places.topOf(n - 1) <= at + along + beyond && toldNear != n) {
      toldNear = n
      nearEnd @= n
    }
  }

  // whether any of card `index` lies between `from` and `to`
  private def near(index: Int, from: Double, to: Double): Boolean =
    places.topOf(index) + places.heightOf(index) >= from && places.topOf(index) <= to

  private def seen(c: Component, on: Boolean): Unit = if (unseen.contains(c) == on) {
    unseen = if (on) unseen - c else unseen + c
    if (Platform.nativeScroll()) c.node.setCulled(!on, () => seen(c, true)) else c.scrollOut(!on)
    ImageView.showing(c, on)
  }

  // the card an arrow goes to from the card `from`, made first where it is not: Left and Right along the items' order as
  // it reads, Up and Down in its column
  private def beside(from: Component, key: Key): Option[Component] = {
    var i = -1
    made.foreach { case (k, c) => if (c eq from) i = indexes(k) }
    if (i < 0 || i >= places.count) None
    else if (key == Key.ArrowLeft || key == Key.ArrowRight) makeCell(i + Neighbours.forward(key))
    else if (key == Key.ArrowDown) makeCell(places.below(i))
    else if (key == Key.ArrowUp) makeCell(places.above(i))
    else None
  }
}

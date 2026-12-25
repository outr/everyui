package everyui.layout

/** Where masonry puts cards of known heights: each in the column that is shortest when it comes (the first of those
  * within half a point of it), `gap` below the last there, as a `MasonryLayout` puts its children. Worked out from the
  * heights alone, without a card. `added` places more after those placed, which stay where they are; nothing here
  * changes once made.
  *
  * The cards of a column lie one after another in it, so those in a stretch of it are found by halving, however many
  * there are. */
private[everyui] class MasonryPlaces private (val columns: Int, val gap: Double, column: Array[Int], tops: Array[Double],
                                              heights: Array[Double], ends: Array[Double]) {
  /** How many cards are placed. */
  def count: Int = column.length

  // the cards a column at a time, each column's from its top: column `c`'s are those from `starts(c)` to
  // `starts(c + 1)`, and `slots` is where among them each card is
  private val starts: Array[Int] = new Array[Int](columns + 1)
  private val slots: Array[Int] = new Array[Int](column.length)
  private val order: Array[Int] = new Array[Int](column.length)
  sort()

  private def sort(): Unit = {
    var i = 0
    while (i < column.length) {
      starts(column(i) + 1) = starts(column(i) + 1) + 1
      i += 1
    }
    val next = new Array[Int](columns)
    var c = 0
    while (c < columns) {
      next(c) = starts(c)
      starts(c + 1) = starts(c + 1) + starts(c)
      c += 1
    }
    i = 0
    while (i < column.length) {
      val slot = next(column(i))
      slots(i) = slot
      order(slot) = i
      next(column(i)) = slot + 1
      i += 1
    }
  }

  /** The column card `index` is in, the first at the start of the reading direction. */
  def columnOf(index: Int): Int = column(index)
  /** Where card `index` starts, down the columns. */
  def topOf(index: Int): Double = tops(index)
  /** How tall card `index` is. */
  def heightOf(index: Int): Double = heights(index)
  /** The card above card `index` in its column, -1 where it is the first there. */
  def above(index: Int): Int = if (slots(index) > starts(column(index))) order(slots(index) - 1) else -1
  /** The card below card `index` in its column, -1 where it is the last there. */
  def below(index: Int): Int = if (slots(index) + 1 < starts(column(index) + 1)) order(slots(index) + 1) else -1

  /** How far down the longest column reaches. */
  def length: Double = {
    var most = 0.0
    var c = 0
    while (c < columns) {
      most = math.max(most, ends(c) - gap)
      c += 1
    }
    most
  }

  /** The cards any of which lies between `from` and `to` down the columns, a column at a time. */
  def within(from: Double, to: Double): Vector[Int] = {
    var found = Vector.empty[Int]
    var c = 0
    while (c < columns) {
      // the first of the column ending at `from` or past it
      var low = starts(c)
      var high = starts(c + 1)
      while (low < high) {
        val mid = (low + high) / 2
        val i = order(mid)
        if (tops(i) + heights(i) < from) low = mid + 1 else high = mid
      }
      while (low < starts(c + 1) && tops(order(low)) <= to) {
        found = found :+ order(low)
        low += 1
      }
      c += 1
    }
    found
  }

  /** The card a view from `from` to `to` is kept by as the cards are placed anew: the first to start in it, else the
    * first reaching into it from above; -1 where none shows. */
  def leading(from: Double, to: Double): Int = {
    var best = -1
    within(from, to).foreach { i =>
      if (best < 0) best = i
      else {
        val starting = tops(i) >= from
        val bestStarting = tops(best) >= from
        if (starting != bestStarting) { if (starting) best = i }
        else if (starting && tops(i) != tops(best)) { if (tops(i) < tops(best)) best = i }
        else if (i < best) best = i
      }
    }
    best
  }

  /** With cards `more` tall placed after these: only they are placed. */
  def added(more: Vector[Double]): MasonryPlaces = if (more.isEmpty) this else {
    val was = count
    val n = was + more.length
    val nextColumn = new Array[Int](n)
    val nextTops = new Array[Double](n)
    val nextHeights = new Array[Double](n)
    var i = 0
    while (i < was) {
      nextColumn(i) = column(i)
      nextTops(i) = tops(i)
      nextHeights(i) = heights(i)
      i += 1
    }
    val down = new Array[Double](columns)
    var c = 0
    while (c < columns) {
      down(c) = ends(c)
      c += 1
    }
    while (i < n) {
      val at = MasonryPlaces.shortest(down)
      val tall = more(i - was)
      nextColumn(i) = at
      nextTops(i) = down(at)
      nextHeights(i) = tall
      down(at) = down(at) + tall + gap
      i += 1
    }
    new MasonryPlaces(columns, gap, nextColumn, nextTops, nextHeights, down)
  }
}

private[everyui] object MasonryPlaces {
  /** `columns` columns with nothing in them. */
  def empty(columns: Int, gap: Double): MasonryPlaces = {
    val n = math.max(1, columns)
    new MasonryPlaces(n, gap, new Array[Int](0), new Array[Double](0), new Array[Double](0), new Array[Double](n))
  }

  /** The column the next card goes in, each filled as far down as `ends` says: the shortest, the first of those within
    * half a point. */
  def shortest(ends: Array[Double]): Int = {
    var col = 0
    var i = 1
    while (i < ends.length) {
      if (ends(i) < ends(col) - 0.5) col = i
      i += 1
    }
    col
  }
}

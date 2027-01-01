package everyui.map

import everyui.draw.{Path, PathOp}

/** How warm the ground is over a map's frame (`HeatLayer`): a number at each crossing of a grid `step` pixels apart,
  * `across` by `down`, the first a step up and left of the frame's corner. The outermost are always 0, so the outline
  * of whatever is warm closes on itself. */
private[map] class HeatField(val across: Int, val down: Int, val step: Double) {
  private val count = across * down
  private val values = new Array[Double](count)

  def at(i: Int, j: Int): Double = values(j * across + i)

  /** A point of `weight` at (`x`, `y`) of the frame, which warms what is within `radius` of it: all of its weight where
    * it is, falling smoothly to none at the edge. */
  def add(x: Double, y: Double, weight: Double, radius: Double): Unit = {
    val left = math.max(1, math.ceil((x - radius) / step).toInt + 1)
    val right = math.min(across - 2, math.floor((x + radius) / step).toInt + 1)
    val bottom = math.min(down - 2, math.floor((y + radius) / step).toInt + 1)
    val reach = radius * radius
    var j = math.max(1, math.ceil((y - radius) / step).toInt + 1)
    while (j <= bottom) {
      val dy = (j - 1) * step - y
      var i = left
      while (i <= right) {
        val dx = (i - 1) * step - x
        val near = 1.0 - (dx * dx + dy * dy) / reach
        if (near > 0.0) values(j * across + i) = values(j * across + i) + weight * near * near
        i += 1
      }
      j += 1
    }
  }

  // the cells (by the crossing at their top left) with a corner of at least the least level asked for, which alone any
  // outline crosses; the edge an outline goes on to from each, -1 for none (each crossing's edge across, then each one's
  // down); and the edges this outline set out from
  private var cells: Array[Int] = new Array[Int](0)
  private var warm = 0
  // and each one's coldest corner and warmest, by its place in `cells`: an outline crosses it only between the two
  private var coldest: Array[Double] = new Array[Double](0)
  private var warmest: Array[Double] = new Array[Double](0)
  private var next: Array[Int] = new Array[Int](0)
  private var starts: Array[Int] = new Array[Int](0)
  private var started = 0

  /** Readied to be outlined at `least` and above. Whether anything is so warm. */
  def ready(least: Double): Boolean = {
    cells = new Array[Int](count)
    coldest = new Array[Double](count)
    warmest = new Array[Double](count)
    warm = 0
    var j = 0
    while (j < down - 1) {
      var i = 0
      // (each crossing read once as the left of its cell is the right of the one before)
      var a = values(j * across)
      var e = values((j + 1) * across)
      while (i < across - 1) {
        val c = j * across + i
        val b = values(c + 1)
        val d = values(c + across + 1)
        val high = math.max(math.max(a, b), math.max(d, e))
        if (high >= least) {
          cells(warm) = c
          coldest(warm) = math.min(math.min(a, b), math.min(d, e))
          warmest(warm) = high
          warm += 1
        }
        a = b
        e = d
        i += 1
      }
      j += 1
    }
    if (warm > 0) {
      next = new Array[Int](count * 2)
      var e = 0
      while (e < count * 2) {
        next(e) = -1
        e += 1
      }
      starts = new Array[Int](warm * 2)
    }
    warm > 0
  }

  /** The outline of all that is at least `level`, in the frame's pixels: a ring round each warm place, and one wound the
    * other way round each hole in it, so that the nonzero rule fills it. */
  def outline(level: Double): Path = {
    started = 0
    var k = 0
    while (k < warm) {
      if (level > coldest(k) && level <= warmest(k)) cross(cells(k), level)
      k += 1
    }
    var ops: Vector[PathOp] = Vector.empty
    var s = 0
    while (s < started) {
      var edge = starts(s)
      var first = true
      while (next(edge) >= 0) {
        ops = ops :+ PathOp(if (first) "M" else "L", crossing(edge, level))
        first = false
        val on = next(edge)
        next(edge) = -1
        edge = on
      }
      if (!first) ops = ops :+ PathOp("Z", Nil)
      s += 1
    }
    new Path(ops)
  }

  // the edges of the outline at `level` through the cell at `c`, warm enough at some of its corners and not at others
  private def cross(c: Int, level: Double): Unit = {
    // its corners, clockwise from the top left, and the edges between them
    val a = values(c) >= level
    val b = values(c + 1) >= level
    val d = values(c + across + 1) >= level
    val e = values(c + across) >= level
    val top = c
    val right = count + c + 1
    val bottom = c + across
    val left = count + c
    // each run of corners inside: from the edge it ends on back to the one it begins on
    if (a && !b) link(top, if (!e) left else if (!d) bottom else right)
    if (b && !d) link(right, if (!a) top else if (!e) left else bottom)
    if (d && !e) link(bottom, if (!b) right else if (!a) top else left)
    if (e && !a) link(left, if (!d) bottom else if (!b) right else top)
  }

  private def link(from: Int, to: Int): Unit = {
    next(from) = to
    starts(started) = from
    started += 1
  }

  // where on `edge` the ground is just `level`, straight between its ends
  private def crossing(edge: Int, level: Double): List[Double] = {
    val along = edge < count
    val c = if (along) edge else edge - count
    val from = values(c)
    val to = values(if (along) c + 1 else c + across)
    val t = (level - from) / (to - from)
    val i = (c % across - 1).toDouble
    val j = (c / across - 1).toDouble
    if (along) List((i + t) * step, j * step) else List(i * step, (j + t) * step)
  }
}

private[map] object HeatField {
  /** A field over `width` by `height` pixels. */
  def over(width: Double, height: Double, step: Double): HeatField =
    new HeatField(math.ceil(width / step).toInt + 3, math.ceil(height / step).toInt + 3, step)
}

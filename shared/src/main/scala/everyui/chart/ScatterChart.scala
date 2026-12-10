package everyui.chart

import everyui.Color
import everyui.draw.{Figure, Path}
import everyui.i18n.Direction
import everyui.spatial.Rect
import everyui.theme.Theme
import reactify.*

/** A dot for each point of each series (`PointSeries`), in its series' colour, over two linear axes with round ticks:
  * x along the bottom (from the right in a right-to-left language) and y up the start, hairline gridlines at both. Each
  * point is a mark the pointer, a press and the keys find: its `Pointed` has the point's x written by `xFormat` as its
  * `category`, its y as its `value`, and where it is in its series as its `categoryIndex`. The tip names both values,
  * through `xFormat` and `yFormat` (the chart's `format`), and the table lists x and y for each series' points.
  *
  * {{{
  *   val fit = ScatterChart(Vector(PointSeries("Runs", runs.map(r => (r.km, r.minutes)))), ChartFormat.number(_),
  *     ChartFormat.number(_))
  *   fit.xName @= "km"
  *   fit.yName @= "min"
  *   fit.chosen.attach(p => openRun(p.seriesIndex, p.categoryIndex))
  * }}} */
class ScatterChart extends Chart {
  override def kind: String = "ScatterChart"

  val series: Var[Vector[PointSeries]] = own(Var(Vector.empty))
  /** How an x is written: on the x axis, in the tips and in the table. */
  val xFormat: Var[Double => String] = own(Var(ChartFormat.compact))
  /** How a y is written: the chart's `format`. */
  val yFormat: Var[Double => String] = format
  /** What x and y are called in the tips and the table's header. */
  val xName: Var[String] = own(Var("x"))
  val yName: Var[String] = own(Var("y"))

  // each series' points as its xs and ys in turn, easing to new ones as the data changes
  private val eased = new Eased(this)
  own(Val(series().map(_.points.flatMap { case (x, y) => Vector(x, y) }))).attachAndFire(eased.to)

  private def rtl: Boolean = Direction.rtl()

  /** Each series' points as they are drawn. */
  private def now: Vector[Vector[(Double, Double)]] =
    eased.now().map(_.grouped(2).collect { case Vector(x, y) => (x, y) }.toVector)

  /** The x axis: round ticks over the points, about one every 90 pixels across. */
  lazy val xScale: Val[LinearScale] = own(Val {
    val (low, high) = ScatterChart.extent(now.flatten.map(_._1))
    LinearScale.nice(low, high, math.max(2, math.min(8, (plotWidth / 90.0).toInt)))
  })
  /** The y axis: round ticks over the points, about one every 48 pixels up. */
  lazy val yScale: Val[LinearScale] = own(Val {
    val (low, high) = ScatterChart.extent(now.flatten.map(_._2))
    LinearScale.nice(low, high, math.max(2, math.min(8, (plotHeight / 48.0).toInt)))
  })

  private val yWords = new ChartLabels(words, Theme.typeScale().size(Theme.typeScale().caption, 11.0), (i, v) => {
    v.position.left := (if (rtl) frame().right + 8.0 else frame().x - 8.0 - v.size.width())
    v.position.top := {
      val s = placedY()
      s(s.ticks.lift(i).getOrElse(0.0)) - v.size.height() / 2.0
    }
  })
  private val xWords = new ChartLabels(words, Theme.typeScale().size(Theme.typeScale().caption, 11.0), (i, v) => {
    v.position.left := {
      val s = placedX()
      s(s.ticks.lift(i).getOrElse(0.0)) - v.size.width() / 2.0
    }
    v.position.top := frame().bottom + 6.0
  })

  /** Where the points are drawn in the plot, inside the axes' words. */
  lazy val frame: Val[Rect] = own(Val {
    val side = yWords.widest + 8.0
    val bottom = xWords.lineHeight + 8.0
    val top = yWords.lineHeight / 2.0
    // room at the far end for the last word along, centred on its tick
    val end = xWords.widths.lastOption.getOrElse(0.0) / 2.0
    val w = math.max(0.0, plotWidth - side - end)
    val h = math.max(0.0, plotHeight - bottom - top)
    if (rtl) Rect(end, top, w, h) else Rect(side, top, w, h)
  })

  /** The axes placed along the frame. */
  lazy val placedX: Val[LinearScale] = own(Val {
    val g = frame()
    if (rtl) xScale().placed(g.right, g.x) else xScale().placed(g.x, g.right)
  })
  lazy val placedY: Val[LinearScale] = own(Val(yScale().placed(frame().bottom, frame().y)))

  private def colourOf(i: Int): Color = series().lift(i).map(_.tone.colour(i)).getOrElse(Theme.muted())

  /** Each series' points, in its order, as the table's rows: (series, point). */
  private def rowsOf: Vector[(Int, Int)] =
    series().zipWithIndex.flatMap { case (s, i) => s.points.indices.map(k => (i, k)) }

  protected def marks: Vector[ChartMark] = {
    val x = placedX()
    val y = placedY()
    now.zipWithIndex.flatMap { case (points, s) =>
      points.zipWithIndex.collect { case ((px, py), k) if !px.isNaN && !py.isNaN =>
        ChartMark.around(k, s, py, x(px), y(py), 0.0, 0.0)
      }
    }
  }
  protected def pointedOf(m: ChartMark, pressed: Boolean): Pointed = {
    val all = series()
    val (x, y) = ScatterChart.at(all, m.series, m.category)
    val name = if (all.size > 1) all.lift(m.series).map(_.name).getOrElse("") else ""
    Pointed(Chart.written(xFormat(), x), name, y, m.category, m.series, pressed)
  }
  /** The series' name, and the point's x and y. */
  protected def tipOf(p: Pointed): (String, Vector[(Color, String, String)]) = {
    val (x, y) = ScatterChart.at(series(), p.seriesIndex, p.categoryIndex)
    val c = colourOf(p.seriesIndex)
    (series().lift(p.seriesIndex).map(_.name).getOrElse(""),
      Vector((c, Chart.written(xFormat(), x), xName()), (c, Chart.written(format(), y), yName())))
  }
  override protected def legendEntries: Vector[LegendEntry] =
    series().indices.toVector.map(i => LegendEntry(series()(i).name, colourOf(i), LegendKey.Dot))
  protected def kindWords: String = ChartWords.scatter
  protected def pressWords: String = ChartWords.pressPoint
  // a row of the table is a point
  override protected def rowMarks(row: Int): Vector[ChartMark] = rowsOf.lift(row).toVector.flatMap { case (s, k) =>
    marks.filter(m => m.series == s && m.category == k)
  }
  protected def tableNow: ChartTable = {
    val all = series()
    ChartTable(Vector("", xName(), yName()), rowsOf.map { case (s, k) =>
      val (x, y) = all(s).points(k)
      Vector(all(s).name, Chart.written(xFormat(), x), Chart.written(format(), y))
    })
  }
  protected def described: String = {
    val named = series().map(_.name).filter(_.nonEmpty).mkString(", ")
    val head = if (named.isEmpty) kindWords else kindWords + ": " + named
    val points = series().flatMap(_.points).filter { case (x, y) => !x.isNaN && !y.isNaN }
    if (points.isEmpty) head + ". " + ChartWords.noData
    else {
      val ys = points.map(_._2)
      val (topX, topY) = points.maxBy(_._2)
      head + ". " + ChartWords.range(points.size, format()(ys.min), format()(ys.max)) + "; " +
        ChartWords.highest(xName() + " " + xFormat()(topX), format()(topY)) + "."
    }
  }

  own(Val(yScale().ticks.map(t => AxisChart.whole(format()(t))))).attachAndFire(yWords.set)
  own(Val(xScale().ticks.map(t => AxisChart.whole(xFormat()(t))))).attachAndFire(xWords.set)

  plot.figures := {
    val g = frame()
    val x = placedX()
    val y = placedY()
    val grid = AxisChart.gridColour()
    val surface = Theme.surface()
    def across(t: Double, colour: Color): Figure = {
      val at = math.round(y(t)).toDouble + 0.5
      Figure(Path.line(g.x, at, g.right, at), stroke = Some(colour))
    }
    def down(t: Double): Figure = {
      val at = math.round(x(t)).toDouble + 0.5
      Figure(Path.line(at, g.y, at, g.bottom), stroke = Some(grid))
    }
    // the gridlines at both axes' ticks, and the baseline at the bottom of the y axis
    val lines = x.ticks.toList.map(down) ++ y.ticks.toList.drop(1).map(t => across(t, grid)) :+
      across(y.low, Theme.border())
    // a dot ringed in the surface at each point, larger at the one under the pointer
    def dot(m: ChartMark, r: Double): List[Figure] = List(
      Figure(ChartPaths.dot(m.centerX, m.centerY, r + 2.0), fill = Some(surface)),
      Figure(ChartPaths.dot(m.centerX, m.centerY, r), fill = Some(colourOf(m.series))))
    val dots = marks.toList.flatMap(m => dot(m, 4.0))
    val lit = hovered().toList.flatMap(h => marks.find(m => m.category == h.categoryIndex && m.series == h.seriesIndex))
      .flatMap(m => dot(m, 5.0))
    lines ++ dots ++ lit
  }
  ready()
}

object ScatterChart {
  def apply(series: => Vector[PointSeries], xFormat: Double => String = ChartFormat.compact,
            yFormat: Double => String = ChartFormat.compact): ScatterChart = {
    val chart = new ScatterChart
    chart.series := series
    chart.xFormat @= xFormat
    chart.yFormat @= yFormat
    chart
  }

  /** The lowest and highest of `values`, NaNs left out; 0 to 1 where there are none. */
  def extent(values: Vector[Double]): (Double, Double) = {
    val real = values.filterNot(_.isNaN)
    if (real.isEmpty) (0.0, 1.0) else (real.min, real.max)
  }

  /** Point `k` of series `s` of `all`: NaNs where there is none. */
  def at(all: Vector[PointSeries], s: Int, k: Int): (Double, Double) =
    all.lift(s).flatMap(_.points.lift(k)).getOrElse((Double.NaN, Double.NaN))
}

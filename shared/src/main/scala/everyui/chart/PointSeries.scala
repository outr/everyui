package everyui.chart

/** One series of a `ScatterChart`: its `name` (in the legend, the tips and the table) and its `points`, each an
  * (x, y), drawn in `tone` as a `Series` is. A point with a NaN in it is not drawn, and is written "—" in the table. */
case class PointSeries(name: String, points: Vector[(Double, Double)], tone: ChartTone = ChartTone.Auto)

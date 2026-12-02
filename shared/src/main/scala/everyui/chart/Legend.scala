package everyui.chart

import everyui.component.{Container, Row, TextView}
import everyui.component.types.Semantics
import everyui.layout.{FlowLayout, VerticalLayout}
import everyui.theme.Theme
import reactify.*

/** The names of a chart's series, each after a swatch of its colour: in a row that wraps onto more as it runs out of
  * room (`size.width`), or one under another (`column`). It is what tells the series apart for everybody, colour or
  * no colour, so its words are in the text's own colours, never the series'. A chart of two series or more shows one
  * of its own; one stands alone beside charts that share it.
  *
  * {{{
  *   val legend = Legend(Vector(LegendEntry("Work", Theme.series(0)), LegendEntry("Personal", Theme.series(1))))
  * }}} */
class Legend extends Container {
  val entries: Var[Vector[LegendEntry]] = own(Var(Vector.empty))
  /** One entry under another, rather than along a row. */
  val column: Var[Boolean] = own(Var(false))

  // its gaps, swatches and words (`Theme.density`, `Theme.typeScale`, `Theme.shape`), read as it is made
  private val gap = Theme.density().of(6.0)
  private val across = Theme.density().of(14.0)
  private val keyBox = Theme.density().of(10.0)
  private val keyLine = Theme.density().of(14.0)
  private val keyDot = Theme.density().of(8.0)
  private val keyCorner = Theme.shape().of(2.0)
  private val namePoints = Theme.typeScale().size(Theme.typeScale().small, 12.0)

  layout := Some(if (column()) VerticalLayout(gap) else FlowLayout(across, gap))
  size.height := contentHeight()
  semantics @= Semantics.list
  children.bind(entries().toList)(item)

  private def item(e: LegendEntry): Container = {
    val swatch = new Container {
      e.key match {
        case LegendKey.Box =>
          size.width @= keyBox
          size.height @= keyBox
          radius @= keyCorner
        case LegendKey.Line =>
          size.width @= keyLine
          size.height @= 3.0
          radius @= 1.5
        case LegendKey.Dot =>
          size.width @= keyDot
          size.height @= keyDot
          radius @= keyDot / 2.0
      }
      backgroundColor @= e.colour
    }
    val name = Chart.words(TextView(e.name, namePoints, if (e.detail.isEmpty) Theme.muted() else Theme.text()))
    val row = if (e.detail.isEmpty) Row(gap, middle = true)(swatch, name)
      else Row(gap, middle = true)(swatch, name, Chart.words(TextView(e.detail, namePoints, Theme.muted())))
    row.semantics @= Semantics.listItem
    row
  }
}

object Legend {
  def apply(entries: => Vector[LegendEntry], column: Boolean = false): Legend = {
    val legend = new Legend
    legend.entries := entries
    legend.column @= column
    legend
  }
}

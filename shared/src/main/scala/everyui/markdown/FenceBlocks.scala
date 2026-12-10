package everyui.markdown

import everyui.component.Component
import everyui.seam.Registry

/** The fenced code blocks an app draws itself (`Markdown.blocks`), by their language: the function of the `Fence`
  * giving the component, and what the block is as plain text (`spoken`, for a screen reader, speech and a copy's
  * words, `MarkdownPlain`), where the app says ("Bar chart: Revenue by region, 3 months"); its code where it does not.
  * The function `register` returns takes it away again, putting back what it replaced, as a `Registry` does.
  *
  * {{{
  *   val undo = Markdown.blocks.register("chart", spoken = code => Charts.summary(code))(f => new ChartView(f.code))
  * }}} */
final class FenceBlocks {
  private val registry = new Registry[(Fence => Component, Option[String => String])]()

  /** How a block in `language` is drawn, where the app draws it. */
  def apply(language: String): Option[Fence => Component] = registry(language).map(_._1)

  /** What a block in `language` is as plain text, given its code, where the app says. */
  def spoken(language: String): Option[String => String] = registry(language).flatMap(_._2)

  /** A block in `language` drawn by `draw`, and read as plain text as `spoken` gives it (its code without one), in
    * place of whatever was; the function returned takes it away, putting back what it replaced. */
  def register(language: String, spoken: String => String = null)(draw: Fence => Component): () => Unit =
    registry.register(language)((draw, Option(spoken)))

  /** None of the app's again. */
  def reset(): Unit = registry.reset()
}

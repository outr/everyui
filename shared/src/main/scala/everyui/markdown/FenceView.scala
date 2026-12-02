package everyui.markdown

import everyui.component.{Component, Container}
import reactify.*

/** A fenced code block of a `MarkdownView` drawn by the app (`Markdown.blocks`): what the app's `draw` made for it, as
  * big as that is, given the block's code (`code`, set again in place as it streams in) and `width`. */
private[markdown] class FenceView(val language: String, source: String, draw: Fence => Component, width: => Double,
                                  rtl: Boolean) extends Container {
  /** The code it shows. */
  val code: Var[String] = own(Var(source))
  private val across: Val[Double] = own(Val(width))
  /** What the app drew. */
  val drawn: Component = draw(new Fence(language, code, across, rtl))

  size.width := width
  size.height := drawn.size.height()
  children += drawn

  override def kind: String = "FenceView(" + language + ")"
}

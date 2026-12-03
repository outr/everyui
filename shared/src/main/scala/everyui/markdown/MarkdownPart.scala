package everyui.markdown

import everyui.component.Component

/** One block of a `MarkdownView` as its part (`Markdown.parts`) is handed it: the block, how wide it is drawn (read as
  * the view's width changes), how deep in lists it is, and EveryUI's own drawing of it (`own`), which a part of the
  * app's may draw inside its own, or in place of nothing. */
final class MarkdownPart(val block: MdBlock, val width: () => Double, val depth: Int, drawOwn: () => Component) {
  /** EveryUI's own view of the block, made now. */
  def own(): Component = drawOwn()
}

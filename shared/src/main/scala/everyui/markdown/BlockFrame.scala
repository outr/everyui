package everyui.markdown

import everyui.component.{Component, Container}
import reactify.*

/** A block of a `MarkdownView` that is neither code nor a quote, with the actions an app gives it
  * (`MarkdownView.blockActions`: a paragraph's, a list's, a table's): the block drawn as it would be, in room kept for
  * the actions beside it, and the actions in its top corner at the end its words run to (the left where they read
  * right to left, `rtl`), so they never cover it (`BlockActionBar`); it is at least as tall as they are. `block` is the
  * block as it is now, as a paragraph streaming in grows; the actions read it as they run. A block given no actions
  * is never framed. */
private[markdown] class BlockFrame(actions: List[BlockAction], val block: Var[MdBlock],
                                   draw: (() => Double) => Component, width: => Double, rtl: Boolean) extends Container {
  private val bar = new BlockActionBar(actions, this, always = false)
  private val room: Double = bar.room
  /** The block, drawn. */
  val view: Component = draw(() => math.max(1.0, size.width() - room))

  size.width := width
  view.position.left := (if (rtl) room else 0.0)
  bar.place(if (rtl) BlockActionBar.inset else size.width() - bar.across - BlockActionBar.inset, 0.0)
  size.height := math.max(view.size.height(), BlockActionBar.size())
  // a block shorter than the actions (a line) beside them
  view.position.top := (size.height() - view.size.height()) / 2.0
  // the actions before the block, for the keys as for the eye: Tab reaches them first
  children ++= bar.buttons :+ view

  /** How wide it would be drawn on its own (see `MarkdownView.natural`): the block's, and the room for the actions. */
  val natural: Val[Option[Double]] = own(Val(MarkdownBlocks.natural(view).map(_ + room)))

  /** Its actions' buttons, in order. */
  def actionButtons: Vector[BlockActionButton] = bar.buttons

  override def kind: String = "BlockFrame"
}

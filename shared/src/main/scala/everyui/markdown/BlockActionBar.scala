package everyui.markdown

import everyui.component.Component
import everyui.render.Platform
import everyui.seam.Policy
import reactify.*

/** The buttons of a block's actions (`BlockAction`, `MarkdownView.blockActions`), in a row in the block's top corner at
  * the end its words run to, each a child of the block itself (`host`), so a block with one action has one node more
  * and no row to hold it. Where there is a fine pointer they show while it is over the block or the focus is on one of
  * them, so the keys reach them as any button (Tab), and are drawn see-through otherwise, keeping their room so nothing
  * moves as they come and go; where there is none (a touch screen, a remote) they always show, each 44 points square
  * for a finger. A code block's show always, in its header (`always`), as its Copy always has. */
private[markdown] class BlockActionBar(actions: List[BlockAction], host: Component, always: Boolean) {
  /** The sizes it is drawn at (`BlockActionBar.defaults.look`), read where they are used: a button's side follows the
    * pointer the platform has now, as it always has. */
  def barLook: BlockActionBarLook = BlockActionBar.defaults.look()
  /** The buttons, in order. */
  val buttons: Vector[BlockActionButton] = actions.toVector.map(a => new BlockActionButton(a))
  private val shown: Boolean = always || !Platform.pointerSupport()

  buttons.foreach(b => b.opacity := (if (shown || host.event.pointer.over() || buttons.exists(_.focused())) 1.0 else 0.0))

  /** How wide the row is: each button and the gaps between. */
  def across: Double = barLook.across(buttons.size)

  /** The room a block keeps for the row beside its words: the row, in from its edge and apart from the words. */
  def room: Double = across + barLook.inset + barLook.apart

  /** The row placed with its left at `left`, its top at `top`, in the host. */
  def place(left: => Double, top: Double): Unit = buttons.indices.foreach { i =>
    buttons(i).position.left := left + i.toDouble * (barLook.side + barLook.gap)
    buttons(i).position.top @= top
  }

  /** Whether they show. */
  def showing: Boolean = buttons.exists(_.opacity() > 0.0)
}

object BlockActionBar {
  /** A button's side: 32 points with a fine pointer, 44 for a finger without one. */
  def size(): Double = if (Platform.pointerSupport()) 32.0 else 44.0
  /** Between buttons. */
  val gap: Double = 2.0
  /** The row in from the block's edge, as a code block's Copy always was. */
  val inset: Double = 4.0
  /** Between the row and a block's words. */
  val apart: Double = 6.0
  /** How long an acknowledgement ("Copied") shows, in seconds, as a chat's message actions show theirs. */
  val acknowledged: Double = 1.5

  object defaults {
    /** The sizes every block's actions are drawn at (`BlockActionBarLook`): EveryUI's own under the app's tokens,
      * followed as they change, until the app gives its own. */
    val look: Policy[BlockActionBarLook] = new Policy(BlockActionBarLook.fromTokens)
  }

  /** How wide `n` buttons are, side by side. */
  def across(n: Int): Double = if (n <= 0) 0.0 else n.toDouble * size() + (n - 1).toDouble * gap
}

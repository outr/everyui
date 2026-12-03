package everyui.markdown

import everyui.component.IconButton
import everyui.component.types.Semantics
import everyui.font.MaterialIcon
import everyui.render.Platform
import everyui.theme.Icons
import reactify.*

/** One of a block's actions as a button (`BlockActionBar`): its glyph, its label as its tooltip and its name to a
  * screen reader (`spoken` where the action gives one), read as they are shown so they follow a change of language, as
  * big as a finger needs where there is no fine pointer (`BlockActionBar.size`). Pressed (a click, a tap, or Enter with
  * the focus on it) it runs the action, and where that worked and the action says what it has `done`, the glyph is a
  * tick for a moment with those words as its tooltip, read out, as a chat's Copy message says it. It is not part of
  * what a selection across the view copies. */
class BlockActionButton(val action: BlockAction) extends IconButton(action.icon, action.label, () => ()) {
  // the press acknowledged, if any, by its turn: a later press puts the earlier one's away
  private var turn: Int = 0
  private val acknowledged: Var[Boolean] = own(Var(false))
  // its sizes (`BlockActionBar.defaults.look`) and the tick it acknowledges with (`Icons.done`), read as it is made
  private val side = BlockActionBar.defaults.look().side
  private val glyphAt = (side - BlockActionBar.defaults.look().glyph) / 2.0
  private val tick: MaterialIcon = Icons.done()

  size.width @= side
  size.height @= side
  radius @= side / 2.0
  icon.position.left @= glyphAt
  icon.position.top @= glyphAt
  icon.icon := (if (acknowledged()) tick else action.icon)
  tooltip := (if (acknowledged()) action.done else action.label)
  semantics := Semantics.button(if (acknowledged()) action.done else if (action.spoken.nonEmpty) action.spoken
    else action.label)
  copyAs @= "none"
  event.click.attach(_ => press())

  /** The action run, and acknowledged where it worked and says what it has done. */
  def press(): Unit = {
    turn += 1
    val mine = turn
    acknowledged @= false
    action.run(worked => if (worked && mine == turn && action.done.nonEmpty) acknowledge(mine))
  }

  /** Whether it is showing that its action worked. */
  def acknowledging: Boolean = acknowledged()

  private def acknowledge(mine: Int): Unit = {
    acknowledged @= true
    Platform.announce(action.done)
    // (nothing, where it has been taken apart meanwhile: a page left as it acknowledged a press)
    Platform.after(BlockActionBar.acknowledged, () => if (mine == turn && !takenApart) acknowledged @= false)
  }

  override def kind: String = "BlockActionButton"
}

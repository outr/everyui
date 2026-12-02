package everyui.markdown

import everyui.theme.Theme

/** The sizes a block's actions are drawn at (`BlockActionBar.defaults.look`): a button's side (a finger's without a
  * fine pointer), its glyph, the gap between buttons, how far the row is in from the block's edge, and how far apart
  * it is from the block's words. `fromTokens` is EveryUI's own, the companion's values under the app's
  * `Theme.density`. */
final case class BlockActionBarLook(pointerSide: Double, fingerSide: Double, glyph: Double, gap: Double, inset: Double,
                                    apart: Double) {
  /** A button's side as the platform's pointer is now: `pointerSide` with a fine one, `fingerSide` for a finger. */
  def side: Double = if (everyui.render.Platform.pointerSupport()) pointerSide else fingerSide
  /** How wide `n` buttons are, side by side, under this look (`BlockActionBar.across`). */
  def across(n: Int): Double = if (n <= 0) 0.0 else n.toDouble * side + (n - 1).toDouble * gap
}

object BlockActionBarLook {
  /** EveryUI's own look under the tokens as they are, a button's side for a fine pointer and for a finger. */
  def fromTokens: BlockActionBarLook = {
    val room = Theme.density()
    BlockActionBarLook(
      pointerSide = room.of(32.0),
      fingerSide = room.of(44.0),
      glyph = room.of(22.0),
      gap = room.of(BlockActionBar.gap),
      inset = room.of(BlockActionBar.inset),
      apart = room.of(BlockActionBar.apart))
  }
}

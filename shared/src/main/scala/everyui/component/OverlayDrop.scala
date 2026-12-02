package everyui.component

import everyui.i18n.Direction
import everyui.theme.Theme

/** Where something put up as a `Drop` (`OverlayForm`) goes, dropped from its `anchor` as a menu is from its button
  * (`Menu.below`): under it at its start (its right edge in a right-to-left language), or over it where below has no
  * room, kept 8 from the screen's edges. What a picker or a dialog given an anchor goes up as, where its presentation
  * says `Drop`; with no anchor they go up `Centred`, as ever. */
object OverlayDrop {
  /** Whether `height` fits under `anchor`, in `root`, leaving `tapRoom` to tap outside it: what a kind's presentation
    * is asked (`OverlayAsk.fits`). */
  def fits(anchor: Component, height: Double, root: everyui.WindowRoot, tapRoom: Double): Boolean =
    anchor.absoluteTop + anchor.size.height() + gap + height <= root.size.height() - 8.0 - tapRoom

  /** `panel`, already up on a sheet of `Modal`'s (not centred), dropped from `anchor`, following its size. */
  def place(panel: Container, anchor: Component): Unit = {
    val left = anchor.absoluteLeft
    val top = anchor.absoluteTop
    val g = gap
    val after = top + anchor.size.height() + g
    val root = panel.window.root
    // lined up with the anchor's start: its right edge in a right-to-left language
    panel.position.left := math.max(8.0, math.min(
      if (Direction.rtl()) left + anchor.size.width() - panel.size.width() else left,
      root.size.width() - panel.size.width() - 8.0))
    panel.position.top := {
      if (after + panel.size.height() <= root.size.height() - 8.0) after
      else math.max(8.0, top - panel.size.height() - g)
    }
  }

  // its gap from the anchor (`Theme.density`), as a menu's
  private def gap: Double = Theme.density().of(4.0)
}

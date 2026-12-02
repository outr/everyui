package everyui.dialog

import everyui.theme.Theme

/** The sizes a `DialogPanel` is drawn at (`DialogPanel.defaults.look`): its words' points and its title's, the margin
  * round what it holds, its corner, the gaps under its title, between its parts and between its buttons (across and
  * down), and the least room it leaves to the screen's sides and its top and bottom. `fromTokens` is EveryUI's own,
  * following `DialogPanel.textSize`, under the app's `Theme.typeScale`, `Theme.density` and `Theme.shape` (a
  * dialog's corner). */
final case class DialogPanelLook(points: Double, titlePoints: Double, margin: Double, corner: Double, gap: Double,
                                 titleGap: Double, buttonGap: Double, buttonLineGap: Double, screenSides: Double,
                                 screenEnds: Double)

object DialogPanelLook {
  /** EveryUI's own look under the tokens as they are. */
  def fromTokens: DialogPanelLook = {
    val shape = Theme.shape()
    val room = Theme.density()
    val words = Theme.typeScale()
    val own = DialogPanel.textSize()
    val points = words.size(words.body, own)
    DialogPanelLook(
      points = points,
      titlePoints = words.size(words.title, own * 1.3),
      margin = room.of(points * 1.45),
      corner = shape.corner(shape.dialog, points * 1.1),
      gap = room.of(points * 0.7),
      titleGap = room.of(points * 0.85),
      buttonGap = room.of(10.0),
      buttonLineGap = room.of(8.0),
      screenSides = room.of(32.0),
      screenEnds = room.of(48.0))
  }
}

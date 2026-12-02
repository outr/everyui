package everyui.menu

import everyui.{Color, Shadow}
import everyui.theme.Theme

/** The sizes a `Menu` and its rows are drawn at (`Menu.defaults.look`): its words' points, its corner, how far its
  * rows are set in from its edge, a row's room beside and above and below its words, a row's corner, the gap between
  * a row's words and its detail, where a separator's rule sits, how faint an entry out of use is (its picture, and
  * its words' ink), and its shadow.
  * `fromTokens` is EveryUI's own, from `Menu.textSize` under the app's `Theme.typeScale`, `Theme.shape` (a menu's
  * corner), `Theme.density`, `Theme.dim` and `Theme.elevation`. */
final case class MenuLook(points: Double, corner: Double, inset: Double, rowPad: Double, rowRise: Double,
                          rowCorner: Double, wordsGap: Double, separatorTop: Double, outOfUse: Double,
                          outOfUseInk: Double, shadow: Shadow)

object MenuLook {
  /** EveryUI's own look under the tokens as they are, its words `Menu.textSize`. */
  def fromTokens: MenuLook = {
    val words = Theme.typeScale()
    at(words.size(words.body, Menu.textSize()))
  }

  /** EveryUI's own look for words `points` tall, under the tokens as they are. */
  def at(points: Double): MenuLook = {
    val shape = Theme.shape()
    val room = Theme.density()
    val dim = Theme.dim()
    MenuLook(
      points = points,
      corner = shape.corner(shape.menu, points * 0.6),
      inset = room.of(points * 0.3),
      rowPad = room.of(points * 0.85),
      rowRise = room.of(points * 0.9),
      rowCorner = shape.corner(shape.menuRow, points * 0.35),
      wordsGap = room.of(2.0),
      separatorTop = room.of(points * 0.45),
      outOfUse = dim.of(dim.disabled, 0.5),
      outOfUseInk = dim.of(dim.disabled, 0.6),
      shadow = Theme.elevation().of(Shadow(0.0, 6.0, 24.0, Color.Black.withAlpha(0.45))))
  }
}

package everyui.component

import everyui.Color
import everyui.component.types.FontWeight
import everyui.theme.Theme
import reactify.*

/** A word in a coloured pill, white or black, whichever reads on its colour (`Theme.wordsOn`). */
class Chip(label: String, colour: Color) extends Container {
  // its room about the word (`Theme.density`), read as it is made
  private val padX = Theme.density().of(10.0)
  private val padY = Theme.density().of(4.0)
  private val text = new TextView {
    content @= label
    font.size @= Theme.typeScale().size(Theme.typeScale().small, 12.0)
    font.weight @= FontWeight.Bold
    color := Theme.wordsOn(colour)
    position.left @= padX
    position.top @= padY
  }
  backgroundColor @= colour
  radius @= Theme.shape().corner(Theme.shape().chip, 12.0)
  size.width := text.size.width + padX * 2.0
  size.height := text.size.height + padY * 2.0
  children += text
}

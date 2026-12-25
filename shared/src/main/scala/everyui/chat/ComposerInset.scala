package everyui.chat

/** Where a [[ComposerInput]]'s words stand in it: `across` from each side and `down` from its top and bottom, in pixels,
  * and `line`, the height of a line of them as a multiple of their size (0: the face's own). What a [[Composer]] draws in
  * their place, its suggestion, stands there. */
final case class ComposerInset(across: Double, down: Double, line: Double = 0.0)

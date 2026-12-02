package everyui.component

/** A secondary click inside an embed's guest: a right-click, or a finger held where the platform's web engine takes that
  * for one. Where, in the embed's own coordinates (its top left corner 0, 0), and whether a finger held it. */
case class EmbedSecondary(x: Double, y: Double, finger: Boolean)

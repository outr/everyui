package everyui.theme

/** How much room EveryUI leaves around and between things (`Theme.density`): paddings, gaps and row heights, each
  * EveryUI's own times `space` (1, today's). `Density.compact` for a dense desktop tool, `Density.comfortable` for a
  * touch screen; a television's ten-foot room is `Density.tv`. */
final case class Density(space: Double = 1.0) {
  /** A padding, gap or height EveryUI leaves `own` today, under this density. */
  def of(own: Double): Double = own * space
}

object Density {
  val compact: Density = Density(0.85)
  val regular: Density = Density()
  val comfortable: Density = Density(1.15)
  val tv: Density = Density(1.3)
}

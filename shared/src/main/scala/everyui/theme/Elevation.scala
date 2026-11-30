package everyui.theme

import everyui.Shadow

/** How strongly EveryUI's raised parts (menus, pickers, toasts, tips, dialogs) cast their shadows (`Theme.elevation`):
  * each of EveryUI's shadows with its darkness times `strength`. 1 is today's; 0 draws a flat theme with none;
  * a light palette may want less. */
final case class Elevation(strength: Double = 1.0) {
  /** A shadow EveryUI casts as `own` today, under this elevation. */
  def of(own: Shadow): Shadow =
    if (strength == 1.0) own else own.copy(color = own.color.withAlpha(own.color.alpha * strength))
}

object Elevation {
  val flat: Elevation = Elevation(0.0)
}

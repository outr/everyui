package everyui.theme

/** How faint EveryUI draws what is out of use or set back (`Theme.dim`), as an opacity, by role. A role left None is
  * drawn as EveryUI draws it today (a disabled switch at 0.38, a menu entry out of use at 0.5, a quick reply set
  * back beside its group's choice at 0.7); `Some` gives that role's opacity outright, wherever it is drawn.
  *
  * {{{
  *   Theme.dim @= Dim(disabled = Some(0.45))     // every control out of use alike
  * }}} */
final case class Dim(disabled: Option[Double] = None, faint: Option[Double] = None) {
  /** The opacity of something of role `role` that EveryUI draws at `own` today. */
  def of(role: Option[Double], own: Double): Double = if (role.isEmpty) own else role.get
}

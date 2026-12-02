package everyui.theme

/** How round EveryUI draws its corners (`Theme.shape`), by the part's role. A role left None is drawn as EveryUI draws
  * it today, which for some follows the part's text size (a menu's, a dialog's) or height (a button's pill); `Some`
  * gives that role's radius outright, in pixels, wherever it is drawn. `scale` multiplies every corner not given
  * outright: 0 squares them all, 1.5 rounds them half again. `menuRow` is the corner of a lit row in a menu or a
  * completion list, inside the menu's own (`menu`).
  *
  * {{{
  *   Theme.shape @= Shape(card = Some(10.0), dialog = Some(10.0))     // NaboTV's 10 px cards and dialogs
  *   Theme.shape @= Shape(menu = Some(10.0), menuRow = Some(10.0))    // and its menus' rows, lit as its tiles are
  *   Theme.shape @= Shape(scale = 0.0, button = Some(0.0))            // square everything
  * }}} */
final case class Shape(card: Option[Double] = None, button: Option[Double] = None, dialog: Option[Double] = None,
                       chip: Option[Double] = None, menu: Option[Double] = None, field: Option[Double] = None,
                       overlay: Option[Double] = None, scale: Double = 1.0, menuRow: Option[Double] = None) {
  /** The radius of a corner of role `role` that EveryUI draws `own` today. */
  def corner(role: Option[Double], own: Double): Double = if (role.isEmpty) own * scale else role.get
  /** The radius of a corner of no role (a mark, a highlight, a handle) that EveryUI draws `own` today: `scale` alone. */
  def of(own: Double): Double = own * scale
}

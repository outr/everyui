package everyui.theme

/** How large EveryUI sets its words (`Theme.typeScale`), by role. A role left None is set as EveryUI sets it today;
  * `Some` gives it outright, in points. `scale` multiplies every size not given outright: a television build raises
  * them all (`TypeScale.tv`), or the app sets the token by the platform it finds itself on. EveryUI's words take the
  * role of the size they are set at today: `caption` 11 points and less (a badge, a time, a hint), `small` 12 and 13 (a
  * control's words: a button's, a menu's, a chip's), `body` 14 to 16 (words to read), `title` 17 and more (a heading).
  *
  * {{{
  *   if (Platform.remoteNavigation()) Theme.typeScale @= TypeScale.tv
  *   Theme.typeScale @= Theme.typeScale().copy(body = Some(16.0))
  * }}} */
final case class TypeScale(caption: Option[Double] = None, small: Option[Double] = None, body: Option[Double] = None,
                           title: Option[Double] = None, scale: Double = 1.0) {
  /** The size of words of role `role` that EveryUI sets at `own` points today. */
  def size(role: Option[Double], own: Double): Double = if (role.isEmpty) own * scale else role.get
}

object TypeScale {
  /** Every size a quarter larger, for a screen read from across a room. */
  val tv: TypeScale = TypeScale(scale = 1.25)
}

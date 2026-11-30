package everyui.theme

/** When what the keys move is drawn lit: a list's, a table's, a picker's or a menu's row under the cursor, a tab, a
  * day. `cursor` is asked with whether the focus is there (`focused`) and whether it is drawn as the keys draw it
  * (`keyed`: the keys moved it, a remote moves it, or a mouse resting on a menu's entry brought it), and says whether
  * the cursor is lit. `hover` says whether a mouse resting on a row shades it (never a finger, which rests nowhere, nor
  * on a television). Every row kind reads one rule (`Theme.lighting`, an instance's `lighting`), so a ruling about
  * lighting is a change of value, never of code.
  *
  * `Lighting.keys`, EveryUI's own (Matt's rulings of 2026-10-21 and 2026-11-29): where a pointer is used, the cursor
  * is lit only once the keys move it, so a list, a picker or a menu a click put up shows nothing lit; a remote's
  * always is. `Lighting.focus`: lit wherever the focus is, however it came. */
final case class Lighting(cursor: (Boolean, Boolean) => Boolean, hover: Boolean = true) {
  /** Whether the cursor is lit, as `cursor` says. */
  def lit(focused: Boolean, keyed: Boolean): Boolean = cursor(focused, keyed)
  /** Whether `c` is drawn lit with the focus, as `cursor` says of it: the focus on it, drawn as the keys draw it
    * (`Component.focusShown`). EveryUI's own rule asks only whether its focus is drawn, so a control that is never
    * focused never makes its `focused`. */
  def litOn(c: everyui.component.Component): Boolean =
    if (this eq Lighting.keys) c.focusShown() else cursor(c.focused(), c.focusShown())
}

object Lighting {
  /** The cursor lit once the keys have moved the focus (a remote's, always), and a resting mouse shading its row. */
  val keys: Lighting = Lighting((focused, keyed) => focused && keyed)
  /** The cursor lit wherever the focus is, a click's too, and a resting mouse shading its row. */
  val focus: Lighting = Lighting((focused, _) => focused)
}

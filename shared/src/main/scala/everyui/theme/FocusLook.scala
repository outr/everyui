package everyui.theme

import everyui.Color

/** How the focus is drawn where it is (`Theme.focusLook`): the ring round what has it (its colour, width and how far
  * outside the part it sits), and the fill under it. A field left None is drawn as each kind draws it today (a
  * button's accent ring 2.5 wide, a row's lit control colour); `Some` gives every kind that value. `fills` false keeps
  * the part's own ground under the focus, drawing the ring alone.
  *
  * The ring is drawn by the kinds that ring their focus (a button, a field's face, a chip, a switch, a wheel, a card's
  * header, an app's own component: `Focus.ring`, `Focus.decorate`), on their edge; a row, a cell, a tab and a menu's
  * entry fill only, so `fill` is theirs and `fills` false leaves them filled (they would show no focus otherwise). A
  * menu's current choice is half lit in the fill. `ringOffset` is how far outside its box the ring round an app's own
  * component sits, where the platform draws one there (a browser, Qt); EveryUI's own kinds ring their edge.
  *
  * {{{
  *   // NaboTV's Flutter look: a navy fill and a cyan ring
  *   Theme.focusLook @= FocusLook(ring = Some(Color.fromHex("00e5ff")), ringWidth = Some(3.0),
  *     fill = Some(Color.fromHex("1a2a4f")))
  * }}} */
final case class FocusLook(ring: Option[Color] = None, ringWidth: Option[Double] = None,
                           ringOffset: Option[Double] = None, fill: Option[Color] = None, fills: Boolean = true)

/** What each kind draws under the focus, the app's look (`Theme.focusLook`) over the kind's own: a kind passes what it
  * draws today, and draws that where the look leaves the field None. Read inside a binding, the binding follows the
  * look. */
object FocusLook {
  /** The ring's colour: the look's, else the kind's own (`own`: the accent for most). */
  def ringOf(own: Color): Color = Theme.focusLook().ring.getOrElse(own)
  /** The ring's width: the look's, else the kind's own (`own`: a button's 2.5). */
  def widthOf(own: Double): Double = Theme.focusLook().ringWidth.getOrElse(own)
  /** The fill under the focus of a kind that fills only (a row, a cell, a tab): the look's, else the kind's own
    * (`own`: the lit control colour for most). */
  def fillOf(own: Color): Color = Theme.focusLook().fill.getOrElse(own)
  /** The ground under the focus of a kind that also draws a ring (a button, a field's face, a chip): the look's fill,
    * else the kind's own lit ground (`own`); or, where the look says it `fills` not, its ground at rest (`rest`), the
    * ring alone showing the focus. */
  def groundOf(own: Color, rest: Color): Color = {
    val look = Theme.focusLook()
    if (!look.fills) rest else look.fill.getOrElse(own)
  }
}

package everyui.theme

import everyui.component.Component
import everyui.{Color, Shadow}

/** How the focus is drawn where it is (`Theme.focusLook`): the ring round what has it (its colour, width and how far
  * outside the part it sits), the fill under it, the glow about it and how much a card grows under it. A field left
  * None is drawn as each kind draws it today (a button's accent ring 2.5 wide, a row's lit control colour, no glow, no
  * growing); `Some` gives every kind that value. `fills` false keeps the part's own ground under the focus, drawing the
  * ring alone.
  *
  * The ring is drawn by the kinds that ring their focus (a button, a field's face, a chip, a switch, a wheel, a card's
  * header, an app's own component: `Focus.ring`, `Focus.decorate`), on their edge; a row, a cell, a tab and a menu's
  * entry fill only, so `fill` is theirs and `fills` false leaves them filled (they would show no focus otherwise). A
  * menu's current choice is half lit in the fill. `ringOffset` is how far outside its box the ring round an app's own
  * component sits, where the platform draws one there (a browser, Qt); EveryUI's own kinds ring their edge.
  *
  * `glow` is a light about what is ringed while its ring shows (a shadow its own shape: the kinds that ring their
  * focus, and an app's component `Focus.decorate`s); `grow` how much an app's component `Focus.decorate`s is drawn
  * larger under the focus (a card's 1.08), never on a Roku, which scales by resampling what it drew and blurs it. Both
  * add to what a part draws, so a part reads them as it is made: an app sets them as it starts.
  *
  * {{{
  *   // NaboTV's Flutter look: a navy fill, a cyan ring and a cyan glow about it
  *   Theme.focusLook @= FocusLook(ring = Some(Color.fromHex("00e5ff")), ringWidth = Some(3.0),
  *     fill = Some(Color.fromHex("1a2a4f")), glow = Some(Shadow(0.0, 0.0, 16.0, Color.fromHex("00e5ff").withAlpha(0.45))))
  * }}} */
final case class FocusLook(ring: Option[Color] = None, ringWidth: Option[Double] = None,
                           ringOffset: Option[Double] = None, fill: Option[Color] = None, fills: Boolean = true,
                           glow: Option[Shadow] = None, grow: Option[Double] = None)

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

  /** Whether the look gives a glow (`glow`), as a kind that rings its focus is made: only then does it `glow`. */
  def glowing: Boolean = Theme.focusLook().glow.nonEmpty

  /** `part` glowing in the look's glow while `lit` (while its ring shows), its own shadow (`own`) otherwise and where
    * the look's glow is taken away. Asked by a kind that rings its focus as it is made, where the look is `glowing`. */
  def glow(part: Component, lit: () => Boolean, own: Option[Shadow] = None): Unit =
    part.shadow := (if (lit()) Theme.focusLook().glow.orElse(own) else own)
}

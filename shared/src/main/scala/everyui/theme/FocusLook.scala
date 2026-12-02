package everyui.theme

import everyui.component.{Component, Container}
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
  * menu's current choice is half lit in the fill. `ringOffset` is how far outside its box the ring sits: the ring the
  * platform draws round an app's own component (a browser, Qt), and, read as they are made, the ring of every kind
  * that rings its focus, a table's cell ring and what `Focus.decorate` rings, each then a ring of its own outside the
  * part (which lets what it holds hang out of it); None rings each kind's edge, as today.
  *
  * `ink` colours the words and glyphs of what has the focus where a kind draws them apart (an icon button, a tab, a
  * chip, a tool's glyph), so they read on the look's fill. A text scroll's rail and a split's rule are drawn in the
  * ring's colour and width, and a slider's halo in the fill.
  *
  * `glow` is a light about what is ringed while its ring shows (a shadow its own shape: the kinds that ring their
  * focus, and an app's component `Focus.decorate`s); `grow` how much an app's component `Focus.decorate`s is drawn
  * larger under the focus (a card's 1.08), never on a Roku, which scales by resampling what it drew and blurs it. Both
  * add to what a part draws, so a part reads them as it is made: an app sets them as it starts.
  *
  * {{{
  *   // NaboTV's Flutter look: a navy fill, a cyan ring and a cyan glow about it
  *   Theme.focusLook @= FocusLook(ring = Some(Color.fromHex("00e5ff")), ringWidth = Some(3.0),
  *     fill = Some(Color.fromHex("1a2a4f")), glow = Some(Shadow(0.0, 0.0, 16.0,
  *     Color.fromHex("00e5ff").withAlpha(0.45))))
  * }}} */
final case class FocusLook(ring: Option[Color] = None, ringWidth: Option[Double] = None,
                           ringOffset: Option[Double] = None, fill: Option[Color] = None, fills: Boolean = true,
                           glow: Option[Shadow] = None, grow: Option[Double] = None, ink: Option[Color] = None)

/** What each kind draws under the focus, the app's look (`Theme.focusLook`) over the kind's own: a kind passes what it
  * draws today, and draws that where the look leaves the field None. Read inside a binding, the binding follows the
  * look. */
object FocusLook {
  /** The ring's colour: the look's, else the kind's own (`own`: the accent for most). */
  def ringOf(own: Color): Color = Theme.focusLook().ring.getOrElse(own)
  /** The ring's width: the look's, else the kind's own (`own`: a button's 2.5). */
  def widthOf(own: Double): Double = Theme.focusLook().ringWidth.getOrElse(own)
  /** The colour of the words and the glyph of what has the focus (an icon button's glyph, a tab's words, a chip's):
    * the look's `ink`, else the kind's own (`own`: the words' colour for most). */
  def inkOf(own: Color): Color = Theme.focusLook().ink.getOrElse(own)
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

  /** Whether the look sets the ring off from what it rings (`ringOffset`), as a kind that rings its focus is made: only
    * then does it ring itself outside (`ringOutside`). */
  def offset: Boolean = Theme.focusLook().ringOffset.nonEmpty

  /** `part`'s ring drawn outside it, as far out as the look's `ringOffset` (a ring of its own, `width` wide in `colour`
    * while `lit`, its corner the part's grown with it, the pointer going through it), rather than on its edge, the
    * part then keeping its edge at rest (`onEdge`); not where the part cannot hold it, which lays out what it holds
    * or cuts it to its box by asking (`clipsToBox`), and rings its edge as before. What it holds may then
    * hang out of it (`clipsToBox` Some(false)), as the ring does. Asked by a kind that rings its focus as it is made,
    * where the look sets an `offset`. */
  def ringOutside(part: Container, lit: () => Boolean, colour: () => Color, width: () => Double): Unit =
    if (part.layout().isEmpty && !part.clipsToBox().contains(true)) {
      part.clipsToBox @= Some(false)
      val ring = new OutsideRing
      // from the part's edge out to the ring's far side: the offset, then the ring, drawn inside its own box
      val reach = () => Theme.focusLook().ringOffset.getOrElse(0.0) + width()
      ring.position.left := -reach()
      ring.position.top := -reach()
      ring.size.width := part.size.width() + reach() * 2.0
      ring.size.height := part.size.height() + reach() * 2.0
      ring.radius := (if (part.radius() > 0.0) part.radius() + reach() else 0.0)
      ring.borderColor := colour()
      ring.borderWidth := (if (lit()) width() else 0.0)
      everyui.render.Gestures.passThrough(ring.node)
      part.children += ring
    }

  /** Whether `part` rings its focus on its own edge, as every kind does where the look sets no offset; false where it
    * holds its ring outside it (`ringOutside`), its edge then at rest. Read in a kind's binding, it asks after its
    * ring only where the look sets an offset. */
  def onEdge(part: everyui.component.Component): Boolean = Theme.focusLook().ringOffset.isEmpty || (part match {
    case box: Container => !box.children().exists {
      case _: OutsideRing => true
      case _ => false
    }
    case _ => true
  })
}

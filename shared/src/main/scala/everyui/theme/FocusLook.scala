package everyui.theme

import everyui.Color

/** How the focus is drawn where it is (`Theme.focusLook`): the ring round what has it (its colour, width and how far
  * outside the part it sits), and the fill under it. A field left None is drawn as each kind draws it today (a
  * button's accent ring 2.5 wide, a row's lit control colour); `Some` gives every kind that value. `fills` false keeps
  * the part's own ground under the focus, drawing the ring alone.
  *
  * {{{
  *   // NaboTV's Flutter look: a navy fill and a cyan ring
  *   Theme.focusLook @= FocusLook(ring = Some(Color.fromHex("00e5ff")), ringWidth = Some(3.0),
  *     fill = Some(Color.fromHex("1a2a4f")))
  * }}} */
final case class FocusLook(ring: Option[Color] = None, ringWidth: Option[Double] = None,
                           ringOffset: Option[Double] = None, fill: Option[Color] = None, fills: Boolean = true)

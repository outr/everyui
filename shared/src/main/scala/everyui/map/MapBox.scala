package everyui.map

import everyui.event.Modifiers

/** A box drawn on a map with a shift-drag (`MapView.boxed`, where `boxSelect` is on): the part of the Earth it covers,
  * and the modifier keys held as the drag began (shift, and any others, so an app can add to a selection with one and
  * take from it with another). */
case class MapBox(bounds: LatLngBounds, modifiers: Modifiers)

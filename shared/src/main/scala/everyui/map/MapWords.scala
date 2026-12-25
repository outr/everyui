package everyui.map

import everyui.i18n.{Icu, Words}

/** What a map says, in the language in use (Words' eleven languages): an app gives its own wording or another language
  * with `Words.add` under these keys ("map.map", …). */
private[everyui] object MapWords {
  /** The map's name where the app gives it none (`MapView.label`). */
  def map: String = Words("map.map")
  /** A marker, and a shape, with nothing of its own to say. */
  def marker: String = Words("map.marker")
  def shape: String = Words("map.shape")
  /** What the keys go through, before they are on any of it. */
  def features: String = Words("map.features")
  /** A cluster's tip: "12 here". */
  def here(n: Int): String = Words("map.here").replace("{n}", n.toString)
  /** A cluster to a screen reader: "12 markers", and what a press does to it. */
  def markers(n: Int): String = Icu.format(Words("map.markers"), Map("n" -> n.toString))
  def opens: String = Words("map.opens")
}

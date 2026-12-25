package everyui.widget

/** What one placed widget asks for each time it is drawn: its id, its kind's key, its size, the choices it was set to
  * draw from, whether it shows counts alone (no subjects or names), and whether the device is in its dark mode.
  * `width` and `height` are the room the launcher gives it, in points, the least it may be shown at in its size (0
  * where the launcher has not said), less the ground's own margin (`WidgetRequest.margin`, or a cell's: `marginOf`): a
  * kind leaves out what would not fit there (a caption under a count) rather than have it cut short. `settings` has the
  * option of each of the kind's settings (`WidgetKind.settings`) by its key: the one chosen in the configure screen
  * where it is still offered, the setting's default otherwise (`WidgetSetup.settled`); of a setting whose options are
  * asked for (`WidgetSetting.asked`), the one chosen whether or not it still is. `chosen` has those chosen alone, as they
  * were kept: a setting never chosen is not in it, and one chosen that is no longer offered still is (0.1.119).
  * `textScale` is the text size the person chose for the device, 1 as it comes, which the widget's words are drawn at
  * (0.1.116). A widget not placed yet, whose look is asked for the launcher's question (`Widgets.pin`), has the id 0. */
case class WidgetRequest(id: Int, kind: String, size: WidgetSize, choices: Set[String], countsOnly: Boolean,
                         dark: Boolean, width: Double = 0.0, height: Double = 0.0,
                         settings: Map[String, String] = Map.empty, textScale: Double = 1.0,
                         chosen: Map[String, String] = Map.empty)

object WidgetRequest {
  /** How far in from the widget's edge its content starts, on each side, in points. */
  val margin: Double = 12.0
  /** A cell's (`WidgetSize.Cell`), which has little room to give away. */
  val cellMargin: Double = 4.0

  /** The margin of a widget of `size`. */
  def marginOf(size: WidgetSize): Double = if (size == WidgetSize.Cell) cellMargin else margin
}

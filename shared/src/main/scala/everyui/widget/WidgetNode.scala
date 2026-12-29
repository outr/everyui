package everyui.widget

import everyui.font.MaterialIcon

/** What a home-screen widget shows: words, a picture, rows and columns of them, a button, a scrolling list. It is not
  * a `Component` tree: a launcher draws a widget in its own process, from what the platform lets an app describe
  * (RemoteViews on Android, SwiftUI in a WidgetKit extension), so only what both can show is here. Each part's
  * `label` is what a screen reader says for it where the words alone would not do.
  *
  * A list (`Items`) belongs in a column, one to a widget; Android before 12 shows its first rows without scrolling. A
  * tap in one of its rows opens the app (`WidgetTap.Open`); an `Action` there does nothing. */
enum WidgetNode {
  /** Words in a style and a colour, `lines` at most (0 for any number), cut short with an ellipsis past them. */
  case Text(words: String, style: WidgetText = WidgetText.Body, colour: WidgetColour = WidgetColour.Text,
            lines: Int = 1, label: String = "")
  /** A picture `size` points square. */
  case Picture(source: WidgetPicture, size: Double, label: String = "")
  /** Parts side by side, `gap` points apart, on a tinted card where it has a `ground`; those lower than the highest in
    * its middle, or at its top (`align`, 0.1.108). */
  case Row(parts: Vector[WidgetNode], gap: Double = 8.0, tap: Option[WidgetTap] = None,
           ground: Option[WidgetGround] = None, align: WidgetAlign = WidgetAlign.Centre)
  /** Parts one above another, `gap` points apart, on a tinted card where it has a `ground`. */
  case Column(parts: Vector[WidgetNode], gap: Double = 4.0, tap: Option[WidgetTap] = None,
              ground: Option[WidgetGround] = None)
  /** A button in the accent, with its words and an icon before them. */
  case Button(label: String, icon: Option[MaterialIcon], tap: WidgetTap)
  /** A scrolling list of rows, filling what its column leaves; `empty` is said where it has none. */
  case Items(rows: Vector[WidgetNode], empty: String)
  /** The room left in its row or column, pushing what follows it to the far end. */
  case Spacer
  /** `node` with the size of every `Text` in it (a list's rows' too, which grow with their words) times `scale`,
    * held to `WidgetNode.leastScale`..`mostScale`; a `Scaled` within it multiplies again, the product held the
    * same. A widget's text size, chosen for it in its configure screen (`WidgetSetting`), usually wraps its whole
    * tree. Pictures, gaps and a button's words keep their size. */
  case Scaled(scale: Double, node: WidgetNode)
  /** `node` with a soft dark shadow under every `Text` in it (a list's rows' too), as a launcher draws under its icons'
    * names, so that light words read on any wallpaper (0.1.141): for a widget with no ground, its words usually in
    * `WidgetColour.Exact(Color.White)`. The shadow's room, 2 points at each side of the words and under them, is theirs.
    * A button's words, on its own ground, have none, and nor does a notice (`NoticeView`), which is on Android's. */
  case Shadowed(node: WidgetNode)
  /** `node` moving as a notice that shows it is first drawn (`NoticeView`, Android's, 0.1.111): the notice shown again
    * draws it anew, so one shown again without it stands still. A home-screen widget, whose launcher draws it when it
    * likes, draws `node` as it is, and so does a notice where the person has turned animations off. */
  case Animated(motion: WidgetMotion, node: WidgetNode)
  /** A line 1 dp high across the column it is in (0.1.111), between its rows: the muted words' colour, faint, light or
    * dark as they are. A column's gap is on both sides of it as of any part: 0 where rows are to touch it. In a row it is
    * nothing, and takes no gap. */
  case Divider
  /** `node` at least `least` dp high (0.1.111), its parts in the middle of that height, and higher where they need it: rows
    * of one height whatever they say. The height is the whole part's, its card, its padding and its tap's frame in it, so
    * the card and the tap fill it. It holds at any text size, which may make the words outgrow it. A pressed row of an
    * opened notice is never under 48. A list (`Items`) of a home-screen widget, which fills what its column leaves,
    * keeps to that. */
  case Heightened(least: Double, node: WidgetNode)
}

object WidgetNode {
  /** The least and the most a `Scaled` multiplies its words' size by. */
  val leastScale: Double = 0.5
  val mostScale: Double = 2.0

  /** `scale` held to `leastScale`..`mostScale`, and 1 where it is not a number. */
  def scale(scale: Double): Double =
    if (scale.isNaN) 1.0 else math.max(leastScale, math.min(mostScale, scale))

  /** The most a `Heightened` holds a part to. */
  val mostHeight: Double = 1000.0

  /** `least` held to 0..`mostHeight`, and 0, which asks for nothing, where it is not a number. */
  def height(least: Double): Double = if (least.isNaN) 0.0 else math.max(0.0, math.min(mostHeight, least))

  /** `node` without the `Scaled`, the `Shadowed` and the `Animated` around it: what it draws as, at whatever size. */
  def bare(node: WidgetNode): WidgetNode = node match {
    case Scaled(_, inner) => bare(inner)
    case Shadowed(inner) => bare(inner)
    case Animated(_, inner) => bare(inner)
    case other => other
  }

  /** `node` without any `Heightened` around it either: the words, the picture, the row or the column it is. */
  def core(node: WidgetNode): WidgetNode = bare(node) match {
    case Heightened(_, inner) => core(inner)
    case other => other
  }

  /** The parts of a row that are drawn in it: all but a `Divider`. */
  def beside(parts: Vector[WidgetNode]): Vector[WidgetNode] = parts.filter(p => bare(p) != Divider)

  /** Whether `node` can be given a least height as it is, its parts in the middle of it: a column, or a row whose parts
    * stand by their middles. Anything else is put in one first. */
  def heightens(node: WidgetNode): Boolean = core(node) match {
    case _: Column => true
    case Row(_, _, _, _, align) => align == WidgetAlign.Centre
    case _ => false
  }

  /** Whether a row with `parts` has room to fill: a `Spacer`, a column, or a row that has either, through `Scaled`,
    * `Animated` and `Heightened`. Such a row within a row shares the outer row's width, as a column does, where one with none is as
    * wide as its parts, so a tapped row of a bar, a column of words and a `Spacer` beside a check box takes the room the box
    * leaves rather than cutting its words short. */
  def stretches(parts: Vector[WidgetNode]): Boolean = parts.exists(p => stretching(p))

  private def stretching(node: WidgetNode): Boolean = node match {
    case Spacer => true
    case _: Column => true
    case Row(inner, _, _, _, _) => stretches(inner)
    case Scaled(_, inner) => stretching(inner)
    case Shadowed(inner) => stretching(inner)
    case Animated(_, inner) => stretching(inner)
    case Heightened(_, inner) => stretching(inner)
    case _ => false
  }

  /** `node` with nothing in it moving: each `Animated` what it holds. */
  def still(node: WidgetNode): WidgetNode = node match {
    case row: Row => row.copy(parts = row.parts.map(still))
    case column: Column => column.copy(parts = column.parts.map(still))
    case Items(rows, empty) => Items(rows.map(still), empty)
    case Scaled(by, inner) => Scaled(by, still(inner))
    case Shadowed(inner) => Shadowed(still(inner))
    case Animated(_, inner) => still(inner)
    case Heightened(least, inner) => Heightened(least, still(inner))
    case other => other
  }
}

package everyui.list

import everyui.Color
import everyui.component.Container
import everyui.component.types.Semantics
import everyui.theme.{FocusLook, Theme}
import reactify.*

/** One row of a `VirtualList`, made once and handed item after item as the list scrolls: bind what it shows to `item`
  * (`content := item().map(_.name).getOrElse("")`) rather than reading it once. The list sets the rest: where it is
  * (`index`), whether it is chosen (`selected`), under the cursor (`current`), in a list that has the focus
  * (`active`), with the focus drawn (`cursorShown`: the keys moving it, or a remote), being renamed (`editing`: hide
  * the label, an editor sits over it), and how a drag would drop onto it (`drop`). The row's own background and edge
  * show the selection, and the cursor while the focus is drawn.
  *
  * Over a source (a server's paged rows), a row not come yet is drawn by the list's `placeholder` instead, unless the
  * list has none: then this row shows it with no item (`present` false). */
class ListRow[T] extends Container {
  val item: Var[Option[T]] = own(Var(None))
  val index: Var[Int] = own(Var(-1))
  val selected: Var[Boolean] = own(Var(false))
  val current: Var[Boolean] = own(Var(false))
  val active: Var[Boolean] = own(Var(false))
  val cursorShown: Var[Boolean] = own(Var(false))
  val editing: Var[Boolean] = own(Var(false))
  val drop: Var[Option[DropPosition]] = own(Var(None))
  /** Whether its item is the one in use of a "pick one of these" list (`VirtualList.inUse`): drawn in an accent ring
    * on a faint accent ground, which the cursor's ground covers while it is on the row; a row's words follow it in the
    * accent too (`HighlightRow`'s do). */
  val inUse: Var[Boolean] = own(Var(false))
  /** Whether a hovering pointer (a mouse, never a finger, which rests nowhere) is on it, where its list shades the row
    * under one (`VirtualList.hoverShades`: a picker's rows, a `RichList`'s, a `VirtualTable`'s). Set by the list, which
    * follows the pointer over its rows, so a row hears no pointer of its own. */
  val hovered: Var[Boolean] = own(Var(false))
  /** Words for more than the row shows (`Decoration.tooltip`), which the list shows in a tip as the pointer or the
    * cursor rests on the row, or a finger is held on it, and gives a screen reader as its description: a row binds it to
    * its item's. None is no tip. A row with a view for its tip (`tipView`) shows that instead, wherever views are drawn:
    * the view wins, and these words are then only what a screen reader hears. */
  val tip: Var[Option[String]] = own(Var(None))
  /** Whether the row has an item to show. */
  val present: Val[Boolean] = own(Val(item().nonEmpty))

  /** `part` of this row (an avatar, a box) made its checkbox: a click or a tap on it puts the row among its list's
    * chosen rows or takes it out (`VirtualList.toggleRow`), with no modifier held; Shift with it, the rows from the last
    * one chosen. The click goes no further: the row is neither chosen alone nor activated. */
  def checks(part: everyui.component.Component): Unit = part.event.click.attach { e =>
    e.consume()
    parent() match {
      case Some(list: VirtualList[T] @unchecked) => list.toggleRow(index(), e.shift)
      case _ => ()
    }
  }

  /** Whether this row stands in for one not come (a `PlaceholderRow`). */
  def standsIn: Boolean = false

  /** Where an editor over this row starts, from its start edge (the right, right to left): where the label does. */
  def editStart: Double = VirtualList.defaults.look().inset

  // an option of its list to a screen reader, chosen or not, named by its words, unless a kind says otherwise
  override private[everyui] def impliedRole: String = "option"
  semantics := Semantics(selected = Some(selected()))
  backgroundColor := ListRow.fill(selected(), current() && cursorShown(), active(), drop().contains(DropPosition.Into),
    inUse(), hovered())
  borderWidth := (if (inUse()) ListRow.inUseRing else if (current() && cursorShown()) 1.0 else 0.0)
  borderColor := (if (inUse()) Theme.accent() else FocusLook.ringOf(Theme.accent()))

  override def kind: String = "ListRow"
}

object ListRow {
  /** Where a piece `length` long that starts `start` from a row's start goes, from its left, in a row `width` wide:
    * the same in a left-to-right language, from the right in a right-to-left one. */
  def along(start: Double, length: Double, width: Double): Double =
    if (everyui.i18n.Direction.rtl()) width - start - length else start

  /** Space before the label. */
  val inset: Double = 8.0

  /** How thick the ring round the row in use is (`inUse`). */
  val inUseRing: Double = 1.5

  /** A row's background: the accent, faintly, where it is chosen in a list with the focus; the lit control colour where
    * it is chosen in one without, or under the cursor, or a drop would go into it; the lit control colour, lighter, under
    * a hovering pointer (`hovered`); the accent, fainter still, where it is the one in use. */
  def fill(selected: Boolean, current: Boolean, active: Boolean, into: Boolean, inUse: Boolean = false,
           hovered: Boolean = false): Color =
    if (into) Theme.accent().withAlpha(0.45)
    else if (selected && active) Theme.accent().withAlpha(0.3)
    else if (selected) Theme.controlLit()
    else if (current && active) FocusLook.fillOf(Theme.control())
    else if (hovered) Theme.controlLit().withAlpha(0.6)
    else if (inUse) Theme.accent().withAlpha(0.12)
    else Color.Clear
}

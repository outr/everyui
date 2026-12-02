package everyui.list

import everyui.component.MaterialIconView
import everyui.component.types.FontWeight
import everyui.theme.Theme
import reactify.*

/** A row of a `GroupedList`: a group's header (a chevron, its title, how many it holds), or a result under it (the
  * matched line, its matches lit). */
class GroupRow[T](results: GroupedList[T]) extends ListRow[GroupLine[T]] {
  private val header: Val[Boolean] = own(Val(item().exists(_.item.isEmpty)))
  private val chevron = new MaterialIconView(results.opened, results.chevronSide) {
    icon := (if (item().exists(_.expanded)) results.opened
      else if (everyui.i18n.Direction.rtl()) results.closedBackward else results.closedOnward)
    color := Theme.muted()
    visible := header()
    position.left := ListRow.along(results.rowInset, results.chevronSide, GroupRow.this.size.width())
    position.top := (GroupRow.this.size.height() - results.chevronSide) / 2.0
  }
  val title: RowLabel = new RowLabel(item().map(_.group.title).getOrElse(""),
    Decoration(icon = item().flatMap(_.group.icon), weight = FontWeight.SemiBold,
      badge = item().map(_.group.items.size.toString).getOrElse("")),
    GroupRow.this.size.width() - results.rowInset - results.chevronRoom, GroupRow.this.size.height())
  val line: MatchText = new MatchText(GroupRow.this.size.width() - results.resultIndent - results.resultEnd,
    GroupRow.this.size.height())
  title.position.left := ListRow.along(results.rowInset + results.chevronRoom, title.size.width(), size.width())
  title.visible := header()
  line.position.left := ListRow.along(results.resultIndent, line.size.width(), size.width())
  line.visible := !header()
  line.text := item().flatMap(_.item).map(results.textOf).getOrElse("")
  line.spans := item().flatMap(_.item).map(results.spansOf).getOrElse(Nil)
  line.lead := item().flatMap(_.item).map(results.leadOf).getOrElse("")
  children ++= List(chevron, title, line)
  // a header's words read whole in its tip where they are cut short (a row is a line tall)
  tip := (if (header()) title.cut() else None)

  override def kind: String = "GroupRow"
}

object GroupRow {
  /** How far a result is indented under its header. */
  val indent: Double = 34.0
}

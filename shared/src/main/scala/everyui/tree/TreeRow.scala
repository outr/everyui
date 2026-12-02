package everyui.tree

import everyui.component.MaterialIconView
import everyui.font.MaterialIcon
import everyui.list.{Decoration, ListRow, RowLabel}
import everyui.theme.Theme
import reactify.*

/** A row of a `Tree`: indented by its depth, a chevron where the node opens (an hourglass while its children load), a
  * tick box where it has one (ticked, empty or mixed), and
  * the node's label dressed as the tree's `decorate` says. */
class TreeRow[T](tree: Tree[T]) extends ListRow[TreeLine[T]] {
  override private[everyui] def impliedRole: String = "treeitem"
  private val depth: Val[Int] = own(Val(item().map(_.depth).getOrElse(0)))
  private val start: Val[Double] = own(Val(tree.rowInset + depth() * tree.indent()))
  private val chevron = new MaterialIconView(tree.closedOnward, tree.chevronSide) {
    icon := item().fold(tree.closedOnward)(l =>
      if (l.loading) MaterialIcon.HourglassEmpty else if (l.expanded) tree.opened
      else if (everyui.i18n.Direction.rtl()) tree.closedBackward else tree.closedOnward)
    color := Theme.muted()
    visible := item().exists(_.expandable)
    position.left := ListRow.along(start(), tree.chevronSide, TreeRow.this.size.width())
    position.top := (TreeRow.this.size.height() - tree.chevronSide) / 2.0
  }
  // the tick box, where the node has one, and where the label starts after it
  private val boxed: Val[Double] = own(Val(if (item().exists(_.check.nonEmpty)) tree.boxSide + tree.boxGap else 0.0))
  val box: MaterialIconView = new MaterialIconView(tree.unticked, tree.boxSide) {
    icon := item().flatMap(_.check).fold(tree.unticked)(c =>
      if (c == CheckState.Checked) tree.ticked
      else if (c == CheckState.Mixed) MaterialIcon.IndeterminateCheckBox else tree.unticked)
    color := (if (item().flatMap(_.check).exists(_ != CheckState.Unchecked)) Theme.accent() else Theme.muted())
    visible := item().exists(_.check.nonEmpty)
    position.left := ListRow.along(start() + tree.chevronSide + tree.chevronGap, tree.boxSide,
      TreeRow.this.size.width())
    position.top := (TreeRow.this.size.height() - tree.boxSide) / 2.0
  }
  val label: RowLabel = new RowLabel(
    if (editing()) "" else item().flatMap(_.value).map(tree.labelOf).getOrElse(""),
    item().flatMap(_.value).map(v => tree.decorate()(v)).getOrElse(Decoration.plain),
    TreeRow.this.size.width() - start() - tree.chevronSide - tree.chevronGap - boxed(), TreeRow.this.size.height())
  label.position.left := ListRow.along(start() + tree.chevronSide + tree.chevronGap + boxed(), label.size.width(),
    size.width())
  children ++= List(chevron, box, label)
  // the app's words for it, else its own where they are cut short
  tip := item().flatMap(_.value).flatMap(v => tree.decorate()(v).tooltip).orElse(label.cut())

  override def editStart: Double = start() + tree.chevronSide + tree.chevronGap + boxed() + label.textStart
  override def kind: String = "TreeRow"
}

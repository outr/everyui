package everyui.list

import everyui.component.{Component, Sight}

/** What shows of `row` in `list` (`VirtualList.sightOf`), what is made in it at most `wide` wide. */
private[list] final class RowSight(list: VirtualList[?], row: ListRow[?], wide: () => Double) extends Sight {
  private def at: Int = row.index.get
  // (a row put away has no place)
  private def placed: Boolean = at >= 0 && at < list.count

  def top: Double = if (placed) list.offset.get - list.top(at) else 0.0
  def height: Double = list.size.height.get
  def tall: Double = if (placed) list.heightAt(at) else 0.0
  def width: Double = wide()
  def followsEnd: Boolean = list.followsEnd.get
  def below(part: Component): Double = part.absoluteTop - list.absoluteTop
  def keep(part: Component): Unit = if (placed) list.keepPart(row, part)
  def settle(): Unit = list.settleNow()
}

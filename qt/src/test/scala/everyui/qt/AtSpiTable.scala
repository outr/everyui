package everyui.qt

/** What a reader read of a table (its table interface): its rows and columns, the cell at each row and column, each
  * cell's index and the row and column read back from it, and each column's and each row's header. */
case class AtSpiTable(rows: Int, columns: Int, cells: Map[(Int, Int), Option[AtSpiNode]], indexes: Map[(Int, Int), Int],
                      back: Map[Int, (Int, Int)], columnHeaders: Vector[Option[AtSpiNode]],
                      rowHeaders: Vector[Option[AtSpiNode]])

object AtSpiTable {
  /** Everything a reader reads of table `n`. */
  def of(r: AtSpi, n: AtSpiNode): AtSpiTable = {
    val (rows, columns) = (r.rowCount(n), r.columnCount(n))
    val places = for (row <- 0 until math.max(rows, 0); column <- 0 until math.max(columns, 0)) yield (row, column)
    val indexes = places.map(p => p -> r.indexAt(n, p._1, p._2)).toMap
    AtSpiTable(rows, columns, places.map(p => p -> r.cellAt(n, p._1, p._2)).toMap, indexes,
      indexes.values.map(i => i -> (r.rowAt(n, i), r.columnAt(n, i))).toMap,
      (0 until math.max(columns, 0)).toVector.map(r.columnHeader(n, _)),
      (0 until math.max(rows, 0)).toVector.map(r.rowHeader(n, _)))
  }
}

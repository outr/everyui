package everyui.qt

/** What a reader read of a table's cell (its table cell interface): its row and column, its spans (rows, columns), its
  * table, and the header cells of its column and of its row. */
case class AtSpiCell(position: (Int, Int), spans: (Int, Int), table: Option[AtSpiNode], columnHeaders: List[AtSpiNode],
                     rowHeaders: List[AtSpiNode])

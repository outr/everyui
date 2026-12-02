package everyui.qt

/** What a reader (AtSpi) read of an object of an app's tree: how deep it is under its window, its role, name, states,
  * place on the screen and in its window, interfaces, words (where it has a text interface) and where its first letter
  * is, value, least and most (where it has a value interface), parent, actions, attributes, relations, and what it is
  * as a table's cell (where it has a table cell interface). */
case class AtSpiRead(node: AtSpiNode, depth: Int, role: String, name: String, states: Set[String],
                     extents: (Int, Int, Int, Int), interfaces: List[String], text: String,
                     value: (Double, Double, Double), parent: Option[AtSpiNode], actions: List[String],
                     inWindow: (Int, Int, Int, Int) = (0, 0, 0, 0), letter: (Int, Int, Int, Int) = (0, 0, 0, 0),
                     attributes: Map[String, String] = Map.empty, relations: List[(Int, List[AtSpiNode])] = Nil,
                     cell: Option[AtSpiCell] = None)

object AtSpiRead {
  /** Everything a reader reads of `n`, `depth` under its window. */
  def of(r: AtSpi, n: AtSpiNode, depth: Int): AtSpiRead = {
    val faces = r.interfaces(n)
    val text = faces.contains("Text")
    AtSpiRead(n, depth, r.role(n), r.name(n), r.states(n), r.extents(n), faces,
      if (text) r.text(n) else "",
      if (faces.contains("Value")) r.value(n) else (Double.NaN, Double.NaN, Double.NaN),
      r.parent(n), if (faces.contains("Action")) r.actions(n) else Nil, r.extents(n, 1),
      if (text) r.letter(n, 0) else (0, 0, 0, 0), r.attributes(n), r.relations(n),
      if (faces.contains("TableCell")) Some(AtSpiCell(r.cellPosition(n), r.cellSpans(n), r.cellTable(n),
        r.columnHeaderCells(n), r.rowHeaderCells(n))) else None)
  }
}

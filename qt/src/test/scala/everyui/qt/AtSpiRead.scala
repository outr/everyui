package everyui.qt

/** What a reader (AtSpi) read of an object of an app's tree: how deep it is under its window, its role, name, states,
  * place on the screen, interfaces, words (where it has a text interface), value, least and most (where it has a value
  * interface), parent and actions. */
case class AtSpiRead(node: AtSpiNode, depth: Int, role: String, name: String, states: Set[String],
                     extents: (Int, Int, Int, Int), interfaces: List[String], text: String,
                     value: (Double, Double, Double), parent: Option[AtSpiNode], actions: List[String])

object AtSpiRead {
  /** Everything a reader reads of `n`, `depth` under its window. */
  def of(r: AtSpi, n: AtSpiNode, depth: Int): AtSpiRead = {
    val faces = r.interfaces(n)
    AtSpiRead(n, depth, r.role(n), r.name(n), r.states(n), r.extents(n), faces,
      if (faces.contains("Text")) r.text(n) else "",
      if (faces.contains("Value")) r.value(n) else (Double.NaN, Double.NaN, Double.NaN),
      r.parent(n), if (faces.contains("Action")) r.actions(n) else Nil)
  }
}

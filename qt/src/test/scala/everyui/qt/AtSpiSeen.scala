package everyui.qt

/** A run of an app read by a screen reader (QtAccessSpec): the app's log, the names of the apps the registry knew
  * (the app, and any process of Qt WebEngine's that says itself), the app's windows, everything read under them as its
  * walk waited (depth first), the events heard, the objects shown as alerts meanwhile (role and name: an
  * announcement before Qt 6.8), what was found at named points of the screen (and of a window, in its coordinates, as
  * Orca asks), the app's windows read again later (a popover opened), each with everything under it, and its tables. */
case class AtSpiSeen(ran: QtOnDisplay.Ran, apps: List[String], windows: List[AtSpiNode], tree: List[AtSpiRead],
                     events: List[AtSpiEvent], alerts: List[(String, String)], hits: Map[String, Option[AtSpiNode]],
                     later: List[(AtSpiNode, List[AtSpiRead])], tables: Map[AtSpiNode, AtSpiTable] = Map.empty,
                     windowHits: Map[String, Option[AtSpiNode]] = Map.empty) {
  def clue: String = tree.map(r => "  " * r.depth + r.role + " \"" + r.name + "\" " + r.extents + " " +
    r.states.toList.sorted.mkString(",") + (if (r.text.nonEmpty) " text=\"" + r.text + "\"" else "") +
    (if (r.attributes.nonEmpty) " attributes=" + r.attributes else "") +
    (if (r.relations.nonEmpty) " relations=" + r.relations else "") +
    r.cell.map(" " + _).getOrElse("") +
    " " + r.node.path).mkString("\n") +
    "\ntables: " + tables +
    "\napps: " + apps + "\nevents:\n" + events.mkString("\n") + "\nalerts: " + alerts + "\nlog:\n" +
    ran.lines.takeRight(30).mkString("\n")
  def find(role: String, name: String): Option[AtSpiRead] = tree.find(r => r.role == role && r.name == name)
  def at(n: AtSpiNode): Option[AtSpiRead] = tree.find(_.node == n)
  /** Whether `n` is under `of`, by the reader's walk down from the window. */
  def under(n: AtSpiRead, of: AtSpiRead): Boolean = {
    val from = tree.indexOf(of)
    val to = tree.indexOf(n)
    from >= 0 && to > from && tree.slice(from + 1, to + 1).forall(_.depth > of.depth)
  }
}

package everyui.qt

import everyui.tray.{DBusConnection, DBusPath, DBusStruct, DBusVariant}

/** A screen reader's view of the apps on an AT-SPI bus (`path`, an AtSpiBus's), read as Orca reads it, over EveryUI's own
  * D-Bus client: the tree of each app (roles, names, descriptions, states, places on the screen, words, values,
  * actions, relations, attributes), and the events they tell (the focus, a state, the caret, words changed, a window
  * active, an announcement), heard from the moment it connects: it says what it listens for to the registry, as a
  * reader does, which is what makes Qt tell them. Every answer waited for, five seconds at most. */
class AtSpi(path: String) {
  private val bus: DBusConnection = DBusConnection.open(path, f => f()).getOrElse(throw new IllegalStateException(
    "no connection to the AT-SPI bus at " + path))
  private val heard = new java.util.concurrent.ConcurrentLinkedQueue[AtSpiEvent]()
  private val Registry = "org.a11y.atspi.Registry"
  private val Root = "/org/a11y/atspi/accessible/root"
  private val Prefix = "org.a11y.atspi."

  bus.onSignal { m =>
    if (m.interface.startsWith(Prefix + "Event.")) {
      val b = m.body
      def int(i: Int): Int = b.lift(i) match {
        case Some(n: Int) => n
        case _ => 0
      }
      heard.add(AtSpiEvent(m.interface.stripPrefix(Prefix + "Event."), m.member, AtSpiNode(m.sender, m.path),
        b.headOption.map(_.toString).getOrElse(""), int(1), int(2), b.lift(3) match {
          case Some(v: DBusVariant) => v.value
          case other => other.getOrElse("")
        }))
    }
  }
  List("Object", "Focus", "Window").foreach(k => bus.addMatch("type='signal',interface='" + Prefix + "Event." + k + "'"))

  /** Whether the registry answers. */
  def registryUp: Boolean = bus.ask(DBusConnection.Bus, DBusConnection.BusPath, DBusConnection.Bus, "NameHasOwner", "s",
    List(Registry)).exists(_.body.headOption.contains(true))

  /** What a reader listens for, said to the registry (at-spi2 2.62 takes the event and what it wants of it; older ones
    * the event alone). */
  def listen(events: String*): Unit = events.foreach { e =>
    val r = "/org/a11y/atspi/registry"
    bus.ask(Registry, r, Prefix + "Registry", "RegisterEvent", "sass", List(e, Vector.empty[String], ""))
      .orElse(bus.ask(Registry, r, Prefix + "Registry", "RegisterEvent", "s", List(e)))
      .getOrElse(throw new IllegalStateException("the registry did not take " + e))
  }

  /** Every event heard so far, the first heard first. */
  def events: List[AtSpiEvent] = heard.toArray(new Array[AtSpiEvent](0)).toList

  private def ask(n: AtSpiNode, interface: String, member: String, signature: String = "",
                  args: List[Any] = Nil): Option[List[Any]] =
    bus.ask(n.bus, n.path, Prefix + interface, member, signature, args).map(_.body)

  private def property(n: AtSpiNode, interface: String, name: String): Option[Any] =
    bus.ask(n.bus, n.path, "org.freedesktop.DBus.Properties", "Get", "ss", List(Prefix + interface, name))
      .flatMap(_.body.headOption).collect { case v: DBusVariant => v.value }

  private def nodes(v: Any): List[AtSpiNode] = v match {
    case items: Vector[?] => items.toList.collect {
      case DBusStruct(List(name: String, p: DBusPath)) => AtSpiNode(name, p.path)
    }
    case _ => Nil
  }

  /** The apps the registry knows. */
  def apps: List[AtSpiNode] = nodes(ask(AtSpiNode(Registry, Root), "Accessible", "GetChildren").flatMap(_.headOption)
    .getOrElse(Vector.empty))

  def children(n: AtSpiNode): List[AtSpiNode] = nodes(ask(n, "Accessible", "GetChildren").flatMap(_.headOption)
    .getOrElse(Vector.empty))
  def parent(n: AtSpiNode): Option[AtSpiNode] = property(n, "Accessible", "Parent").flatMap(p => nodes(Vector(p)).headOption)
  def role(n: AtSpiNode): String = ask(n, "Accessible", "GetRoleName").flatMap(_.headOption).map(_.toString).getOrElse("")
  def name(n: AtSpiNode): String = property(n, "Accessible", "Name").map(_.toString).getOrElse("")
  def description(n: AtSpiNode): String = property(n, "Accessible", "Description").map(_.toString).getOrElse("")
  def interfaces(n: AtSpiNode): List[String] = ask(n, "Accessible", "GetInterfaces").flatMap(_.headOption).toList
    .flatMap { case v: Vector[?] => v.map(_.toString); case _ => Nil }.map(_.stripPrefix(Prefix))

  /** Its states, by AT-SPI's names ("focused", "checked", "showing"). */
  def states(n: AtSpiNode): Set[String] = ask(n, "Accessible", "GetState").flatMap(_.headOption).toList.flatMap {
    case words: Vector[?] => words.zipWithIndex.flatMap { case (w, i) =>
      val bits = w.asInstanceOf[Int]
      (0 until 32).filter(b => (bits >>> b & 1) == 1).map(b => AtSpi.states.lift(i * 32 + b).getOrElse("state" + (i * 32 + b)))
    }
    case _ => Nil
  }.toSet

  /** Where it is: left, top, width and height, in AT-SPI's screen coordinates (`coords` 0), its window's (1, as Orca
    * asks) or its parent's (2). */
  def extents(n: AtSpiNode, coords: Int = 0): (Int, Int, Int, Int) = ask(n, "Component", "GetExtents", "u",
    List(coords)).flatMap(_.headOption) match {
    case Some(DBusStruct(List(x: Int, y: Int, w: Int, h: Int))) => (x, y, w, h)
    case _ => (0, 0, 0, 0)
  }

  /** Where the letter at `offset` of its words is (its text interface's), in `coords` as `extents` has them. */
  def letter(n: AtSpiNode, offset: Int, coords: Int = 0): (Int, Int, Int, Int) =
    ask(n, "Text", "GetCharacterExtents", "iu", List(offset, coords)) match {
      case Some(List(x: Int, y: Int, w: Int, h: Int)) => (x, y, w, h)
      case _ => (0, 0, 0, 0)
    }

  /** Its relations: each AT-SPI relation's number (AtspiRelationType: 1 label-for, 2 labelled-by, 17 description-for,
    * 18 described-by) and the objects it is to. */
  def relations(n: AtSpiNode): List[(Int, List[AtSpiNode])] = ask(n, "Accessible", "GetRelationSet")
    .flatMap(_.headOption).toList.flatMap {
      case v: Vector[?] => v.toList.collect { case DBusStruct(List(kind: Int, to)) => kind -> nodes(to) }
      case _ => Nil
    }

  /** A table's (its table interface's): its rows and columns, the cell at a row and column, a cell's index (as Chromium
    * numbers a table's cells, row by row) and the row and column at an index, and a column's and a row's header. */
  def rowCount(n: AtSpiNode): Int = property(n, "Table", "NRows").collect { case i: Int => i }.getOrElse(-1)
  def columnCount(n: AtSpiNode): Int = property(n, "Table", "NColumns").collect { case i: Int => i }.getOrElse(-1)
  def cellAt(n: AtSpiNode, row: Int, column: Int): Option[AtSpiNode] = ask(n, "Table", "GetAccessibleAt", "ii",
    List(row, column)).flatMap(_.headOption).flatMap(v => nodes(Vector(v)).headOption)
  def indexAt(n: AtSpiNode, row: Int, column: Int): Int = ask(n, "Table", "GetIndexAt", "ii", List(row, column))
    .flatMap(_.headOption).collect { case i: Int => i }.getOrElse(-2)
  def rowAt(n: AtSpiNode, index: Int): Int = ask(n, "Table", "GetRowAtIndex", "i", List(index)).flatMap(_.headOption)
    .collect { case i: Int => i }.getOrElse(-2)
  def columnAt(n: AtSpiNode, index: Int): Int = ask(n, "Table", "GetColumnAtIndex", "i", List(index))
    .flatMap(_.headOption).collect { case i: Int => i }.getOrElse(-2)
  def columnHeader(n: AtSpiNode, column: Int): Option[AtSpiNode] = ask(n, "Table", "GetColumnHeader", "i", List(column))
    .flatMap(_.headOption).flatMap(v => nodes(Vector(v)).headOption).filter(h => !h.path.endsWith("/null"))
  def rowHeader(n: AtSpiNode, row: Int): Option[AtSpiNode] = ask(n, "Table", "GetRowHeader", "i", List(row))
    .flatMap(_.headOption).flatMap(v => nodes(Vector(v)).headOption).filter(h => !h.path.endsWith("/null"))

  /** A table's cell's (its table cell interface's): its row and column, its spans (rows, columns), its table, and the
    * header cells of its column and of its row. */
  def cellPosition(n: AtSpiNode): (Int, Int) = property(n, "TableCell", "Position") match {
    case Some(DBusStruct(List(r: Int, c: Int))) => (r, c)
    case _ => (-1, -1)
  }
  def cellSpans(n: AtSpiNode): (Int, Int) = (property(n, "TableCell", "RowSpan").collect { case i: Int => i }
    .getOrElse(-1), property(n, "TableCell", "ColumnSpan").collect { case i: Int => i }.getOrElse(-1))
  def cellTable(n: AtSpiNode): Option[AtSpiNode] =
    property(n, "TableCell", "Table").flatMap(v => nodes(Vector(v)).headOption)
  def columnHeaderCells(n: AtSpiNode): List[AtSpiNode] = nodes(ask(n, "TableCell", "GetColumnHeaderCells")
    .flatMap(_.headOption).getOrElse(Vector.empty))
  def rowHeaderCells(n: AtSpiNode): List[AtSpiNode] = nodes(ask(n, "TableCell", "GetRowHeaderCells")
    .flatMap(_.headOption).getOrElse(Vector.empty))
  /** Its row, column and spans in one (`GetRowColumnSpan`: row, column, rows, columns), as Orca asks a cell. */
  def rowColumnSpan(n: AtSpiNode): (Int, Int, Int, Int) = ask(n, "TableCell", "GetRowColumnSpan") match {
    case Some(List(r: Int, c: Int, rs: Int, cs: Int)) => (r, c, rs, cs)
    case _ => (-1, -1, -1, -1)
  }

  /** What it says it is, as D-Bus introspection (its interfaces' XML). */
  def introspect(n: AtSpiNode): String = bus.ask(n.bus, n.path, "org.freedesktop.DBus.Introspectable", "Introspect", "",
    Nil).flatMap(_.body.headOption).map(_.toString).getOrElse("")

  /** The toolkit an app says it is drawn by, and its version (its application interface's: Qt's `qVersion`). */
  def toolkit(app: AtSpiNode): (String, String) = (property(app, "Application", "ToolkitName").map(_.toString)
    .getOrElse(""), property(app, "Application", "Version").map(_.toString).getOrElse(""))

  /** Its words (its text interface's), its caret and its length. */
  def text(n: AtSpiNode): String = ask(n, "Text", "GetText", "ii", List(0, -1)).flatMap(_.headOption).map(_.toString)
    .getOrElse("")
  def caret(n: AtSpiNode): Int = property(n, "Text", "CaretOffset").collect { case i: Int => i }.getOrElse(-1)

  /** Its value, least and most (its value interface's). */
  def value(n: AtSpiNode): (Double, Double, Double) = {
    def d(name: String): Double = property(n, "Value", name).collect { case x: Double => x }.getOrElse(Double.NaN)
    (d("CurrentValue"), d("MinimumValue"), d("MaximumValue"))
  }

  /** The names of its actions ("Press"), and one done. */
  def actions(n: AtSpiNode): List[String] = ask(n, "Action", "GetActions").flatMap(_.headOption).toList.flatMap {
    case v: Vector[?] => v.toList.collect { case DBusStruct(name :: _) => name.toString }
    case _ => Nil
  }
  def act(n: AtSpiNode, index: Int): Boolean =
    ask(n, "Action", "DoAction", "i", List(index)).flatMap(_.headOption).contains(true)

  /** Its attributes ("level" -> "1"). */
  def attributes(n: AtSpiNode): Map[String, String] = ask(n, "Accessible", "GetAttributes").flatMap(_.headOption).toList
    .flatMap { case v: Vector[?] => v.collect { case (k, x) => k.toString -> x.toString }; case _ => Nil }.toMap

  /** What is at a point in `n`, as Orca finds what the pointer is over: asked of `n`, then of what it names, until
    * nothing is deeper; the point in `coords` as `extents` has them (Orca's: its window's, 1). */
  def at(n: AtSpiNode, x: Int, y: Int, coords: Int = 0): Option[AtSpiNode] = {
    def one(of: AtSpiNode): Option[AtSpiNode] = ask(of, "Component", "GetAccessibleAtPoint", "iiu", List(x, y, coords))
      .flatMap(_.headOption).flatMap(v => nodes(Vector(v)).headOption).filter(h => !h.path.endsWith("/null") && h != of)
    var now = one(n)
    var deeper = now.flatMap(one)
    var hops = 0
    while (deeper.nonEmpty && hops < 40) {
      now = deeper
      deeper = now.flatMap(one)
      hops += 1
    }
    now
  }

  /** Everything under `n` and `n` itself, depth first, with how deep each is (`n` 0), at most `limit` of them. */
  def walk(n: AtSpiNode, limit: Int = 2000): List[(AtSpiNode, Int)] = {
    val out = scala.collection.mutable.ListBuffer.empty[(AtSpiNode, Int)]
    def go(at: AtSpiNode, depth: Int): Unit = if (out.size < limit) {
      out += ((at, depth))
      children(at).foreach(c => go(c, depth + 1))
    }
    go(n, 0)
    out.toList
  }

  def close(): Unit = bus.close()
}

object AtSpi {
  /** AT-SPI's states, by their number (AtspiStateType). */
  val states: Vector[String] = Vector("invalid", "active", "armed", "busy", "checked", "collapsed", "defunct", "editable",
    "enabled", "expandable", "expanded", "focusable", "focused", "has-tooltip", "horizontal", "iconified", "modal",
    "multi-line", "multiselectable", "opaque", "pressed", "resizable", "selectable", "selected", "sensitive", "showing",
    "single-line", "stale", "transient", "vertical", "visible", "manages-descendants", "indeterminate", "required",
    "truncated", "animated", "invalid-entry", "supports-autocompletion", "selectable-text", "is-default", "visited",
    "checkable", "has-popup", "read-only")
}

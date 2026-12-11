package everyui.tray

import everyui.menu.MenuItem
import reactify.*

/** A tray icon's menu served over D-Bus as DBusMenu (`com.canonical.dbusmenu`, at `TrayMenu.Path`), which the panel
  * draws as its own menu: the app's `MenuItem`s, 0 the menu itself and each entry an id of its own. Given new entries,
  * it tells the panel what changed: only their words, ticks or whether they can be chosen (a line of live numbers) as
  * `ItemsPropertiesUpdated`, which a menu that is open shows where it is; anything more (an entry come or gone, a
  * submenu) as a new layout. A ticked entry with an `on` is told again as `on` changes. Choosing one runs its action on
  * the app's thread.
  *
  * An entry keeps its id while it is the same kind (a separator, a submenu, a tick, a plain entry) in the same place;
  * anything else is given an id never used before, and an id of an earlier layout chooses nothing. Ids were each
  * entry's place, so as Voidcraft's menu grew once its client was reached an id that had been a separator became an
  * entry and one that had been an entry a separator: Plasma (6.8.2) kept what it had of each id, drawing an entry's
  * words where a separator stood (a separator says only its type) and a separator's line under words. */
class TrayMenu(bus: DBusConnection, rtl: => Boolean) {
  // each id's entry, and each id's children, the menu's own (0) first
  private var entries: Map[Int, MenuItem] = Map.empty
  private var children: Map[Int, Vector[Int]] = Map(0 -> Vector.empty)
  // each entry's id by its place (where it is in each menu, from the top) and kind, and the last id given
  private var known: Map[(List[Int], String), Int] = Map.empty
  private var last = 0
  private var revision = 1
  // the properties each entry was last told with
  private var told: Map[Int, Map[String, DBusVariant]] = Map.empty
  // the ticks followed, each with the way to stop following it
  private var watching: List[() => Unit] = Nil

  /** The entries shown, the menu told of whatever changed. */
  def set(entries: List[MenuItem]): Unit = {
    val (flat, kids) = TrayMenu.flatten(entries)
    val places = TrayMenu.places(kids)
    val keys = flat.indices.map(i => (places(i + 1), TrayMenu.kind(flat(i))))
    val ids = keys.map(k => known.getOrElse(k, { last += 1; last }))
    val byId = kids.map { case (p, ks) => (if (p == 0) 0 else ids(p - 1)) -> ks.map(k => ids(k - 1)) }
    // the same ids under the same ids: the same layout, each id the kind it was
    val sameShape = byId == children
    known = keys.zip(ids).toMap
    this.entries = ids.zip(flat).toMap
    children = byId
    watch()
    val now = ids.map(id => id -> props(id)).toMap
    if (sameShape) {
      val changed = now.toList.filter { case (id, p) => !told.get(id).contains(p) }
      if (changed.nonEmpty) bus.signal(TrayMenu.Path, TrayMenu.Interface, "ItemsPropertiesUpdated", "a(ia{sv})a(ias)",
        List(changed.sortBy(_._1).map { case (id, p) => DBusStruct(List(id, p.toVector)) }.toVector, Vector.empty))
    }
    else {
      revision += 1
      bus.signal(TrayMenu.Path, TrayMenu.Interface, "LayoutUpdated", "ui", List(revision, 0))
    }
    told = now
  }

  // the `on` of each ticked entry followed, so a tick changed elsewhere shows in the menu
  private def watch(): Unit = {
    watching.foreach(_())
    watching = entries.values.toList.flatMap(_.on.toList).map { v =>
      val r = v.attach(_ => set(current))
      () => v.reactions -= r
    }
  }

  private def current: List[MenuItem] = TrayMenu.rebuild(entries, children)

  private def props(id: Int): Map[String, DBusVariant] = {
    if (id == 0) Map("children-display" -> DBusVariant("s", "submenu"))
    // (an id of an earlier layout: nothing of it now)
    else entries.get(id).fold(Map.empty[String, DBusVariant]) { m =>
      if (m.separator) Map("type" -> DBusVariant("s", "separator"))
      else {
        var p = Map[String, DBusVariant](
          // an underscore marks a mnemonic to DBusMenu: one of the app's own is doubled
          "label" -> DBusVariant("s", m.label.replace("_", "__")),
          "enabled" -> DBusVariant("b", m.enabled),
          "visible" -> DBusVariant("b", true))
        if (m.checked.nonEmpty || m.on.nonEmpty) {
          p = p + ("toggle-type" -> DBusVariant("s", "checkmark")) +
            ("toggle-state" -> DBusVariant("i", if (m.ticked) 1 else 0))
        }
        if (m.submenu.nonEmpty) p = p + ("children-display" -> DBusVariant("s", "submenu"))
        p
      }
    }
  }

  private def chosen(names: Seq[String], id: Int): Vector[(String, DBusVariant)] = {
    val p = props(id)
    (if (names.isEmpty) p else p.filter(e => names.contains(e._1))).toVector
  }

  private def layout(id: Int, depth: Int, names: Seq[String]): DBusStruct = {
    val kids = if (depth == 0) Vector.empty else children.getOrElse(id, Vector.empty)
      .map(k => DBusVariant("(ia{sv}av)", layout(k, depth - 1, names)))
    DBusStruct(List(id, chosen(names, id), kids))
  }

  /** What the panel asks of the menu, answered. */
  def answer(m: DBusMessage): Option[(String, List[Any])] = (m.interface, m.member) match {
    case (TrayMenu.Interface, "GetLayout") =>
      val parent = m.body.head.asInstanceOf[Int]
      val depth = m.body(1).asInstanceOf[Int]
      val names = m.body(2).asInstanceOf[Vector[String]]
      Some(("u(ia{sv}av)", List(revision, layout(parent, if (depth < 0) Int.MaxValue else depth, names))))
    case (TrayMenu.Interface, "GetGroupProperties") =>
      val ids = m.body.head.asInstanceOf[Vector[Int]]
      val names = m.body(1).asInstanceOf[Vector[String]]
      val shown = (if (ids.isEmpty) 0 +: children.values.flatten.toVector.sorted else ids).filter(here)
      Some(("a(ia{sv})", List(shown.map(id => DBusStruct(List(id, chosen(names, id)))).toVector)))
    case (TrayMenu.Interface, "GetProperty") =>
      val id = m.body.head.asInstanceOf[Int]
      val name = m.body(1).toString
      (if (here(id)) props(id).get(name) else None).map(v => ("v", List(v)))
    case (TrayMenu.Interface, "Event") =>
      event(m.body.head.asInstanceOf[Int], m.body(1).toString)
      Some(("", Nil))
    case (TrayMenu.Interface, "EventGroup") =>
      val events = m.body.head.asInstanceOf[Vector[DBusStruct]]
      events.foreach(e => event(e.fields.head.asInstanceOf[Int], e.fields(1).toString))
      Some(("ai", List(Vector.empty[Int])))
    case (TrayMenu.Interface, "AboutToShow") => Some(("b", List(false)))
    case (TrayMenu.Interface, "AboutToShowGroup") => Some(("aiai", List(Vector.empty[Int], Vector.empty[Int])))
    case (TrayMenu.Properties, "Get") => property(m.body(1).toString).map(v => ("v", List(v)))
    case (TrayMenu.Properties, "GetAll") =>
      Some(("a{sv}", List(TrayMenu.properties.flatMap(n => property(n).map(n -> _)).toVector)))
    case (TrayMenu.Introspectable, "Introspect") => Some(("s", List(TrayMenu.introspection)))
    case _ => None
  }

  private def property(name: String): Option[DBusVariant] = name match {
    case "Version" => Some(DBusVariant("u", 3))
    case "TextDirection" => Some(DBusVariant("s", if (rtl) "rtl" else "ltr"))
    case "Status" => Some(DBusVariant("s", "normal"))
    case "IconThemePath" => Some(DBusVariant("as", Vector.empty[String]))
    case _ => None
  }

  // an entry clicked: its action, where it does one (an id of an earlier layout, the panel not yet told of this one,
  // chooses nothing: it may be another entry now)
  private def event(id: Int, kind: String): Unit =
    if (kind == "clicked") entries.get(id).filter(m => m.choosable && m.submenu.isEmpty).foreach(_.action())

  // whether `id` is the menu's or one of its entries now
  private def here(id: Int): Boolean = id == 0 || entries.contains(id)
}

object TrayMenu {
  val Path: String = "/MenuBar"
  val Interface: String = "com.canonical.dbusmenu"
  val Properties: String = "org.freedesktop.DBus.Properties"
  val Introspectable: String = "org.freedesktop.DBus.Introspectable"
  private val properties: List[String] = List("Version", "TextDirection", "Status", "IconThemePath")

  /** `entries` numbered in order, each submenu's after its entry: the entries by id - 1, and each id's children. */
  def flatten(entries: List[MenuItem]): (Vector[MenuItem], Map[Int, Vector[Int]]) = {
    var flat = Vector.empty[MenuItem]
    var kids = Map.empty[Int, Vector[Int]]
    def add(parent: Int, list: List[MenuItem]): Unit = {
      var mine = Vector.empty[Int]
      list.foreach { m =>
        flat = flat :+ m
        val id = flat.size
        mine = mine :+ id
        if (m.submenu.nonEmpty) add(id, m.submenu)
      }
      kids = kids + (parent -> mine)
    }
    add(0, entries)
    (flat, kids)
  }

  /** Each entry's place, as `flatten` numbers it: where it is in its menu, after where that menu's entry is. */
  def places(kids: Map[Int, Vector[Int]]): Map[Int, List[Int]] = {
    def under(id: Int, at: List[Int]): Map[Int, List[Int]] =
      kids.getOrElse(id, Vector.empty).zipWithIndex.map { case (k, i) => under(k, at :+ i) + (k -> (at :+ i)) }
        .foldLeft(Map.empty[Int, List[Int]])(_ ++ _)
    under(0, Nil)
  }

  /** What an entry is to a panel, which keeps what it had of an id: a separator, a submenu, a tick or a plain entry. */
  def kind(m: MenuItem): String =
    if (m.separator) "separator" else if (m.submenu.nonEmpty) "submenu" else if (m.checked.nonEmpty || m.on.nonEmpty) "tick"
    else "entry"

  // the entries back from their ids, with each one's submenu as it is now
  private def rebuild(byId: Map[Int, MenuItem], kids: Map[Int, Vector[Int]]): List[MenuItem] = {
    def under(id: Int): List[MenuItem] = kids.getOrElse(id, Vector.empty).toList.map { k =>
      val m = byId(k)
      if (m.submenu.nonEmpty) m.copy(submenu = under(k)) else m
    }
    under(0)
  }

  private val introspection: String =
    """<!DOCTYPE node PUBLIC "-//freedesktop//DTD D-BUS Object Introspection 1.0//EN"
      | "http://www.freedesktop.org/standards/dbus/1.0/introspect.dtd">
      |<node>
      | <interface name="com.canonical.dbusmenu">
      |  <property name="Version" type="u" access="read"/>
      |  <property name="TextDirection" type="s" access="read"/>
      |  <property name="Status" type="s" access="read"/>
      |  <property name="IconThemePath" type="as" access="read"/>
      |  <method name="GetLayout"><arg type="i" direction="in"/><arg type="i" direction="in"/>
      |   <arg type="as" direction="in"/><arg type="u" direction="out"/><arg type="(ia{sv}av)" direction="out"/>
      |  </method>
      |  <method name="GetGroupProperties"><arg type="ai" direction="in"/><arg type="as" direction="in"/>
      |   <arg type="a(ia{sv})" direction="out"/></method>
      |  <method name="GetProperty"><arg type="i" direction="in"/><arg type="s" direction="in"/>
      |   <arg type="v" direction="out"/></method>
      |  <method name="Event"><arg type="i" direction="in"/><arg type="s" direction="in"/><arg type="v" direction="in"/>
      |   <arg type="u" direction="in"/></method>
      |  <method name="EventGroup"><arg type="a(isvu)" direction="in"/><arg type="ai" direction="out"/></method>
      |  <method name="AboutToShow"><arg type="i" direction="in"/><arg type="b" direction="out"/></method>
      |  <method name="AboutToShowGroup"><arg type="ai" direction="in"/><arg type="ai" direction="out"/>
      |   <arg type="ai" direction="out"/></method>
      |  <signal name="ItemsPropertiesUpdated"><arg type="a(ia{sv})"/><arg type="a(ias)"/></signal>
      |  <signal name="LayoutUpdated"><arg type="u"/><arg type="i"/></signal>
      |  <signal name="ItemActivationRequested"><arg type="i"/><arg type="u"/></signal>
      | </interface>
      |</node>""".stripMargin
}

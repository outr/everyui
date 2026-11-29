package everyui.tray

import everyui.Color
import everyui.menu.MenuItem
import everyui.qt.{Abi, Host, Ids}

import scala.scalanative.unsafe.*

/** A `TrayIcon` shown by the Qt layer (QSystemTrayIcon: a StatusNotifierItem on a Linux desktop, its menu over
  * dbusmenu): its pictures by their pixels, its tip, its menu (each entry by its number, ticks followed as they
  * change), and where it is. */
private[tray] final class QtTray(icon: TrayIcon) extends TrayHost {
  // the menu's entries in their order, each one's number its place, 1 on
  private var items: Vector[MenuItem] = Vector.empty
  private var watching: List[() => Unit] = Nil
  private var shown: List[MenuItem] = Nil

  QtTray.current = Some(this)
  QtTray.listen()
  Abi.eui_tray_show()

  def picture(image: TrayImage, badge: Option[Color]): Unit = {
    val drawn = badge.fold(image)(image.badged)
    drawn.sizes.zipWithIndex.foreach { case (s, i) =>
      val px = s.argb
      if (px.nonEmpty) Abi.eui_tray_picture(px.at(0).asInstanceOf[Ptr[CInt]], s.width, s.height, if (i == 0) 1 else 0)
    }
  }

  def tip(title: String, tooltip: String): Unit =
    Host.str(if (tooltip.isEmpty) title else if (title.isEmpty) tooltip else title + "\n" + tooltip)(t => Abi.eui_tray_tip(t))

  /** Qt's tray has no word for asking to be looked at; the picture says it instead, with its badge, where the app sets
    * one. */
  def attention(on: Boolean): Unit = ()

  def menu(entries: List[MenuItem]): Unit = {
    shown = entries
    val (flat, kids) = QtTray.flatten(entries)
    items = flat
    watching.foreach(_())
    watching = flat.toList.flatMap(_.on.toList).map { v =>
      val r = v.attach(_ => menu(shown))
      () => v.reactions -= r
    }
    val depthOf = scala.collection.mutable.Map(0 -> -1)
    def lines(parent: Int): List[String] = kids.getOrElse(parent, Vector.empty).toList.flatMap { id =>
      val m = flat(id - 1)
      val depth = depthOf(parent) + 1
      depthOf(id) = depth
      val flags = (if (!m.enabled) 1 else 0) | (if (m.checked.nonEmpty || m.on.nonEmpty) 2 else 0) |
        (if (m.ticked) 4 else 0) | (if (m.separator) 8 else 0) | (if (m.submenu.nonEmpty) 16 else 0)
      (depth.toString + "\t" + id + "\t" + m.label.replace('\t', ' ').replace('\n', ' ') + "\t" + flags) :: lines(id)
    }
    Host.str(lines(0).mkString("\n"))(l => Abi.eui_tray_menu(l))
  }

  /** A left click is the app's either way: it hears it (`TrayIcon.activated`) and opens its popover where it has one. */
  def popover(on: Boolean): Unit = ()

  def locate(found: Option[(Int, Int)] => Unit): Unit = {
    val x = stackalloc[CInt]()
    val y = stackalloc[CInt]()
    found(if (Abi.eui_tray_where(x, y) == 0) Some((!x, !y)) else None)
  }

  def close(): Unit = {
    watching.foreach(_())
    watching = Nil
    Abi.eui_tray_hide()
    if (QtTray.current.contains(this)) QtTray.current = None
  }

  private[tray] def chosen(id: Int): Unit = items.lift(id - 1).filter(m => m.enabled && !m.separator).foreach(_.action())
  private[tray] def clicked(x: Int, y: Int): Unit = icon.clicked(x, y)
}

private[tray] object QtTray {
  /** The entries in their order, each numbered by its place (1 on), and each number's children (the menu's own: 0). */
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

  var current: Option[QtTray] = None
  private var listening = false
  // the tray's news (EUI_TRAY): a = 0 a click (text the pointer's place), 3 an entry chosen (b its number)
  def listen(): Unit = if (!listening) {
    listening = true
    Host.onWindow(Ids.Tray, (a, b, at) => current.foreach { t =>
      if (a == 0.0) {
        val xy = at.split(' ').flatMap(_.toIntOption)
        if (xy.length == 2) t.clicked(xy(0), xy(1))
      }
      else if (a == 3.0) t.chosen(b.toInt)
    })
  }
}

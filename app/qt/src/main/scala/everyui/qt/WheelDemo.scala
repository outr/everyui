package everyui.qt

import everyui.component.{Column, Component, Container, ScrollContainer}
import everyui.render.Platform
import everyui.table.{DataColumn, DataTable}
import everyui.ui

/** `--demo=wheel` (the Qt example only): scrolls inside a scroll, for the check that a turn sideways goes to what scrolls
  * sideways and a turn down to what scrolls down (QtSidewaysSpec). In a 900 by 640 window, a page that scrolls down
  * (`page`, at 20, 20, 760 by 600) holding a rail 660 by 80 whose content is 1,600 wide (`rail`, at the page's top), a
  * table of nine columns of long words in a box 660 wide below it (`table`, 20 under the rail: a DataTable, its rows a
  * scroll down inside its own scroll sideways), and 1,500 below that. Logs `wheel up` once drawn and, as they change,
  * `wheel page <offset> rail <offset> table <offset> thumbs <rail's> <table's> <page's>`: how far each has scrolled and
  * whether the thin bar along the rail's and the table's foot and down the page's side shows (1) or not (0). */
object WheelDemo {
  /** Each part's box in the window, the page unscrolled: left, top, width, height (the table's height its own). */
  val at: Map[String, (Double, Double, Double, Double)] = Map(
    "page" -> (20.0, 20.0, 760.0, 600.0),
    "rail" -> (20.0, 20.0, 660.0, 80.0),
    "table" -> (20.0, 120.0, 660.0, 0.0))

  /** How wide the rail's content is. */
  val railLength: Double = 1600.0

  // the scroll sideways inside `c` (a DataTable's own), if any
  private def sideways(c: Component): Option[ScrollContainer] = c match {
    case s: ScrollContainer if s.horizontal => Some(s)
    case box: Container => box.children().iterator.map(sideways).collectFirst { case Some(s) => s }
    case _ => None
  }

  def run(): Unit = {
    ui.backgroundColor @= everyui.Color.fromHex("#f4f4f4")
    def log(words: String): Unit = Platform.log("wheel " + words)

    val rail = new ScrollContainer(horizontal = true)
    rail.size.width @= at("rail")._3
    rail.size.height @= at("rail")._4
    val strip = new Container
    strip.size.width @= railLength
    strip.size.height @= at("rail")._4
    strip.children ++= (0 until 16).map { i =>
      val tile = new Container
      tile.position.left @= i * 100.0
      tile.size.width @= 96.0
      tile.size.height @= at("rail")._4
      tile.backgroundColor @= everyui.Color.fromHex(if (i % 2 == 0) "#c8d4e8" else "#e8d4c8")
      tile
    }
    rail.content.children += strip

    val columns = (1 to 9).toVector.map(i => DataColumn("Column" + i))
    val rows = (1 to 8).toVector.map(r => (1 to 9).toVector.map(c => "unbreakable" + r + "x" + c + "words"))
    val table = DataTable(columns, rows)
    table.size.width @= at("table")._3

    val below = new Container
    below.size.width @= 100.0
    below.size.height @= 1500.0

    val page = new ScrollContainer
    val (l, t, w, h) = at("page")
    page.position.left @= l
    page.position.top @= t
    page.size.width @= w
    page.size.height @= h
    page.content.children += Column(20.0)(rail, table, below)
    ui.children += page

    // said as it changes: how far each has scrolled, and whether the rail's and the table's thin bars show
    var said = ""
    def watch(): Unit = {
      val across = sideways(table)
      def shows(s: Option[ScrollContainer]): String = if (s.exists(_.thumbShown.nonEmpty)) "1" else "0"
      val now = "page " + page.offset().round + " rail " + rail.offset().round + " table " +
        across.map(_.offset().round).getOrElse(-1L) + " thumbs " + shows(Some(rail)) + " " + shows(across) +
        " " + shows(Some(page))
      if (now != said) {
        said = now
        log(now)
      }
      Platform.after(0.05, () => watch())
    }
    Platform.after(0.5, () => {
      log("up")
      watch()
    })
  }
}

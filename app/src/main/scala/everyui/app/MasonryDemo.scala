package everyui.app

import everyui.Color
import everyui.component.{Component, Container, ScrollContainer, TextView}
import everyui.component.types.FontWeight
import everyui.layout.VerticalLayout
import everyui.list.{GridColumns, VirtualMasonry}
import everyui.render.Platform
import everyui.theme.Theme
import everyui.ui
import reactify.*

/** A picker of pictures of known shapes (coloured cards stand in for them), `n=<cards>` at first (600 unless given) and
  * 200 more each time the end comes near, up to `most=<cards>` (3000): a VirtualMasonry under a line of words, as many
  * columns as fit at `min=<width>` (160) wide. The arrows move along the cards and up and down a column, and a click on
  * one takes it out. `release=<views>` takes the cards that far away apart. Logs `masonry: <made> of <count> cards made,
  * <columns> columns` as it is shown, as more come and as its width changes. */
object MasonryDemo {
  def run(): Unit = {
    val first = Platform.launchArg("n").toIntOption.getOrElse(600)
    val most = Platform.launchArg("most").toIntOption.getOrElse(3000)
    val min = Platform.launchArg("min").toDoubleOption.getOrElse(160.0)
    ui.backgroundColor := Theme.background()
    val page = new ScrollContainer
    page.size.width := ui.size.width()
    page.size.height := ui.size.height()
    page.content.layout @= Some(VerticalLayout(16.0))
    page.content.padding @= 16.0

    val heading = new TextView {
      content @= "Pictures of every shape"
      font.size @= 22.0
      font.weight @= FontWeight.Bold
      color := Theme.text()
    }
    val pictures: Var[Vector[Int]] = Var(Vector.tabulate(first)(i => i))
    val grid = new VirtualMasonry(pictures, (i: Int) => i.toString, GridColumns.adaptive(min), 8.0)(
      (i, w) => w * shape(i))(i => card(i, () => pictures @= pictures().filterNot(_ == i)))
    grid.size.width := math.max(0.0, ui.size.width() - 32.0)
    Platform.launchArg("release").toDoubleOption.foreach(views => grid.releaseBeyond @= views)
    var next = first
    grid.nearEnd.attach { _ =>
      if (next < most) {
        val more = Vector.tabulate(math.min(200, most - next))(i => next + i)
        next += more.length
        pictures @= pictures() ++ more
      }
    }
    page.content.children @= Vector(heading, grid)
    ui.children += page

    def tell(): Unit = Platform.log("masonry: " + grid.madeCount.toString + " of " + grid.count.toString +
      " cards made, " + grid.columnCount.toString + " columns")
    Platform.after(0.0, () => tell())
    pictures.attach(_ => Platform.after(0.0, () => tell()))
    grid.size.width.attach(_ => Platform.after(0.0, () => tell()))
  }

  // how tall picture `i` is for its width
  private def shape(i: Int): Double = Vector(0.56, 1.0, 1.5, 0.75, 1.33, 0.4, 1.78)(i * 5 % 7)

  private def card(i: Int, picked: () => Unit): Component = {
    val c = new Container
    c.radius @= 8.0
    c.backgroundColor @= Color.fromHex(Vector("#2a3d5c", "#4a2a4c", "#2c4a3a", "#5c4a2a", "#3a3a5c")(i % 5))
    c.focusable @= true
    val name = new TextView {
      content @= (i + 1).toString
      font.size @= 15.0
      font.weight @= FontWeight.Medium
      color @= Color.White
    }
    name.position.center := c.size.width() / 2.0
    name.position.middle := c.size.height() / 2.0
    c.children += name
    c.event.click.attach(_ => picked())
    c
  }
}

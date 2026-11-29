package everyui.app

import everyui.Color
import everyui.component.{Container, TextView}
import everyui.kit.Ring
import everyui.render.Platform
import everyui.ui
import reactify.*

/** Rings, a grid to compare across backends: a row a diameter (11, 16, 24 and 48), each lit to 0.05, 0.25, 0.5 and 0.9
  * of the way round, drawn first as a pie (its stroke its radius, filling it) and then as a thin ring, red over a blue
  * track on white. `holder=1` puts each on a grey disc two pixels wider, as an app's tile draws a CPU's share, and `tile=1` hangs that over a tile's corner; `zoom=1.25` draws it all
  * that much larger (`UiScale`); `scroll=1` puts the grid in a
  * scroll with faded ends, a fraction of a pixel along; `later=1` has each come in at none, hidden, and lit to its fraction and shown a second later, as a share arrives. */
object RingsDemo {
  val diameters: List[Double] = List(11.0, 16.0, 24.0, 48.0)
  val fractions: List[Double] = List(0.05, 0.25, 0.5, 0.9)
  /** The cell each ring is centred in, and where the grid starts. */
  val cell: Double = 64.0
  val left: Double = 120.0
  val top: Double = 40.0

  def run(): Unit = {
    val held = Platform.launchArg("holder") == "1"
    val later = Platform.launchArg("later") == "1"
    val tiled = Platform.launchArg("tile") == "1"
    Platform.launchArg("zoom").toDoubleOption.foreach(z => everyui.theme.UiScale.factor @= z)
    val page = new Container
    page.size.width @= left + cell * fractions.size * 2 + 40.0
    page.size.height @= top + cell * diameters.size + 40.0
    page.backgroundColor @= Color.White
    def label(words: String, x: Double, y: Double): TextView = new TextView {
      content @= words
      font.size @= 12.0
      color @= Color.Black
      position.left @= x
      position.top @= y
    }
    val arrived = Var(!later)
    for ((d, row) <- diameters.zipWithIndex) {
      page.children += label(d.toInt.toString + " px", 20.0, top + row * cell + cell / 2.0 - 8.0)
      for ((pie, side) <- List(true, false).zipWithIndex; (f, column) <- fractions.zipWithIndex) {
        val ring = new Ring(d, if (pie) d / 2.0 else math.max(2.0, d / 8.0), Val(if (arrived()) f else 0.0),
          () => Color.fromHex("#e53935"), () => Color.fromHex("#1e88e5"))
        val x = left + (side * fractions.size + column) * cell + (cell - d) / 2.0
        val y = top + row * cell + (cell - d) / 2.0
        if (held || tiled) {
          val holder = new Container
          holder.size.width @= d + 4.0
          holder.size.height @= d + 4.0
          holder.radius @= (d + 4.0) / 2.0
          holder.backgroundColor @= Color.fromHex("#dddddd")
          holder.position.left @= x - 2.0
          holder.position.top @= y - 2.0
          ring.position.left @= 2.0
          ring.position.top @= 2.0
          holder.children += ring
          holder.visible := arrived()
          if (!tiled) page.children += holder
          else {
            // over the bottom left corner of a tile that lets what it holds hang out of it, as an app's rail of workspaces has it
            val tile = new Container
            tile.size.width @= 36.0
            tile.size.height @= 36.0
            tile.radius @= 10.0
            tile.backgroundColor @= Color.fromHex("#bbbbbb")
            tile.clipsToBox @= Some(false)
            tile.position.left @= x
            tile.position.top @= y - 25.0
            holder.position.left @= -2.0
            holder.position.top @= 23.0
            tile.children += holder
            page.children += tile
          }
        } else {
          ring.position.left @= x
          ring.position.top @= y
          ring.visible := arrived()
          page.children += ring
        }
      }
    }
    for ((pie, side) <- List(true, false).zipWithIndex; (f, column) <- fractions.zipWithIndex)
      page.children += label((if (pie) "pie " else "ring ") + f.toString, left + (side * fractions.size + column) * cell + 8.0, 14.0)
    if (Platform.launchArg("scroll") != "1") ui.children += page
    else {
      // in a scroll with faded ends, scrolled a fraction of a pixel along, as an app's rail of tiles is
      val scroll = new everyui.component.ScrollContainer
      scroll.size.width @= page.size.width()
      scroll.size.height @= page.size.height() - 60.0
      scroll.edgeFade @= 16.0
      scroll.content.children += page
      ui.children += scroll
      Platform.after(0.5, () => scroll.scrollTo(7.3))
    }
    if (later) Platform.after(1.0, () => arrived @= true)
  }
}

package everyui.qt

import everyui.Color
import everyui.chat.{Composer, StopButton}
import everyui.component.{Component, Container, MaterialIconView}
import everyui.font.MaterialIcon
import everyui.keymap.{Chord, Keymap}
import everyui.render.Platform
import everyui.theme.{Palette, Theme}
import everyui.ui

/** `--demo=putback` (the Qt example only): controls taken out of the window and put back, for the check that each comes
  * back whole (QtPutBackSpec). In a 900 by 640 window on grey, a page holds two composers, the first idle and the second
  * busy from before the window shows, each placed so the middle of its Stop is at a point known beforehand (`firstStop`,
  * `earlyStop`), and a plain round box with a glyph in it (its middle at `round`), in a box that draws nothing of its
  * own (the holder). Each key does one thing in one turn, and the demo then logs `putback <n> <words>`, `n` counting
  * them from 1:
  *
  *   F4 `colour`   the holder taken out, the glyph given its other colour, and the holder put back
  *   F5 `round`    the round box taken out of the holder, or put back in it
  *   F6 `busy`     the first composer busy, or no longer
  *   F7 `page`     the page taken out of the window, or put back in it
  *   F8 `holder`   the holder taken out, the round box taken out of it or put back in it, and the holder put back: how a
  *                 Composer changes its row of Stop and Send
  *   F9 `sight`    the page hidden, or shown, in the window all along
  *   F10 `palette` the light palette, or the dark one again */
object PutBackDemo {
  /** Where the middle of each Stop is while it shows, and the round box's. */
  val firstStop: (Int, Int) = (700, 120)
  val earlyStop: (Int, Int) = (700, 260)
  val round: (Int, Int) = (140, 420)
  /** The round box's radius. */
  val radius: Double = 30.0

  val grey: Color = Color.fromHex("#808080")
  val blue: Color = Color.fromHex("#3070e0")
  /** The glyph's colour, and the other one F4 gives it. */
  val yellow: Color = Color.fromHex("#ffd000")
  val white: Color = Color.fromHex("#ffffff")

  // a composer with nothing between its field and Stop, so its card alone is where Stop was
  private def made(): Composer = {
    val c = new Composer(_ => (), touch = false, width = 500.0)
    c.emojiPicker @= false
    c
  }

  // the Stop in `c`, where it shows
  private def stopIn(c: Component): Option[Component] = c match {
    case s: StopButton => Some(s)
    case _ => c.childComponents.iterator.map(stopIn).collectFirst { case Some(s) => s }
  }

  // how far the middle of a composer's Stop is from the composer's corner: read from one never in the window
  private def stopOffset(): (Double, Double) = {
    val ruler = made()
    ruler.busy @= true
    val at = stopIn(ruler).map(s => (s.absoluteLeft + s.size.width() / 2.0, s.absoluteTop + s.size.height() / 2.0))
    ruler.dispose()
    at.getOrElse((0.0, 0.0))
  }

  private def swap(box: Container, held: Component): Unit =
    if (box.children().exists(_ eq held)) box.children -= held else box.children += held

  def run(): Unit = {
    ui.backgroundColor @= grey
    val (dx, dy) = stopOffset()
    def composer(stop: (Int, Int)): Composer = {
      val c = made()
      c.position.left @= stop._1 - dx
      c.position.top @= stop._2 - dy
      c
    }
    val first = composer(firstStop)
    val early = composer(earlyStop)
    early.busy @= true

    // as StopButton is made: a round box, its glyph's square placed by its size
    val points = radius * 2.0
    val glyph = new MaterialIconView(MaterialIcon.Stop, points * 0.55)
    glyph.position.left @= points * 0.225
    glyph.position.top @= points * 0.225
    glyph.color @= yellow
    val disc = new Container
    disc.size.width @= points
    disc.size.height @= points
    disc.radius @= radius
    disc.backgroundColor @= blue
    disc.children += glyph
    val holder = new Container
    holder.position.left @= round._1 - radius
    holder.position.top @= round._2 - radius
    holder.size.width @= points
    holder.size.height @= points
    holder.children += disc

    val page = new Container
    page.size.width @= 900.0
    page.size.height @= 640.0
    page.children ++= List(first, early, holder)
    ui.children += page

    var count = 0
    def on(key: String, words: String)(f: => Unit): Unit =
      Keymap.global.add("putback." + words, words, Chord.parse(key)) {
        f
        count += 1
        Platform.log("putback " + count + " " + words)
      }
    on("F4", "colour") {
      page.children -= holder
      glyph.color @= (if (glyph.color() == yellow) white else yellow)
      page.children += holder
    }
    on("F5", "round")(swap(holder, disc))
    on("F6", "busy")(first.busy @= !first.busy())
    on("F7", "page")(swap(ui, page))
    on("F8", "holder") {
      page.children -= holder
      swap(holder, disc)
      page.children += holder
    }
    on("F9", "sight")(page.visible @= !page.visible())
    on("F10", "palette")(Theme.palette @= (if (Theme.palette() == Palette.dark) Palette.light else Palette.dark))
  }
}

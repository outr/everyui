package everyui.app

import everyui.Color
import everyui.component.{Button, Container, ImageView, RichText, ScrollContainer, TextView}
import everyui.file.Files
import everyui.layout.{GridLayout, HorizontalLayout, VerticalLayout}
import everyui.motion.ReduceMotion
import everyui.render.Platform
import everyui.text.TextRun
import everyui.theme.Theme
import everyui.ui
import reactify.*

/** Pictures that move (`ImageView.playing`, `moves`): a grid of `n=` GIFs (30) made here (`SampleGif`), each at a pace of
  * its own and badged "GIF" once it is known to move, a button that stops and starts them all, and before them one that
  * is still whatever the button says. A click on one stops or starts it alone. `gif=<address>` puts a picture of your
  * own first, of any kind. Over the grid is a paragraph with ten among its words (`TextRun.image`). Logs `moving: <n> of <n> move` as that is known. */
object MovingDemo {
  def run(): Unit = {
    val count = Platform.launchArg("n").toIntOption.getOrElse(30)
    val side = 120.0
    ui.backgroundColor := Theme.background()
    val page = new ScrollContainer
    page.size.width := ui.size.width()
    page.size.height := ui.size.height()
    page.content.layout @= Some(VerticalLayout(16.0))
    page.content.padding @= 16.0

    val all = Var(!ReduceMotion())
    val button = new Button(if (all()) "Stop them all" else "Start them all", () => all @= !all())
    all.attach(on => button.label @= (if (on) "Stop them all" else "Start them all"))
    val said = new TextView {
      content @= "The first is still"
      font.size @= 15.0
      color := Theme.muted()
    }
    val bar = new Container
    bar.layout @= Some(HorizontalLayout(16.0))
    bar.children ++= List(button, said)

    val grid = new Container
    grid.size.width := ui.size.width() - 32.0
    grid.layout @= Some(GridLayout(math.max(2, ((ui.size.width() - 32.0) / (side + 8.0)).toInt), 8.0, 8.0))
    var moving = 0
    def cell(show: ImageView => Unit): ImageView = {
      val box = new Container
      box.size.width @= side
      box.size.height @= side
      box.focusable @= true
      val picture = new ImageView {
        sizedByPicture @= false
        size.width @= side
        size.height @= side
        radius @= 12.0
      }
      val badge = new TextView {
        content @= "GIF"
        font.size @= 12.0
        color @= Color.White
        backgroundColor @= Color.fromHex("#000000aa")
      }
      badge.position.left @= 8.0
      badge.position.top @= 8.0
      badge.visible := picture.moves()
      picture.moves.attach { on =>
        moving += (if (on) 1 else -1)
        Platform.log("moving: " + moving.toString + " of " + count.toString + " move")
      }
      box.children ++= List(picture, badge)
      box.event.click.attach(_ => picture.playing @= !picture.playing())
      grid.children += box
      show(picture)
      picture
    }

    val colours = Vector((229, 57, 53), (30, 136, 229), (67, 160, 71), (253, 216, 53), (142, 36, 170), (251, 140, 0),
      (0, 172, 193))
    // one frame, so never moving
    cell(_.showBytes(SampleGif(96, 1, 10, 255, 255, 255), "image/gif", inMemory = true))
    val asked = Platform.launchArg("gif")
    val own = if (asked.isEmpty) Nil else List(cell(_.load(asked)))
    val made = (0 until count).toList.map { i =>
      val (red, green, blue) = colours(i % colours.length)
      cell(_.showBytes(SampleGif(96, 24, 4 + i % 5 * 2, red, green, blue, i), "image/gif", inMemory = true))
    }
    all.attach(on => (own ::: made).foreach(_.playing @= on))

    // ten among a paragraph's words, moving as the words are on the screen, whatever the button says
    val sources = (0 until 10).toList.map { i =>
      val (red, green, blue) = colours(i % colours.length)
      Files.source(SampleGif(64, 24, 4 + i % 5 * 2, red, green, blue, i), "image/gif", inMemory = true)
    }
    val words = RichText(TextRun("Among words: ") :: sources.zipWithIndex.flatMap { case (source, i) =>
      List(TextRun(":square" + (i + 1).toString + ":", image = source), TextRun(" and on it goes, "))
    } ::: List(TextRun("each in its place.")), math.min(560.0, ui.size.width() - 32.0), 20.0)
    words.size.width := math.min(560.0, ui.size.width() - 32.0)
    Platform.log("moving: words ok")

    page.content.children @= Vector(bar, words, grid)
    ui.children += page
  }
}

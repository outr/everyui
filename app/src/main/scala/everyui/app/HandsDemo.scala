package everyui.app

import everyui.component.types.Semantics
import everyui.component.{Button, Container, ImageView, ScrollContainer, TextView}
import everyui.image.Image
import everyui.keymap.{Chord, Keymap}
import everyui.layout.{HorizontalLayout, VerticalLayout}
import everyui.list.VirtualList
import everyui.render.Platform
import everyui.theme.Theme
import everyui.{Color, ui}
import reactify.*

/** What hands and ears meet, for an iPhone and an iPad above all: on the left a page of cards with a rail across it, on
  * the right a list, each to drag, flick and pull past its ends, from a card or a button as from between them; over them
  * boxes that show a pointer's shape and tip. Each of these is logged as it happens, a check's first:
  *
  *   [ui] hands cells ok                   a picture's colours were read (`Platform.pictureCells`); else what came
  *   [ui] hands command Cmd+J              the shortcut as this platform makes it: Ctrl+J but on a Mac, an iPad, an iPhone
  *   [ui] hands page at 640                where the page, the rail or the list came to rest
  *   [ui] hands page pulled 48             how far past an end the page was drawn, at most, once it is back
  *   [ui] hands tapped card 4              a tap, never one that stopped a glide, or that was a drag
  *   [ui] hands over arrows                the pointer came onto a box, by its own move or as what is under it moved
  *   [ui] hands key j repeated 5           a key held down, as it is let go
  *   [ui] hands shortcut                   Command (or Ctrl) and J
  *
  * For VoiceOver: the picture at the top is read by its words, and the button beside it with the line under it. */
object HandsDemo {
  def run(): Unit = {
    val high = 120.0
    val cards = List(
      box("a beam", "text", "Words: the pointer is a beam"),
      box("arrows", "col-resize", "An edge to drag sideways: arrows across"),
      box("a cross", "crosshair", "A cross"),
      box("its own", "", "The platform's own pointer, and a tip long enough to run onto a second line of its own"))
    cards.zipWithIndex.foreach { case (c, i) =>
      c.position.left @= 12.0 + i * 92.0
      c.position.top @= 12.0
    }
    val picture = new ImageView
    picture.sizedByPicture @= false
    picture.size.width @= 48.0
    picture.size.height @= 32.0
    picture.position.left @= 12.0
    picture.position.top @= 68.0
    picture.alt @= "Red over blue"
    Image(halves).map(i => picture.image @= i).startUnit()
    val save = new Button("Save", () => Platform.log("hands saved"))
    save.position.left @= 72.0
    save.position.top @= 66.0
    val hint = TextView("Keeps what you changed", 13.0, Color.fromHex("#9e9e9e"))
    hint.position.left @= 190.0
    hint.position.top @= 76.0
    save.describedBy @= Some(hint)

    val page = new ScrollContainer {
      size.width := ui.size.width() * 0.5 - 6.0
      size.height := math.max(0.0, ui.size.height() - high)
      position.top @= high
      content.layout @= Some(VerticalLayout(10.0))
    }
    val rail = new ScrollContainer(horizontal = true) {
      size.width := ui.size.width() * 0.5 - 6.0
      size.height @= 64.0
      content.layout @= Some(HorizontalLayout(10.0))
    }
    rail.content.children ++= List.tabulate(12)(i => card("rail card " + i.toString, 120.0, Color.fromHex("#2e7d32")))
    page.content.children ++= List.tabulate(30) { i =>
      if (i == 3) rail
      else card("card " + i.toString, 150.0, if (i % 2 == 0) Color.fromHex("#1565c0") else Color.fromHex("#6a1b9a"))
    }
    val items = Var(List.tabulate(200)(i => "Row " + i.toString).toVector)
    val list = VirtualList.text[String](items, s => s, s => s)
    list.size.width := ui.size.width() * 0.5 - 6.0
    list.size.height := page.size.height
    list.position.left := ui.size.width() * 0.5 + 6.0
    list.position.top @= high
    list.semantics @= Semantics("listbox", label = "Rows")
    ui.backgroundColor := Theme.background()
    ui.children ++= cards ++ List(picture, save, hint, page, list)

    rested("page", page.offset)
    rested("rail", rail.offset)
    rested("list", list.offset)
    // how far past an end the page is drawn, told once it is back
    var most = 0.0
    page.content.position.top.attach { top =>
      val past = math.max(top, -page.offset() - top)
      if (past > 0.5) most = math.max(most, past)
      else if (most > 0.0) {
        Platform.log("hands page pulled " + math.round(most).toString)
        most = 0.0
      }
    }
    // a key held, on whatever has the focus
    var repeats = 0
    save.event.key.down.attach(_ => if (Platform.keyRepeat()) repeats += 1)
    save.event.key.up.attach { k =>
      if (repeats > 0) Platform.log("hands key " + k.name + " repeated " + repeats.toString)
      repeats = 0
    }
    save.focus()
    Keymap.global.add("hands.shortcut", "Say so", Chord("J", primary = true)) {
      Platform.log("hands shortcut")
    }
    Platform.log("hands command " + Chord("J", primary = true).label)
    Platform.pictureCells(halves, 4, 4, cells => {
      val reads = cells.length == 16 && reddish(cells.head) && !reddish(cells(15))
      Platform.log("hands cells " + (if (reads) "ok" else if (cells.isEmpty) "none read here" else cells.mkString(" ")))
    })
  }

  // red over blue, 8 by 8
  private val halves: String = "data:image/svg+xml;utf8,<svg xmlns='http://www.w3.org/2000/svg' width='64' height='64' " +
    "viewBox='0 0 64 64'><rect width='64' height='32' fill='%23e53935'/><rect y='32' width='64' height='32' " +
    "fill='%231e88e5'/></svg>"

  private def reddish(c: Int): Boolean = ((c >> 16) & 0xff) > (c & 0xff)

  private def box(name: String, shape: String, tip: String): Container = new Container {
    size.width @= 84.0
    size.height @= 44.0
    radius @= 8.0
    backgroundColor := Theme.surface()
    children += TextView(name, 13.0, Color.fromHex("#9e9e9e"))
    cursor @= shape
    tooltip @= tip
    event.pointer.over.attach(on => if (on) Platform.log("hands over " + name))
  }

  private def card(name: String, width: Double, fill: Color): Container = new Container {
    size.width @= width
    size.height @= 64.0
    backgroundColor @= fill
    children += TextView(name, 15.0, Color.White)
    event.click.attach(_ => Platform.log("hands tapped " + name))
  }

  // where a scroll comes to rest, a beat after it last moved
  private def rested(name: String, offset: Var[Double]): Unit = {
    var moves = 0
    offset.attach { at =>
      moves += 1
      val mine = moves
      Platform.after(0.4, () => if (moves == mine) Platform.log("hands " + name + " at " + math.round(at).toString))
    }
  }
}

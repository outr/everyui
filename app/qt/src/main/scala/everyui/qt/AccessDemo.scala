package everyui.qt

import everyui.access.LiveRegions
import everyui.chart.{ChartTable, ChartTableView}
import everyui.component.types.{SemanticRange, Semantics}
import everyui.component.{Component, Container, Embed, EmbedSite, InputView, TextInput, TextView}
import everyui.render.Platform
import everyui.text.TextArea
import everyui.{Window, WindowGeometry, ui}

/** `--demo=access` (the Qt example only): what a screen reader reads of a window, for the check that it reads the same
  * whichever renderer draws it (QtAccessSpec, an AT-SPI client of its own on a bus of the check's own). At their places
  * in a 900 by 640 window (`at`): a heading ("Access check", level 1); a button ("Save") that says "Saved" as an
  * announcement when pressed and logs `access pressed`; a check box ("Remember me", checked); a slider ("Volume", 40
  * of 0 to 100); a picture ("A red square"); a labelled field ("Name", holding "Ada Lovelace"); a box of lines holding
  * "first line" and "second line"; a list ("Fruit") of three items; a box turned a quarter about its middle, whose
  * words are "Turned"; an embed whose guest's page has a heading ("Guest heading") and a button ("Guest button"); a
  * second heading ("Details", level 2); words under the list ("Saves your changes") that describe the button; and a
  * table (`table`, a chart's ChartTableView) with a header row and a header cell leading each row.
  * It opens a second window of its own at `second` (`/w/access`), holding a button ("Second window button") at
  * `secondButton`; and a button ("Open popover") at `opener` that opens a popover at `popoverAt` as a tray icon's click
  * does, holding a button ("Popover button") at `popoverButton`. Logs `access ids <name>=<node> ...` and `access up`
  * once drawn, `access guest ready` once the guest's page has drawn, `access second up` from the second window and
  * `access popover up` once the popover is. */
object AccessDemo {
  /** Each part's box in the window: left, top, width, height. */
  val at: Map[String, (Double, Double, Double, Double)] = Map(
    "heading" -> (20.0, 16.0, 300.0, 32.0),
    "button" -> (20.0, 64.0, 120.0, 40.0),
    "check" -> (160.0, 64.0, 160.0, 40.0),
    "slider" -> (20.0, 120.0, 300.0, 24.0),
    "picture" -> (340.0, 64.0, 48.0, 48.0),
    // the field's own editor, inside the labelled field's frame (14 to its left and 26 above it)
    "field" -> (34.0, 196.0, 292.0, 22.0),
    "area" -> (20.0, 250.0, 300.0, 100.0),
    "list" -> (20.0, 370.0, 300.0, 120.0),
    "turned" -> (360.0, 140.0, 120.0, 60.0),
    "embed" -> (500.0, 20.0, 380.0, 300.0),
    "opener" -> (340.0, 400.0, 140.0, 40.0),
    "hint" -> (20.0, 500.0, 300.0, 20.0),
    "table" -> (500.0, 340.0, 380.0, 140.0),
    "details" -> (340.0, 456.0, 150.0, 24.0),
    // passed over by a reader (`readerHidden`, as a dialog covers what is under it) until the popover is opened
    "covered" -> (340.0, 500.0, 140.0, 40.0))
  /** The list's rows, each 40 high from its top. */
  val fruit: List[String] = List("Apple", "Banana", "Cherry")
  /** The table's header row and its rows, each led by its row's header. */
  val table: ChartTable = ChartTable(Vector("Fruit", "Count", "Price"),
    Vector(Vector("Apple", "3", "1.20"), Vector("Banana", "5", "0.50")))
  /** How far the turned box is turned (turns: a quarter, standing it on its end about its middle). */
  val turnedTurns: Double = 0.25
  /** The second window's place and size on the screen, and its button's box in it. */
  val second: WindowGeometry = WindowGeometry(1000, 100, 400, 300, maximized = false, screen = "")
  val secondButton: (Double, Double, Double, Double) = (40.0, 60.0, 200.0, 44.0)
  /** The point a tray's click would open the popover at (TrayPopover: beside it, inside the screen's free area), the
    * popover's size, and its button's box in it. */
  val popoverAt: (Int, Int) = (1200, 700)
  val popoverSize: (Double, Double) = (200.0, 100.0)
  val popoverButton: (Double, Double, Double, Double) = (20.0, 20.0, 160.0, 40.0)

  /** The guest's site: its page among the example's resources. */
  val site: EmbedSite = EmbedSite("access", "everyui-access")

  private def log(words: String): Unit = Platform.log("access " + words)

  private def placed(c: Component, name: String): Unit = {
    val (l, t, w, h) = at(name)
    c.position.left @= l
    c.position.top @= t
    c.size.width @= w
    c.size.height @= h
  }

  private def box(name: String, semantics: Semantics, colour: String): Container = {
    val c = new Container
    placed(c, name)
    c.backgroundColor @= everyui.Color.fromHex(colour)
    c.semantics @= semantics
    c
  }

  def run(): Unit = if (Platform.path().startsWith("/w/")) secondWindow() else firstWindow()

  private def secondWindow(): Unit = {
    val root = Window.current.root
    root.backgroundColor @= everyui.Color.fromHex("#e8f0e8")
    val b = new Container
    b.position.left @= secondButton._1
    b.position.top @= secondButton._2
    b.size.width @= secondButton._3
    b.size.height @= secondButton._4
    b.backgroundColor @= everyui.Color.fromHex("#88aa88")
    b.semantics @= Semantics.button("Second window button")
    root.children += b
    Platform.after(0.5, () => log("second up"))
  }

  private def firstWindow(): Unit = {
    ui.backgroundColor @= everyui.Color.fromHex("#f4f4f4")
    val heading = new TextView
    placed(heading, "heading")
    heading.content @= "Access check"
    heading.semantics @= Semantics.heading(1)

    val button = box("button", Semantics.button("Save"), "#c8d4e8")
    button.focusable @= true
    button.event.click.attach { _ =>
      log("pressed")
      LiveRegions.say("Saved")
    }
    val check = box("check", Semantics.checkbox("Remember me", checked = true), "#d8e8c8")
    check.focusable @= true
    val slider = box("slider", Semantics.slider("Volume", SemanticRange(40.0, 0.0, 100.0, "40%")), "#e8d8c8")
    val picture = box("picture", Semantics.image("A red square"), "#e04040")

    val (fl, ft, fw, _) = at("field")
    val field = new TextInput("Name", false, fw + 28.0)
    field.position.left @= fl - 14.0
    field.position.top @= ft - 26.0
    field.value @= "Ada Lovelace"

    val (al, atop, aw, ah) = at("area")
    val area = new TextArea(width = aw, minHeight = ah, maxHeight = ah)
    area.position.left @= al
    area.position.top @= atop
    area.value @= "first line\nsecond line"

    val list = box("list", Semantics(role = "list", label = "Fruit"), "#ffffff")
    fruit.zipWithIndex.foreach { case (name, i) =>
      val row = new Container
      row.position.top @= i * 40.0
      row.size.width @= at("list")._3
      row.size.height @= 40.0
      row.semantics @= Semantics.listItem
      row.children += TextView(name)
      list.children += row
    }

    val turned = box("turned", Semantics.Plain, "#d0c0e0")
    turned.children += TextView("Turned")
    turned.rotation @= turnedTurns

    // a popover, as a tray icon's click opens one (a window of its own drawn by the app's renderer)
    val popover = new everyui.tray.TrayPopover
    val covered = box("covered", Semantics.button("Covered button"), "#e0e0e0")
    covered.children += TextView("Covered words")
    covered.readerHidden @= true
    val opener = box("opener", Semantics.button("Open popover"), "#e8e0c8")
    opener.event.click.attach { _ =>
      covered.readerHidden @= false
      popover.open(() => {
        val c = new Container
        c.size.width @= popoverSize._1
        c.size.height @= popoverSize._2
        val b = new Container
        b.position.left @= popoverButton._1
        b.position.top @= popoverButton._2
        b.size.width @= popoverButton._3
        b.size.height @= popoverButton._4
        b.backgroundColor @= everyui.Color.fromHex("#c8d4e8")
        b.semantics @= Semantics.button("Popover button")
        c.children += b
        c
      }, popoverAt._1, popoverAt._2)
      Platform.after(0.5, () => log("popover up"))
    }

    val embed = new Embed("access", site)
    placed(embed, "embed")
    embed.hear(said => if (said == "ready") log("guest ready") else log("guest " + said))

    val details = new TextView
    placed(details, "details")
    details.content @= "Details"
    details.semantics @= Semantics.heading(2)
    val hint = new TextView
    placed(hint, "hint")
    hint.content @= "Saves your changes"
    button.describedBy @= Some(hint)
    val chart = new ChartTableView(table)
    placed(chart, "table")

    ui.children ++= List(heading, button, check, slider, picture, field, area, list, turned, opener, embed, details, hint,
      chart, covered)
    val editor = field.children().collectFirst { case v: InputView => v }
    Platform.after(0.5, () => {
      log("ids " + List("heading" -> Some(heading), "button" -> Some(button), "check" -> Some(check),
        "slider" -> Some(slider), "picture" -> Some(picture), "field" -> editor, "area" -> area.field,
        "list" -> Some(list), "turned" -> Some(turned), "embed" -> Some(embed))
        .collect { case (n, Some(c)) => n + "=" + c.node.sg }.mkString(" "))
      log("up")
      Platform.openWindow("/w/access", Some(second))
    })
  }
}

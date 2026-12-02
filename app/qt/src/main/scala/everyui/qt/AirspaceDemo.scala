package everyui.qt

import everyui.component.{Button, Component, Container, Dialog, Embed, EmbedSite, ImageView}
import everyui.menu.{Menu, MenuItem}
import everyui.render.Platform
import everyui.ui

/** `--demo=airspace` (the Qt example only): a web guest under EveryUI's overlays, for the check of what is drawn over
  * an embed and what a click there reaches (QtAirspaceSpec). A rounded panel that clips holds an embed whose
  * page is magenta on its left and clear on its right (its embed's own colour showing through); the buttons
  * along the top put up a dialog, a menu, a toast and a tip over the magenta, close them, and show the embed
  * (hidden at first, so the window is there before the first web view is made). Logs `airspace up` once drawn,
  * `airspace guest ready` once the guest's page has drawn, `airspace guest down <x> <y>` for a press the guest
  * heard, `airspace guest over <n>` and `airspace guest left <n>` as the pointer comes over the page and goes,
  * `airspace guest chose <value>` for an option chosen in its dropdown, `airspace chose <item>` for a menu's
  * entry chosen, and `airspace shown <what> <left> <top> <width> <height>` for each overlay put up, its box in
  * the window. With `--auto=1` it runs with no walk, as a launch from the desktop does: the embed shown as the
  * window is drawn, and `airspace window <pid> <native id> <surfaces let go>` logged before and after its page
  * has drawn, and `airspace swap <interval>` (the swap interval its surface asks for: 0), then it ends. With
  * `--behind=1` the embed has no colour of its own and a picture lies under the guest's clear part (`behindAt`),
  * the same picture drawn beside the panel (`besideAt`) to hold it to: where a guest is seen through (the quick
  * renderer's), the picture shows through its page. */
object AirspaceDemo {
  /** The guest's site: its page among the example's resources. */
  val site: EmbedSite = EmbedSite("airspace", "everyui-airspace")

  /** Where each button's press lands, in the window: Dialog, Menu, Toast, Tip, Close, Show. */
  val buttons: List[String] = List("Dialog", "Menu", "Toast", "Tip", "Close", "Show")
  def press(name: String): (Double, Double) = (10.0 + 110.0 * buttons.indexOf(name).toDouble + 24.0, 24.0)
  /** The embed's box in the window, and where the menu is put up. */
  val embedBox: (Double, Double, Double, Double) = (20.0, 66.0, 860.0, 560.0)
  val menuAt: (Double, Double) = (60.0, 120.0)
  /** The middle of the dropdown (a `<select>`) in the guest's clear part, in the window: the page says `chose <value>`
    * as one of its options is chosen. */
  val selectAt: (Double, Double) = (embedBox._1 + 640.0 + 90.0, embedBox._2 + 40.0 + 15.0)
  /** With `--behind=1`: the picture's size, and its corner under the guest's clear part and beside the panel. */
  val pictureSize: Double = 48.0
  val behindAt: (Double, Double) = (760.0, 500.0)
  val besideAt: (Double, Double) = (760.0, 4.0)

  /** This process and its window: `<pid> <native id> <surfaces let go>`. */
  def window(): String = {
    val lost = new Array[Int](1)
    val id = Abi.eui_test_window(lost)
    java.nio.file.Files.readSymbolicLink(java.nio.file.Paths.get("/proc/self")).toString + " " + id.toString + " " +
      lost(0).toString
  }

  def run(): Unit = {
    // `--auto=1`: run as a person's launch is, with no walk (which keeps a launch by itself, never one of the app's
    // windows): the embed shown once the window is drawn, the window said before and after its page has drawn, then
    // the end
    val auto = Host.args.get("auto").contains("1")
    ui.backgroundColor @= everyui.Color.fromHex("#203040")
    val panel = new Container
    panel.position.left @= embedBox._1 - 10.0
    panel.position.top @= embedBox._2 - 10.0
    panel.size.width @= embedBox._3 + 20.0
    panel.size.height @= embedBox._4 + 20.0
    panel.backgroundColor @= everyui.Color.fromHex("#2a3440")
    panel.radius @= 16.0
    panel.clipsToBox @= Some(true)
    val embed = new Embed("airspace", site)
    embed.position.left @= 10.0
    embed.position.top @= 10.0
    embed.size.width @= embedBox._3
    embed.size.height @= embedBox._4
    val behind = Host.args.get("behind").contains("1")
    if (!behind) embed.backgroundColor @= everyui.Color.fromHex("#336699")
    // the picture under the guest, and the same beside the panel
    def picture(at: (Double, Double)): ImageView = {
      val p = new ImageView
      p.sizedByPicture @= false
      p.position.left @= at._1
      p.position.top @= at._2
      p.size.width @= pictureSize
      p.size.height @= pictureSize
      everyui.image.Image("/images/poster.jpg").map(loaded => p.image @= loaded).startUnit()
      p
    }
    if (behind) panel.children += picture((behindAt._1 - panel.position.left(), behindAt._2 - panel.position.top()))
    embed.visible @= false
    embed.hear { said =>
      if (said == "ready") {
        Platform.log("airspace guest ready")
        if (auto) Platform.after(1.0, () => {
          Platform.log("airspace window " + window())
          Platform.after(3.0, () => Platform.quit())
        })
      }
      else Platform.log("airspace guest " + said)
    }
    panel.children += embed
    val tipTarget = new Container
    tipTarget.position.left @= 100.0
    tipTarget.position.top @= 400.0
    tipTarget.size.width @= 40.0
    tipTarget.size.height @= 40.0
    tipTarget.tooltip @= "A tip over the embed"
    tipTarget.tipViewOf(() => everyui.component.TextView("A tip over the embed", 14.0))

    def shown(what: String, c: Component): Unit = Platform.after(0.6, () =>
      Platform.log("airspace shown " + what + " " + List(c.absoluteLeft, c.absoluteTop, c.size.width(), c.size.height())
        .map(_.toInt.toString).mkString(" ")))
    def act(name: String): Unit = name match {
      case "Dialog" =>
        val d = new Dialog("Over the embed")
        val ok = new Button("OK", () => d.close())
        d.buttons.children += ok
        d.show(ok)
        shown("dialog", d)
      case "Menu" =>
        val choose = (label: String) => MenuItem(label, () => Platform.log("airspace chose " + label))
        shown("menu", Menu.at(menuAt._1, menuAt._2, List(choose("First"), choose("Second"), choose("Third"))))
      case "Toast" =>
        everyui.kit.Toast.show("A toast over the embed", seconds = 600.0, top = false)
        shown("toast", ui.children().last)
      case "Tip" =>
        everyui.tooltip.Tooltip.open(tipTarget)
        Platform.after(0.3, () => everyui.tooltip.Tooltip.plate.foreach(p => shown("tip", p)))
      case "Close" =>
        everyui.tooltip.Tooltip.hide()
        everyui.kit.Toast.hide()
        everyui.component.Modal.top.foreach(t => everyui.component.Modal.remove(t))
      case "Show" => embed.visible @= true
      case _ =>
    }
    val row = buttons.map { name =>
      val b = new Button(name, () => act(name))
      b.position.left @= 10.0 + 110.0 * buttons.indexOf(name).toDouble
      b.position.top @= 8.0
      b
    }
    ui.children ++= panel :: tipTarget :: row
    if (behind) ui.children += picture(besideAt)
    Platform.after(0.5, () => {
      Platform.log("airspace up")
      if (auto) {
        Platform.log("airspace window " + window())
        Platform.log("airspace swap " + Abi.eui_test_swap_interval().toString)
        embed.visible @= true
      }
    })
  }
}

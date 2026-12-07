package everyui.qt

import everyui.component.{Container, ScrollContainer, WebView}
import everyui.render.Platform
import everyui.ui

/** `--demo=webgrow` (the Qt example only): a WebView whose height follows its page's, as Voidcraft's email thread puts
  * each message in one, inside a ScrollContainer filling the window under a band of `top` pixels, so most of it is below
  * the fold. The page (`--src=<address>`) says `height <px>` to its parent as it loads; the view is made `start` pixels
  * tall (`--start=`, 150 by default) and set to the height said. `--rounded=1` puts it in a block with rounded corners
  * that cuts what it holds (as the thread's blocks are), with a padding of 12; `--clear=1` lets what is behind show
  * where the page draws no ground; `--sandboxed=1` sandboxes the page (scripts alone) and hears it so. `--late=<seconds>`:
  * the view is hidden as it is made and shown that long after, as a tab restored after a restart shows a view first at
  * a size its page did not load at. `--below=<px>` adds that much room under the view. Logs `webgrow up <address>`,
  * `webgrow height <px>` as it is set, `webgrow heard <words>` for whatever the page says, and `webgrow shown` (once the
  * walk can hear it); with `--watch=1`, `webgrow scroll <offset>` as the scroll moves. `--ground=<rrggbb>` is the
  * window's ground the view sits on (grey by default); `--theme=light` or `dark` the theme's palette, which F8 switches
  * to the other, logging `webgrow theme <scheme>` (Theme.colorScheme). */
object WebGrowDemo {
  val top: Double = 120.0
  val margin: Double = 20.0

  def run(): Unit = {
    def arg(name: String): String = Host.args.getOrElse(name, "")
    ui.backgroundColor @= everyui.Color.fromHex("#" + (if (arg("ground").nonEmpty) arg("ground") else "808080"))
    if (arg("theme").nonEmpty) {
      def show(scheme: String): Unit = {
        everyui.theme.Theme.palette @= (if (scheme == "light") everyui.theme.Palette.light else everyui.theme.Palette.dark)
        Platform.log("webgrow theme " + everyui.theme.Theme.colorScheme())
      }
      show(arg("theme"))
      everyui.keymap.Keymap.global.add("webgrow.theme", "Theme", everyui.keymap.Chord.parse("F8"))(
        show(if (everyui.theme.Theme.colorScheme() == "light") "dark" else "light"))
    }
    val scroll = new ScrollContainer
    scroll.size.width := ui.size.width()
    scroll.size.height := ui.size.height()
    val band = new Container
    band.size.width := ui.size.width()
    band.size.height @= top
    band.backgroundColor @= everyui.Color.fromHex("#404040")
    val view = new WebView("pageBridge")
    val rounded = arg("rounded") == "1"
    val pad = if (!rounded) 0.0 else arg("pad").toDoubleOption.getOrElse(12.0)
    view.size.width := ui.size.width() - 2 * margin - 2 * pad
    view.size.height @= arg("start").toDoubleOption.getOrElse(150.0)
    val held: everyui.component.Component = if (!rounded) view else {
      val block = new Container
      block.radius @= 10.0
      block.backgroundColor @= everyui.Color.fromHex("#606060")
      view.position.left @= pad
      view.position.top @= pad
      block.size.width := view.size.width() + 2 * pad
      block.size.height := view.size.height() + 2 * pad
      block.children += view
      arg("fade").toDoubleOption.foreach { after =>
        block.opacity @= 0.5
        Platform.after(after, () => block.opacity @= 1.0)
      }
      block
    }
    held.position.left @= margin
    held.position.top @= top
    scroll.content.size.width := ui.size.width()
    scroll.content.size.height := top + held.size.height() + margin + arg("below").toDoubleOption.getOrElse(0.0)
    scroll.content.children ++= List(band, held)
    ui.children += scroll
    view.clear @= arg("clear") == "1"
    val heard: String => Unit = words => {
      Platform.log("webgrow heard " + words)
      if (words.startsWith("height ")) words.stripPrefix("height ").trim.toDoubleOption.foreach { h =>
        view.size.height @= h
        Platform.log("webgrow height " + h)
      }
    }
    if (arg("sandboxed") == "1") {
      view.sandbox @= Some(Set("allow-scripts"))
      view.hearSandboxed(heard)
    } else view.hear(heard)
    arg("late").toDoubleOption.foreach { after =>
      view.visible @= false
      Platform.after(after, () => {
        view.visible @= true
        Platform.log("webgrow shown")
      })
    }
    if (arg("watch") == "1") {
      var said = -1L
      def watch(): Unit = {
        val now = scroll.offset().round
        if (now != said) {
          said = now
          Platform.log("webgrow scroll " + now)
        }
        Platform.after(0.05, () => watch())
      }
      watch()
    }
    if (!Platform.webViews()) Platform.log("webgrow none")
    else {
      view.source @= arg("src")
      Platform.log("webgrow up " + arg("src"))
    }
  }
}

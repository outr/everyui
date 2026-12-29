package everyui.qt

import everyui.component.{Container, ScrollContainer, TextInput, WebView}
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
  * to the other, logging `webgrow theme <scheme>` (Theme.colorScheme). `--glow=1` puts behind it all a glow as a theme's
  * backdrop has one (Voidcraft's moon): a yellow box 380 by 560 at 500, 60, its corners rounded into an oval and blurred
  * by 6, so it is drawn through a layer and an effect, the view standing over part of it; F9 restacks the window's boxes
  * (a plain box put before the glow, or taken away again: the glow and the scroll the view is in each moved), logging
  * `webgrow restacked`, F10 hides the view's box as a tab is put away and F11 shows it again, logging `webgrow hidden`
  * and `webgrow shown again`. F6 has the view lose its page's picture as Qt WebEngine loses one under the quick renderer,
  * and no frame asked of the page until F7 (`eui_web_lose`), logging `webgrow lost <1 where it had one>` and
  * `webgrow mending`; F5 has it lose the picture as F6 does but as its window is given no frame, when it is copied first,
  * logging `webgrow dropped <1 where it had one>`. F4 takes the view's box out of the window and puts it back a quarter of
  * a second later, as an app does a tab's, logging `webgrow out` and `webgrow back`; F3 in one turn, logging `webgrow again`. `--second=<address>` puts another page, 200 by 80, in a view of its
  * own at 300, 20 over the band, logging `webgrow second heard <words>` for what it says. Logs `webgrow keyboard
  * <first|second|none>` as the page that has the keyboard changes (`WebView.focusedPage`). `--field=1`
  * puts a field 240 wide at 20, 20 over the band, logging `webgrow field <words>` as they change; F2 gives
  * the first page the keyboard and F12 the second (`WebView.focusPage`), logging `webgrow asked <first|second> <true|false>`; `--give=1` asks it for the first before
  * its page is given it. */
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
    // the glow behind it all, drawn through a layer (blurred), and what restacks and hides what stands over it
    if (arg("glow") == "1") {
      val glow = new Container
      glow.position.left @= 500.0
      glow.position.top @= 60.0
      glow.size.width @= 380.0
      glow.size.height @= 560.0
      glow.radius @= 190.0
      glow.backgroundColor @= everyui.Color.fromHex("#e0c020")
      glow.blur @= 6.0
      val spacer = new Container
      spacer.size.width @= 10.0
      spacer.size.height @= 10.0
      ui.children += glow
      everyui.keymap.Keymap.global.add("webgrow.restack", "Restack", everyui.keymap.Chord.parse("F9")) {
        ui.children @= (if (ui.children().exists(_ eq spacer)) Vector(glow, scroll) else Vector(spacer, glow, scroll))
        Platform.log("webgrow restacked")
      }
      everyui.keymap.Keymap.global.add("webgrow.hide", "Hide", everyui.keymap.Chord.parse("F10")) {
        held.visible @= false
        Platform.log("webgrow hidden")
      }
      everyui.keymap.Keymap.global.add("webgrow.show", "Show", everyui.keymap.Chord.parse("F11")) {
        held.visible @= true
        Platform.log("webgrow shown again")
      }
    }
    everyui.keymap.Keymap.global.add("webgrow.lose", "Lose", everyui.keymap.Chord.parse("F6")) {
      Platform.log("webgrow lost " + everyui.render.WebAbi.eui_web_lose(view.node.sg, 1))
    }
    everyui.keymap.Keymap.global.add("webgrow.drop", "Drop", everyui.keymap.Chord.parse("F5")) {
      Platform.log("webgrow dropped " + everyui.render.WebAbi.eui_web_lose(view.node.sg, 2))
    }
    everyui.keymap.Keymap.global.add("webgrow.mend", "Mend", everyui.keymap.Chord.parse("F7")) {
      everyui.render.WebAbi.eui_web_lose(view.node.sg, 0)
      Platform.log("webgrow mending")
    }
    everyui.keymap.Keymap.global.add("webgrow.out", "Out and back", everyui.keymap.Chord.parse("F4")) {
      scroll.content.children -= held
      Platform.log("webgrow out")
      Platform.after(0.25, () => {
        scroll.content.children += held
        Platform.log("webgrow back")
      })
    }
    everyui.keymap.Keymap.global.add("webgrow.again", "Out and in", everyui.keymap.Chord.parse("F3")) {
      scroll.content.children -= held
      scroll.content.children += held
      Platform.log("webgrow again")
    }
    ui.children += scroll
    if (arg("second").nonEmpty) {
      val second = new WebView("secondBridge")
      second.position.left @= 300.0
      second.position.top @= 20.0
      second.size.width @= 200.0
      second.size.height @= 80.0
      second.hear(words => Platform.log("webgrow second heard " + words))
      second.source @= arg("second")
      ui.children += second
      everyui.keymap.Keymap.global.add("webgrow.second", "Second", everyui.keymap.Chord.parse("F12")) {
        Platform.log("webgrow asked second " + second.focusPage())
      }
    }
    if (arg("field") == "1") {
      val field = new TextInput("Field", width = 240.0)
      field.position.left @= 20.0
      field.position.top @= 20.0
      field.value.attach(words => Platform.log("webgrow field " + words))
      ui.children += field
    }
    def give(): Unit = Platform.log("webgrow asked first " + view.focusPage())
    everyui.keymap.Keymap.global.add("webgrow.first", "First", everyui.keymap.Chord.parse("F2"))(give())
    WebView.focusedPage.attach(page => Platform.log("webgrow keyboard " +
      page.map(p => if (p eq view) "first" else "second").getOrElse("none")))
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
      if (arg("give") == "1") give()
      view.source @= arg("src")
      Platform.log("webgrow up " + arg("src"))
    }
  }
}

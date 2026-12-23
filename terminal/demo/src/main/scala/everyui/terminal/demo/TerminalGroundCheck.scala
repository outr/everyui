package everyui.terminal.demo

import everyui.{Color, ui}
import everyui.component.Container
import everyui.keymap.{Chord, Keymap}
import everyui.render.Platform
import everyui.terminal.{Terminal, TerminalOptions, TerminalTheme}
import reactify.*

/** The demo with `--check=ground` on Qt, and its web page with `?check=ground`: a terminal on a translucent theme
  * ground (`ground`, at 40%) over a magenta box filling the window (`behind`) and a green one over its right half,
  * from `split` (`beside`: a terminal drawn opaque on the one colour it sits on, not seen through, reads wrong on one
  * side), at `at`, `size` across, and in it a full-screen program's screen as a Textual app paints it: the alternate
  * screen, every cell `48;2` #121212 (`painted`), its last row a status bar of #005f87 (`bar`). For a check reading the
  * window's pixels at each step (QtTerminalGroundSpec; webcheck's TerminalGroundCheck, in Chrome), each step a key of
  * the check's (the walk's on Qt, the protocol's keyboard in Chrome), the focus kept off the terminal: F6 turns
  * `paintedGround` on, F7 leaves the alternate screen (the program ended), F8 draws the program's screen again and,
  * once its colour is drawn at the ground's alpha, clears it to the default background, F9 paints the normal screen
  * whole again with its bar, and F10 turns `paintedGround` off. Logs
  * `ground ready` once the screen is written, `ground why <reason>` (`Terminal.whyNotPaintedGround`, `none` where it
  * draws), and each change of `paintedColor` as `ground painted <#rrggbb or none> after <step>` (`off`, `on`, `left`,
  * `cleared`, `repainted`, `offagain`). */
object TerminalGroundCheck {
  val behind: Color = Color.fromHex("ff00ff")
  val beside: Color = Color.fromHex("00ff00")
  /** Where the green half begins, across the window. */
  val split: Double = 640.0
  val ground: Color = Color.fromHex("204080").withAlpha(0.4)
  val painted: Color = Color.fromHex("121212")
  val bar: Color = Color.fromHex("005f87")
  /** The terminal's corner in the window, and its size. */
  val at: (Double, Double) = (40.0, 40.0)
  val size: (Double, Double) = (800.0, 480.0)

  // the program's screen on `rows` rows: painted #121212 whole, its last row the bar, the cursor put back at the top
  private def screen(rows: Int): String = "\u001b[48;2;18;18;18m\u001b[2J\u001b[H\u001b[" + rows.toString + ";1H" +
    "\u001b[48;2;0;95;135m\u001b[2K\u001b[48;2;18;18;18m\u001b[1;1H"

  def run(): Unit = {
    val term = new Terminal(TerminalOptions(fontSize = 13.0, cursorBlink = false))
    term.openLinks = false
    term.theme @= TerminalTheme.of(everyui.theme.Theme.palette()).copy(background = ground)
    term.position.left @= at._1
    term.position.top @= at._2
    term.size.width @= size._1
    term.size.height @= size._2
    val box = new Container
    box.backgroundColor @= behind
    box.size.width := ui.size.width()
    box.size.height := ui.size.height()
    ui.children += box
    val half = new Container
    half.backgroundColor @= beside
    half.position.left @= split
    half.size.width := ui.size.width() - split
    half.size.height := ui.size.height()
    ui.children += half
    ui.children += term

    // the focus on something else, so the walk's keys reach the app's keymap and the terminal draws no live cursor
    val elsewhere = new Container
    elsewhere.size.width @= 1.0
    elsewhere.size.height @= 1.0
    elsewhere.position.top @= 790.0
    elsewhere.focusable @= true
    ui.children += elsewhere
    elsewhere.focus()

    var step = "off"
    term.paintedColor.attach(c => Platform.log("ground painted " + c.map(_.toHex.toLowerCase).getOrElse("none") +
      " after " + step))
    def rows: Int = term.dimensions().map(_.rows).getOrElse(24)
    def key(name: String, chord: String)(f: => Unit): Unit =
      Keymap.global.add("ground." + name, name, Chord.parse(chord)) {
        step = name
        f
        Platform.log("ground step " + name)
      }
    key("on", "F6")(term.paintedGround @= true)
    key("left", "F7")(term.write("\u001b[0m\u001b[?1049l"))
    key("cleared", "F8") {
      term.write("\u001b[?1049h" + screen(rows))
      // once drawn at the ground's alpha again, the program clears its screen to the default and stays
      var waiting = true
      term.paintedColor.attach(c => if (waiting && c.contains(painted)) {
        waiting = false
        Platform.log("ground painted again")
        term.write("\u001b[0m\u001b[2J")
      })
    }
    key("repainted", "F9")(term.write(screen(rows)))
    key("offagain", "F10")(term.paintedGround @= false)

    var started = false
    // (drawn again as the grid changes, as a program does on SIGWINCH: the bar always on the last row shown)
    term.dimensions.attach(_ => if (started && step == "off") term.write(screen(rows)))
    term.ready.attach(on => if (on && !started) {
      started = true
      Platform.log("ground why " + Terminal.whyNotPaintedGround.getOrElse("none"))
      term.write("\u001b[?1049h" + screen(rows))
      term.read(_ => Platform.log("ground ready " + term.dimensions().map(s => s.cols.toString + "x" +
        s.rows.toString).getOrElse("-")))
    })
  }
}

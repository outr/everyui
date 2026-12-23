package everyui.terminal

import everyui.{Color, ui}
import everyui.component.Container
import everyui.render.Host
import javafx.scene.Node
import javafx.scene.image.WritableImage
import javafx.scene.web.WebView

/** A terminal whose theme's ground is translucent, in JavaFX's web view: what is behind it shows through the ground,
  * painted once, while a cell background a program sets stays solid; and with `paintedGround` on, the background a
  * full-screen program paints most of its screen is drawn at the ground's alpha in place of it, its status bar solid,
  * until the program leaves its screen or clears it. */
class TerminalGroundSpec extends TerminalFxSpec {
  private def webViews(node: Node): List[WebView] = node match {
    case w: WebView => List(w)
    case p: javafx.scene.Parent => p.getChildrenUnmodifiable.toArray.toList.flatMap(n => webViews(n.asInstanceOf[Node]))
    case _ => Nil
  }

  private val term = "Object.values(terminalBridge.terminals)[0].term"
  private val behind = Color.fromHex("ff00ff")
  private val ground = Color.fromHex("1e1e2e").withAlpha(0.4)
  // what a Textual app paints its screen, and its status bar
  private val painted = Color.fromHex("121212")
  private val bar = Color.fromHex("005f87")

  // the scene's pixel at (x, y), as its red, green and blue
  private def pixel(x: Int, y: Int): (Int, Int, Int) = {
    val argb = Host.scene.snapshot(new WritableImage(Host.scene.getWidth.toInt, Host.scene.getHeight.toInt)).getPixelReader.getArgb(x, y)
    ((argb >> 16) & 0xff, (argb >> 8) & 0xff, argb & 0xff)
  }

  private def near(p: (Int, Int, Int), c: (Int, Int, Int)): Boolean =
    math.abs(p._1 - c._1) <= 3 && math.abs(p._2 - c._2) <= 3 && math.abs(p._3 - c._3) <= 3

  private def solid(c: Color): (Int, Int, Int) = (c.redInt, c.greenInt, c.blueInt)

  // `over` at the ground's alpha (0.4) on what is behind, once
  private def blended(over: Color): (Int, Int, Int) = {
    def mix(o: Int, u: Int): Int = math.round(o * 0.4 + u * 0.6).toInt
    (mix(over.redInt, behind.redInt), mix(over.greenInt, behind.greenInt), mix(over.blueInt, behind.blueInt))
  }

  // a terminal on the translucent ground over a magenta box, made and its web view found: `f` given it, a script run
  // in its page, and a cell's middle (column, row of the screen) in the scene's pixels
  private def withTerminal(f: (Terminal, String => Any, (Double, Double) => (Int, Int)) => Unit): Unit = {
    val t = fx {
      val t = new Terminal()
      t.theme @= TerminalTheme.of(everyui.theme.Theme.palette()).copy(background = ground)
      t.size.width @= 800.0
      t.size.height @= 480.0
      ui.children += new Container {
        backgroundColor @= behind
        size.width @= 800.0
        size.height @= 480.0
        children += t
      }
      t
    }
    try {
      withClue("the terminal was made: ") {
        eventually(60.0)(t.ready()) shouldBe true
      }
      val view = fx(webViews(Host.root).find(v =>
        v.getEngine.executeScript("!!window.terminalBridge && Object.keys(terminalBridge.terminals).length > 0") == true)).get
      // run on the FX thread: inside `eventually` as it is, or through `fx`
      def script(js: String): Any = view.getEngine.executeScript(js)
      fx(view.getPageFill) shouldBe javafx.scene.paint.Color.TRANSPARENT
      def cell(col: Double, row: Double): (Int, Int) = {
        val xy = fx(script(s"""(() => {
          const t = $term, r = t.element.querySelector('.xterm-screen').getBoundingClientRect();
          const w = r.width / t.cols, h = r.height / t.rows;
          return [r.left + $col * w, r.top + $row * h].map(Math.round).join(',');
        })()""")).toString.split(',').map(_.toInt)
        val (x, y) = fx((t.absoluteLeft.toInt, t.absoluteTop.toInt))
        (x + xy(0), y + xy(1))
      }
      f(t, script, cell)
    }
    finally {
      fx(t.dispose())
      fx(ui.children.clear())
    }
  }

  // (on the FX thread, inside `eventually`)
  private def at(p: (Int, Int)): (Int, Int, Int) = pixel(p._1, p._2)

  "A terminal with a translucent ground" should {
    "show what is behind it through the ground, and keep a program's cell backgrounds solid" in withTerminal { (t, script, cell) =>
      fx(t.write("\u001b[44m          \u001b[0m\r\n"))
      eventually(5.0)(script(s"$term.buffer.active.getLine(0).getCell(0).getBgColor()") == 4) shouldBe true
      // the middle of a cell on the first row, in the blue, and one far along the third, on the ground
      val blue = cell(4.5, 0.5)
      val cols = fx(script(s"$term.cols")).toString.toDouble.toInt
      val open = cell(cols - 5.5, 2.5)
      withClue("the ground blended once over what is behind it: ") {
        eventually(5.0)(near(at(open), blended(ground))) shouldBe true
      }
      withClue("the program's blue cell solid: ") {
        eventually(5.0)(near(at(blue), solid(t.theme().ansi(4)))) shouldBe true
      }
    }

    "draw a full-screen program's painted background at the ground's alpha, with paintedGround on" in withTerminal { (t, script, cell) =>
      val rows = fx(script(s"$term.rows")).toString.toDouble.toInt
      // a program's screen: the alternate one, painted #121212 whole, its last row a status bar
      val screen = "\u001b[?1049h\u001b[48;2;18;18;18m\u001b[2J\u001b[H" + "\u001b[" + rows.toString + ";1H" +
        "\u001b[48;2;0;95;135m\u001b[2K\u001b[48;2;18;18;18m\u001b[1;1H"
      fx(t.write(screen))
      val inside = cell(4.5, 2.5)
      val status = cell(4.5, rows - 0.5)
      withClue("off, the painted screen solid as before: ") {
        eventually(5.0)(near(at(inside), solid(painted))) shouldBe true
      }
      fx(t.paintedColor()) shouldBe None

      fx(t.paintedGround @= true)
      withClue("the colour behind most of the screen found: ") {
        eventually(5.0)(t.paintedColor().contains(painted)) shouldBe true
      }
      withClue("the painted screen drawn at the ground's alpha, the ground not under it as well: ") {
        eventually(5.0)(near(at(inside), blended(painted))) shouldBe true
      }
      withClue("the status bar solid: ") {
        eventually(5.0)(near(at(status), solid(bar))) shouldBe true
      }

      // the program gone, its screen left: the ground back, at once
      fx(t.write("\u001b[0m\u001b[?1049l"))
      withClue("leaving the alternate screen stops it: ") {
        eventually(5.0)(t.paintedColor().isEmpty) shouldBe true
      }
      withClue("the ground blended once again: ") {
        eventually(5.0)(near(at(inside), blended(ground))) shouldBe true
      }

      // again, then the program clears its screen to the default background and stays: the ground back once settled
      fx(t.write(screen))
      eventually(5.0)(t.paintedColor().contains(painted)) shouldBe true
      fx(t.write("\u001b[0m\u001b[2J"))
      withClue("a screen cleared to the default stops it once it settles: ") {
        eventually(5.0)(t.paintedColor().isEmpty) shouldBe true
      }
      withClue("the ground blended once on the cleared screen: ") {
        eventually(5.0)(near(at(inside), blended(ground))) shouldBe true
      }

      // painted again, then the option off: as it was, the painted screen solid over the embed's ground
      fx(t.write("\u001b[48;2;18;18;18m\u001b[2J" + "\u001b[" + rows.toString + ";1H\u001b[48;2;0;95;135m\u001b[2K"))
      eventually(5.0)(t.paintedColor().contains(painted)) shouldBe true
      fx(t.paintedGround @= false)
      withClue("off again, the painted screen solid: ") {
        eventually(5.0)(t.paintedColor().isEmpty && near(at(inside), solid(painted))) shouldBe true
      }
      fx(t.backgroundColor()) shouldBe ground
    }

    "change nothing on an opaque ground" in withTerminal { (t, script, cell) =>
      fx(t.theme @= t.theme().copy(background = ground.withAlpha(1.0)))
      fx(t.paintedGround @= true)
      fx(t.write("\u001b[48;2;18;18;18m\u001b[2J"))
      val inside = cell(4.5, 2.5)
      eventually(5.0)(near(at(inside), solid(painted))) shouldBe true
      fx(t.paintedColor()) shouldBe None
      fx(t.backgroundColor()) shouldBe ground.withAlpha(1.0)
    }
  }
}

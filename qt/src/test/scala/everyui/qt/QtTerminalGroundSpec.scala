package everyui.qt

import everyui.Color
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.File

/** A full-screen program's painted background drawn at a translucent ground's alpha (`Terminal.paintedGround`), as the
  * screen shows it, under each renderer: the terminal demo's `--check=ground` (TerminalGroundCheck) on an X display of
  * the spec's own, a terminal on a ground at 40% over a magenta box, holding a Textual app's screen (the alternate
  * screen painted #121212 whole, its last row a #005f87 bar). Off, the painted cells are solid, as before. On, a cell
  * reads #121212 laid at 40% over the magenta once (not over the ground as well), the bar solid. Leaving the alternate
  * screen, the ground is back, blended once; so it is when the program clears its screen to the default and stays, once
  * that has settled; and with the option off again, the painted screen is solid. The window's pixels are read by the
  * walk's `shows` (waiting, by the progress the app makes, until the point reads the colour) and saved at each step
  * (`screen:`), where this reads them again. Under raster, too: an embed whose guest paints its ground
  * (`Embed.groundByGuest`) is laid over the window's pixels while nothing is over it (DESIGN.md: "A guest seen through
  * under raster"), so it draws the same: a green box over the right half behind tells it from one drawn opaque on the
  * one colour it sits on. */
class QtTerminalGroundSpec extends AnyWordSpec with Matchers {
  QtLayerSpec.started

  private val root = SpecTarget("everyui-qt-terminal-ground-spec").getAbsoluteFile

  // TerminalGroundCheck's colours and where its terminal is (the demo is not on this module's class path): the magenta
  // behind, the ground at 40%, the program's screen and its bar
  private object TerminalGroundCheck {
    val behind: Color = Color.fromHex("ff00ff")
    val beside: Color = Color.fromHex("00ff00")
    val ground: Color = Color.fromHex("204080").withAlpha(0.4)
    val painted: Color = Color.fromHex("121212")
    val bar: Color = Color.fromHex("005f87")
    val at: (Double, Double) = (40.0, 40.0)
    val size: (Double, Double) = (800.0, 480.0)
  }
  private val alpha = TerminalGroundCheck.ground.alpha

  private def hex(c: (Int, Int, Int)): String = "%02x%02x%02x".format(c._1, c._2, c._3)
  private def solid(c: Color): (Int, Int, Int) = (c.redInt, c.greenInt, c.blueInt)
  // `over` at the ground's alpha on what is behind (the magenta, or the green right half), once
  private def blended(over: Color, b: Color = TerminalGroundCheck.behind): (Int, Int, Int) = {
    def mix(o: Int, u: Int): Int = math.round(o * alpha + u * (1 - alpha)).toInt
    (mix(over.redInt, b.redInt), mix(over.greenInt, b.greenInt), mix(over.blueInt, b.blueInt))
  }
  // the painted colour laid over the ground too (what it must not be), and the colours checked for
  private val doubled: (Int, Int, Int) = {
    val g = blended(TerminalGroundCheck.ground)
    val p = TerminalGroundCheck.painted
    def mix(o: Int, u: Int): Int = math.round(o * alpha + u * (1 - alpha)).toInt
    (mix(p.redInt, g._1), mix(p.greenInt, g._2), mix(p.blueInt, g._3))
  }
  private val paintedSolid = solid(TerminalGroundCheck.painted)
  private val paintedThrough = blended(TerminalGroundCheck.painted)
  private val groundThrough = blended(TerminalGroundCheck.ground)
  private val paintedBeside = blended(TerminalGroundCheck.painted, TerminalGroundCheck.beside)
  private val groundBeside = blended(TerminalGroundCheck.ground, TerminalGroundCheck.beside)
  private val barSolid = solid(TerminalGroundCheck.bar)

  // how far a channel may be from what is wanted: the blend's rounding, as the JavaFX spec allows
  private val by = 4

  // the point read: the middle of the terminal, inside the grid on any font; the bar looked for down its column
  private val (tx, ty) = TerminalGroundCheck.at
  private val (tw, th) = TerminalGroundCheck.size
  private val inside = ((tx + tw / 2).toInt, (ty + th / 2).toInt)
  // and one over the green half: a terminal drawn opaque on the one colour it sits on reads wrong at one of the two
  private val right = ((tx + tw * 0.9).toInt, (ty + th / 2).toInt)

  private def close(c: Int, want: (Int, Int, Int)): Boolean =
    math.abs(((c >> 16) & 0xff) - want._1) <= by && math.abs(((c >> 8) & 0xff) - want._2) <= by &&
      math.abs((c & 0xff) - want._3) <= by

  "The colours checked" should {
    "tell the painted colour seen through from the ground seen through, from it solid, and from it doubled" in {
      val all = List(paintedSolid, paintedThrough, groundThrough, doubled, paintedBeside, groundBeside)
      for (a <- all; b <- all if a != b) close((a._1 << 16) | (a._2 << 8) | a._3, b) shouldBe false
    }
  }

  for (renderer <- QtOnDisplay.renderers) {
    s"A full-screen program's painted ground under the $renderer renderer" should {
      lazy val dir = new File(root, renderer)
      val steps = List("off", "on", "left", "cleared", "repainted", "offagain")
      def png(step: String): File = new File(dir, step + ".png")
      def shows(c: (Int, Int, Int), p: (Int, Int) = inside): String =
        "shows:" + p._1 + ":" + p._2 + ":" + hex(c) + ":" + by + ":20"
      lazy val ran = {
        steps.foreach(s => png(s).delete())
        val walk = List("until:ground ready:90", shows(paintedSolid), "screen:" + png("off"),
          "key:F6", "until:ground painted #121212 after on:20", shows(paintedThrough),
          shows(paintedBeside, right), "screen:" + png("on"),
          "key:F7", "until:ground painted none after left:20", shows(groundThrough),
          shows(groundBeside, right), "screen:" + png("left"),
          "key:F8", "until:ground painted none after cleared:30", shows(groundThrough),
          shows(groundBeside, right), "screen:" + png("cleared"),
          "key:F9", "until:ground painted #121212 after repainted:20", shows(paintedThrough),
          shows(paintedBeside, right), "screen:" + png("repainted"),
          "key:F10", "until:ground painted none after offagain:20", shows(paintedSolid), "screen:" + png("offagain"),
          "quit").mkString(";")
        QtOnDisplay.run(SpecApps.terminalDemo, Seq("--check=ground"), walk, "1", dir,
          seconds = 180, renderer = renderer)
      }
      def clue: String = ran.lines.takeRight(40).mkString("\n")
      def picture(step: String): (Array[Int], Int, Int) = {
        val f = png(step)
        withClue(f.toString + " was not saved: " + clue) { f.isFile shouldBe true }
        QtOnDisplay.decode(f)
      }
      def at(step: String, p: (Int, Int)): Int = {
        val (px, w, _) = picture(step)
        val k = w / 1280.0
        px(math.floor(p._2 * k).toInt * w + math.floor(p._1 * k).toInt)
      }
      def check(step: String, what: String, want: (Int, Int, Int), p: (Int, Int) = inside): Unit = {
        val c = at(step, p)
        withClue(what + " in " + step + ".png is #" + "%06x".format(c & 0xffffff) + ", not #" + hex(want) + ": ") {
          close(c, want) shouldBe true
        }
      }
      // the longest run of rows down the terminal's middle column reading the bar's colour
      def barRows(step: String): Int = {
        val (px, w, h) = picture(step)
        val k = w / 1280.0
        val x = math.floor(inside._1 * k).toInt
        var best = 0
        var run = 0
        for (y <- math.floor(ty * k).toInt until math.min(h, math.ceil((ty + th) * k).toInt)) {
          if (close(px(y * w + x), barSolid)) run += 1 else run = 0
          best = math.max(best, run)
        }
        best
      }

      "run to its end, the terminal's painted ground drawn here" in {
        withClue(clue) {
          ran.code shouldBe 0
          ran.lines.filter(_.contains("ran out")) shouldBe Nil
          ran.lines.exists(_.contains("[ui] ground why none")) shouldBe true
        }
      }
      "draw the painted screen solid while paintedGround is off, its bar solid" in {
        check("off", "the painted screen", paintedSolid)
        withClue("the bar's rows: ") { barRows("off") should be >= 6 }
      }
      "draw the painted screen at the ground's alpha once, not over the ground too, its bar solid, with it on" in {
        check("on", "the painted screen", paintedThrough)
        check("on", "the painted screen over the green half", paintedBeside, right)
        withClue("the bar's rows: ") { barRows("on") should be >= 6 }
        withClue(ran.lines.filter(_.contains("ground painted")).mkString("\n")) {
          ran.lines.exists(_.contains("[ui] ground painted #121212 after on")) shouldBe true
        }
      }
      "show the ground blended once as the program leaves its screen" in {
        check("left", "the ground", groundThrough)
        check("left", "the ground over the green half", groundBeside, right)
        barRows("left") shouldBe 0
      }
      "show the ground blended once on a screen cleared to the default, once settled" in {
        withClue(clue) { ran.lines.exists(_.contains("[ui] ground painted again")) shouldBe true }
        check("cleared", "the ground", groundThrough)
        check("cleared", "the ground over the green half", groundBeside, right)
      }
      "draw a screen painted again at the ground's alpha, and solid once paintedGround is off again" in {
        check("repainted", "the painted screen", paintedThrough)
        check("repainted", "the painted screen over the green half", paintedBeside, right)
        withClue("the bar's rows: ") { barRows("repainted") should be >= 6 }
        check("offagain", "the painted screen", paintedSolid)
        withClue("the bar's rows: ") { barRows("offagain") should be >= 6 }
      }
    }
  }
}

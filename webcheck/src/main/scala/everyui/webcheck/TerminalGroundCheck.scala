package everyui.webcheck

import fabric.*
import rapid.*

import java.awt.image.BufferedImage
import java.nio.file.Paths
import scala.concurrent.duration.*

/** A full-screen program's painted background drawn at a translucent ground's alpha (`Terminal.paintedGround`) on the
  * web, in a real (headless, muted) Chrome: the terminal demo's page (`sbt terminalDemo/demoBundle`, terminal/demo/out-web)
  * with `?check=ground` (the demo's TerminalGroundCheck), a terminal on a ground at 40% over a magenta box, holding a
  * Textual app's screen (the alternate screen painted #121212 whole, its last row a #005f87 bar), each step a key sent
  * by the protocol's own keyboard. The page's pixels are read from its screenshots (`Page.captureScreenshot`): off, the
  * painted cells solid; on, a cell #121212 laid at 40% over the magenta once (not over the ground as well), the bar solid;
  * the program's screen left, the ground blended once; so too a screen cleared to the default, once settled; and the
  * option off again, the painted screen solid. Where a step's colour does not come, the check says what the point read.
  * Exits 1 where a check fails.
  *
  *   TerminalGroundCheck <page dir> [--chrome <binary>]
  */
object TerminalGroundCheck extends RapidApp {
  private val usage = "usage: TerminalGroundCheck <page dir> [--chrome <binary>]"

  // the demo's TerminalGroundCheck: the magenta behind, the ground at 40%, the program's screen and its bar, and where
  // its terminal is
  private val behind = 0xff00ff
  private val ground = 0x204080
  private val alpha = 0.4
  private val painted = 0x121212
  private val bar = 0x005f87
  private val (tx, ty, tw, th) = (40, 40, 800, 480)
  private val inside = (tx + tw / 2, ty + th / 2)

  private def ch(c: Int, s: Int): Int = (c >> s) & 0xff
  // `over` at the ground's alpha on what is behind, once
  private def blend(over: Int, under: Int): Int =
    List(16, 8, 0).map(s => math.round(ch(over, s) * alpha + ch(under, s) * (1 - alpha)).toInt << s).sum
  private val paintedThrough = blend(painted, behind)
  private val groundThrough = blend(ground, behind)
  private def close(c: Int, want: Int): Boolean = List(16, 8, 0).forall(s => math.abs(ch(c, s) - ch(want, s)) <= 4)
  private def hex(c: Int): String = "#%06x".format(c & 0xffffff)

  override def run(args: List[String]): Task[Unit] = {
    val chrome = args.dropWhile(_ != "--chrome").drop(1).headOption.getOrElse(DevTools.defaultChrome)
    val page = Paths.get(args.headOption.getOrElse(sys.error(usage))).toAbsolutePath.resolve("index.html")
    var failed = List.empty[String]
    def check(what: String, ok: Boolean): Unit = {
      println((if (ok) "[ground] ok " else "[ground] FAILED ") + what)
      System.out.flush()
      if (!ok) failed :+= what
    }
    DevTools.around(chrome) { b =>
      def said(words: String): Option[String] =
        b.lines.toArray.map(_.toString).find(_.contains(words)).map(l => l.substring(l.indexOf(words) + words.length).trim)
      def logged(words: String, seconds: Double = 30.0): Task[Boolean] =
        DevTools.until(Task(said(words).nonEmpty), seconds)(identity)
      def key(name: String, code: Int): Task[Unit] = for {
        _ <- b.send("Input.dispatchKeyEvent", obj("type" -> str("rawKeyDown"), "key" -> str(name), "code" -> str(name),
          "windowsVirtualKeyCode" -> num(code)))
        _ <- b.send("Input.dispatchKeyEvent", obj("type" -> str("keyUp"), "key" -> str(name), "code" -> str(name),
          "windowsVirtualKeyCode" -> num(code)))
      } yield ()
      // the page's picture once the terminal's middle reads `want` (the last one taken where it never does)
      def shows(want: Int): Task[BufferedImage] =
        DevTools.until(b.picture(), 20.0)(i => close(i.getRGB(inside._1, inside._2), want))
      // the longest run of rows down the terminal's middle column reading the bar's colour
      def barRows(i: BufferedImage): Int = {
        var best = 0
        var run = 0
        for (y <- ty until math.min(i.getHeight, ty + th)) {
          if (close(i.getRGB(inside._1, y), bar)) run += 1 else run = 0
          best = math.max(best, run)
        }
        best
      }
      // a step: its key, the colour it is to draw at once said by the terminal, and the page's picture with it drawn
      def step(name: String, code: Int, words: String, want: Int, what: String, bars: Boolean): Task[Unit] = for {
        _ <- key(name, code)
        heard <- logged(words)
        picture <- shows(want)
      } yield {
        check(name + ": the terminal says " + words + " (" +
          b.lines.toArray.map(_.toString).filter(_.contains("ground painted")).mkString(" / ") + ")", heard)
        val c = picture.getRGB(inside._1, inside._2)
        check(name + ": " + what + " reads " + hex(want) + " (" + hex(c) + ")", close(c, want))
        val rows = barRows(picture)
        if (bars) check(name + ": the bar solid " + hex(bar) + " (" + rows + " rows)", rows >= 6)
        else check(name + ": no bar (" + rows + " rows)", rows == 0)
      }
      for {
        _ <- b.size(1280, 800)
        _ <- b.navigate(page.toUri.toString + "?check=ground")
        ready <- logged("ground ready", 60.0)
        _ = check("the terminal was made and its screen written", ready)
        _ = check("the painted ground drawn on the web (" + said("ground why ").getOrElse("") + ")",
          said("ground why ").contains("none"))
        off <- shows(painted)
        _ = {
          val c = off.getRGB(inside._1, inside._2)
          check("off: the painted screen solid " + hex(painted) + " (" + hex(c) + ")", close(c, painted))
          check("off: the bar solid (" + barRows(off) + " rows)", barRows(off) >= 6)
        }
        _ <- step("F6", 117, "ground painted #121212 after on", paintedThrough,
          "the painted screen at the ground's alpha once, not over the ground too", bars = true)
        _ <- step("F7", 118, "ground painted none after left", groundThrough,
          "the ground blended once, the program's screen left", bars = false)
        _ <- step("F8", 119, "ground painted none after cleared", groundThrough,
          "the ground blended once, the screen cleared to the default and settled", bars = false)
        _ = check("F8: the screen painted again before it was cleared", said("ground painted again").nonEmpty)
        _ <- step("F9", 120, "ground painted #121212 after repainted", paintedThrough,
          "the screen painted again at the ground's alpha", bars = true)
        _ <- step("F10", 121, "ground painted none after offagain", painted,
          "the painted screen solid, paintedGround off again", bars = true)
        _ <- Task.sleep(100.millis)
      } yield ()
    }.map { _ =>
      println(if (failed.isEmpty) "[ground] all passed" else "[ground] failed: " + failed.size)
      if (failed.nonEmpty) sys.exit(1)
    }
  }
}

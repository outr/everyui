package everyui.qt

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.File

/** A Markdown list streamed into a chat's bubble, as Voidcraft saw it on the JVM edition under raster, Plasma on
  * Wayland (2026-12-16): the paragraph before it drew, but the list kept its room in the grown bubble and drew nothing
  * there until a selection drew its words again. QtStreamedListSpec holds that the window's store has the list, which it
  * reads in the spec's own process, offscreen; what it cannot see is the way from the store to the screen. Here the
  * example's `demo=streamedlist` (StreamedListDemo) runs on a headless KWin of the spec's own, under each renderer:
  * plain, with a glyph turning in the bubble, with the app drawn at 1.25, and with a web view in the window (a
  * terminal's or an editor's, as Voidcraft's has, which has the store go to the screen through the RHI). Once the list
  * has streamed in, and again once the words settle, with the app asked for nothing, what KWin shows of the window
  * (QtOnDisplay.capture, the compositor's own picture) has ink in every line of the list's words, and is what a whole
  * repaint draws there. The app's store (eui_test_screen) is saved beside it, after the capture, so a failure says
  * whether the store was behind or only the screen. */
class QtStreamedListWaylandSpec extends AnyWordSpec with Matchers {
  QtLayerSpec.started

  private val width = 600
  private val height = 700
  private val bubble = 0x22304a

  private def installed(binary: String): Boolean = new File("/usr/bin/" + binary).canExecute

  // a channel more than `by` apart
  private def differs(a: Int, b: Int, by: Int = 2): Boolean =
    (0 until 24 by 8).exists(s => math.abs(((a >> s) & 0xff) - ((b >> s) & 0xff)) > by)

  /** KWin's capture as ARGB pixels, `width` across, its bytes read in the order (`bgra`, or RGBA) given. */
  private def pixels(raw: Array[Byte], bgra: Boolean): Array[Int] = Array.tabulate(raw.length / 4) { i =>
    def at(k: Int): Int = raw(i * 4 + k) & 0xff
    if (bgra) (at(3) << 24) | (at(2) << 16) | (at(1) << 8) | at(0)
    else (at(3) << 24) | (at(0) << 16) | (at(1) << 8) | at(2)
  }

  /** A line of the list's words: its box in the window's logical pixels. */
  private case class Row(left: Int, top: Int, w: Int, h: Int)

  private def rowsOf(lines: List[String]): List[Row] = lines.flatMap { l =>
    "streamedlist row (\\d+) (\\d+) (\\d+) (\\d+)".r.findFirstMatchIn(l).map(m =>
      Row(m.group(1).toInt, m.group(2).toInt, m.group(3).toInt, m.group(4).toInt))
  }

  /** The pixel indices of `r` in a picture `across` wide and `down` high, at `s` of the window's pixels a logical one. */
  private def inside(r: Row, across: Int, down: Int, s: Double): Seq[Int] = {
    val xs = math.floor(r.left * s).toInt until math.min(across, math.floor((r.left + r.w) * s).toInt)
    val ys = math.floor(r.top * s).toInt until math.min(down, math.floor((r.top + r.h) * s).toInt)
    ys.flatMap(y => xs.map(x => y * across + x))
  }

  private def streamed(name: String, renderer: String, args: Seq[String]): Unit = {
    assume(installed("kwin_wayland") && installed("kwin_wayland_wrapper") && installed("busctl") &&
      installed("dbus-daemon"), "a headless KWin, with its own bus for its captures")
    val dir = SpecTarget("everyui-qt-streamed-list-wayland/" + name + "-" + renderer).getAbsoluteFile
    val shots = new File(dir, "shots")
    shots.mkdirs()
    Option(shots.listFiles()).toList.flatten.foreach(_.delete())
    var captures = Map.empty[Int, Option[Array[Byte]]]
    val ran = QtOnDisplay.run(SpecApps.example, Seq("--demo=streamedlist", "--size=" + width + "x" + height,
      "--assets=" + QtOnDisplay.assets, "--shots=" + shots.getPath) ++ args, "", "1", dir, seconds = 180,
      renderer = renderer, wayland = true, loss = "restart", compositor = (log, bus, _) => {
        def said(line: String): Boolean = log.isFile &&
          new String(java.nio.file.Files.readAllBytes(log.toPath), "UTF-8").contains(line)
        // (each capture once the app has had a second of the work it was given, KWin its frames: `Progress`, not the
        // clock; the file the demo waits on is written whatever came of it, so the app goes on)
        def capture(n: Int, line: String): Unit = {
          Progress.patiently(120.0)(said(line))
          Progress.sleep(Seq(Progress.self), 1.0)
          captures += n -> QtOnDisplay.capture(bus)
          java.nio.file.Files.write(new File(shots, "captured-" + n).toPath, Array.emptyByteArray)
        }
        capture(1, "streamedlist streamed")
        capture(2, "streamedlist settled")
      })
    withClue(ran.lines.takeRight(30).mkString("\n") + "\n") {
      ran.code shouldBe 0
      ran.lines.exists(_.contains("streamedlist done")) shouldBe true
      for ((n, from, to) <- List((1, "streamedlist streamed", "streamedlist settled"),
                                 (2, "streamedlist settled", "streamedlist done"))) {
        val rows = rowsOf(ran.after(from).takeWhile(l => !l.contains(to)))
        val raw = captures.get(n).flatten
        val store = ran.lines.find(_.contains("streamedlist pictures " + n + " ")).map(_.trim.split(' ').last)
        withClue(s"$name under $renderer, ${if (n == 1) "streamed" else "settled"} (the store saved: ${store.getOrElse("-")}, " +
          s"in $shots): ") {
          rows.size should be >= 3
          raw.isDefined shouldBe true
          val bytes = raw.get
          // its size on the screen: as the window's, at `s` of the screen's pixels a logical one
          val s = math.sqrt(bytes.length / 4.0 / (width * height))
          val across = math.round(width * s).toInt
          val down = bytes.length / 4 / across
          val (whole, wholeWidth, wholeHeight) = QtOnDisplay.decode(new File(shots, "whole-" + n + ".png"))
          // the order KWin wrote its bytes in: the one nearer the whole repaint
          val shown = if (wholeWidth != across || wholeHeight != down) pixels(bytes, bgra = true) else {
            val (b, r) = (pixels(bytes, bgra = true), pixels(bytes, bgra = false))
            if (b.indices.count(i => differs(b(i), whole(i))) <= r.indices.count(i => differs(r(i), whole(i)))) b else r
          }
          rows.foreach { row =>
            withClue(s"the line at $row: ") {
              val at = inside(row, across, down, s)
              at.count(i => differs(shown(i), bubble)) should be > 0
              // what the compositor shows of it is what a whole repaint draws there (to rounding: a line not drawn
              // differs in every pixel of its words, a fiftieth of its box and more)
              if (wholeWidth == across && wholeHeight == down)
                at.count(i => differs(shown(i), whole(i), by = 8)) should be <= at.size / 50
            }
          }
        }
      }
    }
  }

  for (renderer <- QtOnDisplay.renderers) {
    s"A Markdown list streamed into a bubble on Wayland under the $renderer renderer" should {
      "be on the screen as it comes in, with nothing else drawing it again" in streamed("plain", renderer, Nil)
      "be on the screen where a glyph turning in the bubble has it drawn through its effect" in
        streamed("spinning", renderer, Seq("--spin=1"))
      "be on the screen with the app drawn larger" in streamed("larger", renderer, Seq("--zoom=1.25"))
      "be on the screen with a web view in the window" in streamed("embed", renderer, Seq("--embed=1"))
    }
  }
}

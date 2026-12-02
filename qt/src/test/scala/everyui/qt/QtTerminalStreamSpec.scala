package everyui.qt

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.File
import java.util.Base64

/** What fish 4 prints as a line is typed with its autosuggestions on, replayed into a terminal under each renderer (the
  * terminal demo's `--check=stream`, TerminalStreamCheck, on an X display of the spec's own): fish 4.9's own output in
  * a pty, recorded with its timing as `echo https://example.com/some/path` was typed 30 ms a key and run (data/
  * fish-echo.stream: the line redrawn at each key, the suggestion drawn and erased after the cursor, the cursor put back
  * by `\r` and a count of columns). Voidcraft saw `eecho https://txample.com/...` left on the screen and a link to the
  * wrong address: two of fish's reads written in each other's place, which its relay did (not the terminal: here they
  * come through as they were read, and every cell is right).
  *
  * The text xterm.js holds after it is Chrome's, read from the same xterm.js in headless Chrome fed the same recording
  * (data/fish-echo.chrome.txt), whether written a read at a time at its moment or all at once; the address at the line
  * is the one typed, read from the buffer as a click resolves it; and the terminal fed a read at a time is drawn
  * pixel for pixel as the one fed it all at once beside it, so no cell is left painted as it was before a redraw. */
class QtTerminalStreamSpec extends AnyWordSpec with Matchers {
  QtLayerSpec.started

  private def data(name: String): File = Seq("src/test/data", "qt/src/test/data", "../src/test/data")
    .map(d => new File(d, name)).find(_.isFile).getOrElse(new File("qt/src/test/data", name)).getAbsoluteFile

  private val chrome = new String(java.nio.file.Files.readAllBytes(data("fish-echo.chrome.txt").toPath), "UTF-8").stripLineEnd

  for (renderer <- QtOnDisplay.renderers) {
    s"fish's line redrawn as it is typed, under the $renderer renderer" should {
      lazy val dir = new File("target/everyui-qt-terminal-stream-spec/" + renderer).getAbsoluteFile
      lazy val shot = new File(dir, "shot.png")
      lazy val ran = {
        shot.delete()
        QtOnDisplay.run(SpecApps.terminalDemo, Seq("--check=stream", "--stream=" + data("fish-echo.stream"),
          "--shot=" + shot), "", "1", dir, seconds = 120, renderer = renderer)
      }
      def said(what: String): Option[String] =
        ran.lines.find(_.contains("[ui] stream " + what + " ")).map(_.split("stream " + what + " ", 2).last.trim)
      def text(what: String): String = said(what).map(b => new String(Base64.getDecoder.decode(b), "UTF-8")).getOrElse("")

      "run to its end, the terminals laid out to the recording's grid" in {
        withClue(ran.lines.takeRight(40).mkString("\n")) {
          ran.code shouldBe 0
          said("grid") shouldBe Some("58x30")
          ran.lines.exists(_.contains("[ui] stream done")) shouldBe true
        }
      }
      "hold Chrome's text, written a read at a time as it came" in {
        text("left") shouldBe chrome
      }
      "hold Chrome's text, written all at once" in {
        text("right") shouldBe chrome
      }
      "give the address typed for a click on the line, from the buffer" in {
        withClue(ran.lines.filter(_.contains("stream")).mkString("\n")) {
          said("link") shouldBe Some("https://example.com/some/path")
        }
      }
      "draw the one written a read at a time as the one written at once" in {
        val boxes = said("boxes").getOrElse("").split(' ').toList.flatMap(_.toIntOption)
        boxes should have size 6
        val List(ax, ay, bx, by, w, h) = boxes: @unchecked
        val (px, width, _) = QtOnDisplay.decode(shot)
        var differ = 0
        var ink = 0
        for (y <- 0 until h; x <- 0 until w) {
          val a = px((ay + y) * width + ax + x)
          if (a != px((by + y) * width + bx + x)) differ += 1
          if ((a & 0xffffff) != (px(ay * width + ax) & 0xffffff)) ink += 1
        }
        withClue(s"$differ pixels of ${w * h} differ (in $shot): ") { differ shouldBe 0 }
        // (and something was drawn: the prompt, the line and its output)
        ink should be > 2000
      }
    }
  }
}

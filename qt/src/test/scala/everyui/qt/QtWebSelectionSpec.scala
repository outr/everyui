package everyui.qt

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.File

/** A WebView's selection drawn as a browser draws it as the focus comes and goes, where Voidcraft's check of 0.1.86 found
  * it otherwise (2026-12-08, its email reader under i3): a press outside the page took the keys back to the app, but the
  * page's selection stayed drawn in the active colour, Chromium keeping the frame that had the focus focused while the
  * page as a whole was. Here a page's words are selected by a press in it, then a press on the plain band above it (which
  * takes no focus) must draw them in the inactive colour, and a press back in the page in the active one again; for a
  * sandboxed page (an iframe in its host document) and an unsandboxed one, under each renderer, in the example's
  * `--demo=webgrow` (WebGrowDemo).
  *
  * The display has a window manager of its own (i3, QtOnDisplay's `wm`): on a display with none no window is active,
  * and Chromium draws every selection in a window that is not active in the inactive colour, so the active colour is
  * never seen and the check would pass whatever the press did (Voidcraft saw it grey under no window manager). Its
  * colours are read from what the screen shows (QtWalk's `screen:`), not named: the active colour is the one drawn after
  * the first press, which must be no page's white, and the inactive one must stand apart from it. */
class QtWebSelectionSpec extends AnyWordSpec with Matchers {
  QtLayerSpec.started

  private val root = SpecTarget("everyui-qt-web-selection-spec").getAbsoluteFile

  private def write(name: String, text: String): File = {
    root.mkdirs()
    val f = new File(root, name)
    java.nio.file.Files.write(f.toPath, text.getBytes("UTF-8"))
    f
  }

  // A white page 400 px tall whose one line, 100 px down (the window's y 220 to about 270, the view standing at 120),
  // is thirty no-break spaces at 40 px: selected, it is all selection colour and no ink. Each click in the page selects
  // the line again (after the press has put the caret where it fell), and says so; `sandboxed` says how it is heard
  private def page(sandboxed: Boolean): File = write("selection-" + (if (sandboxed) "sandboxed" else "plain") + ".html",
    """<!doctype html><html><head><meta charset="utf-8"><style>html{overflow:hidden}
      |html,body{margin:0;background:#ffffff}#line{margin:0;padding-top:100px;font:40px monospace;white-space:pre}
      |</style></head><body><p id="line"></p><script>
      |var line = document.getElementById('line');
      |line.textContent = ' '.repeat(30);
      |function tell(m) { parent.postMessage(m, '*'); }
      |addEventListener('click', function () {
      |  var r = document.createRange(); r.selectNodeContents(line);
      |  var s = getSelection(); s.removeAllRanges(); s.addRange(r);
      |  tell('selected ' + String(s).length);
      |});
      |tell('height 400');
      |addEventListener('load', function () { tell('ready'); });
      |</script></body></html>""".stripMargin)

  // the point looked at: on the selected line, left of where the page is pressed
  private val (atX, atY) = (200, 245)

  private def pixel(png: File): (Int, Int, Int) = {
    val (px, w, _) = QtOnDisplay.decode(png)
    val c = px(atY * w + atX)
    ((c >> 16) & 0xff, (c >> 8) & 0xff, c & 0xff)
  }

  private def apart(a: (Int, Int, Int), b: (Int, Int, Int)): Int =
    List(a._1 - b._1, a._2 - b._2, a._3 - b._3).map(math.abs).max

  for (renderer <- QtOnDisplay.renderers; sandboxed <- List(true, false)) {
    val kind = if (sandboxed) "sandboxed" else "unsandboxed"
    s"A selection in an $kind WebView under the $renderer renderer, in an active window" should {
      "be drawn inactive after a press outside the page, and active again after a press back in it" in {
        // OPEN (2026-12-10): a sandboxed page's first press can leave its frame blurred, under either renderer: Chromium
        // focuses the page's frame as it is pressed and blurs it again at once (the page heard focus, then blur, its
        // view's focus unchanged), and the host's focusing it again (focusPage) brings it back in some runs, not all.
        // So this case's first reading is not yet sure. Not a regression (0.1.86 did the same); being worked on, not
        // written off
        if (sandboxed) pending
        val dir = new File(root, renderer + "/" + kind)
        val shot = (name: String) => new File(dir, name + ".png")
        // (pressed in the page below its line, through the window as a person's press comes; then on the band above it,
        // which takes no focus; then in the page again. A second's wait after each press, for the frame it changes)
        val walk = List("until:webgrow heard ready:60", "until:webgrow height 400:10", "activate", "wait:1", "wclick:450:450",
          "until:webgrow heard selected:10", "wait:1", "screen:" + shot("active"), "log:pressing", "wclick:450:60",
          "wait:1", "screen:" + shot("away"), "log:back", "wclick:450:450", "until:webgrow heard selected:10", "wait:1",
          "screen:" + shot("back"), "quit").mkString(";")
        val ran = QtOnDisplay.run(SpecApps.example, Seq("--demo=webgrow", "--size=900x640", "--src=" + page(sandboxed)
          .toURI.toString, "--ground=20a0a0") ++ (if (sandboxed) Seq("--sandboxed=1") else Nil), walk, "1", dir,
          renderer = renderer, env = _ => QtWebFileSpec.silent, wm = true)
        withClue(ran.lines.takeRight(40).mkString("\n")) {
          ran.code shouldBe 0
          ran.lines.filter(_.contains("ran out")) shouldBe Nil
          val (active, away, back) = (pixel(shot("active")), pixel(shot("away")), pixel(shot("back")))
          withClue(s"active $active, away $away, back $back: ") {
            apart(active, (255, 255, 255)) should be > 40
            apart(active, away) should be > 24
            apart(active, back) should be <= 12
          }
        }
      }
    }
  }
}

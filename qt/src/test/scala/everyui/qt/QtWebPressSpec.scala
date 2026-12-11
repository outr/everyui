package everyui.qt

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.File

// A sandboxed WebView's first press, as a person's comes: X input on the spec's own display (xdotool, never the desktop),
// where QtWebSelectionSpec's presses are the app's own. Qt WebEngine focuses the view's top document as it hands a press
// on to the page's frame, a process of its own, and where that focus came last the page was blurred after its press, its
// selection drawn inactive until a second (4 of 6 rounds before the frame took its focus back itself, everyui_qt_web's
// PressScript). Three rounds under each renderer, the race being one; each the press in the page, one on the band above
// it (which takes no focus), and one back in the page.
class QtWebPressSpec extends AnyWordSpec with Matchers {
  QtLayerSpec.started

  private val root = SpecTarget("everyui-qt-web-press").getAbsoluteFile

  private def write(name: String, text: String): File = {
    root.mkdirs()
    val f = new File(root, name)
    java.nio.file.Files.write(f.toPath, text.getBytes("UTF-8"))
    f
  }

  // a line of spaces, selected as the page is clicked, and the page's focus told as it changes
  private lazy val page: File = write("press.html",
    """<!doctype html><html><head><meta charset="utf-8"><style>html{overflow:hidden}
      |html,body{margin:0;background:#ffffff}#line{margin:0;padding-top:100px;font:40px monospace;white-space:pre}
      |</style></head><body><p id="line"></p><script>
      |var line = document.getElementById('line');
      |line.textContent = ' '.repeat(30);
      |function tell(m) { parent.postMessage(m, '*'); }
      |addEventListener('click', function () {
      |  var r = document.createRange(); r.selectNodeContents(line);
      |  var s = getSelection(); s.removeAllRanges(); s.addRange(r);
      |  tell('selected ' + String(s).length + ' focus ' + document.hasFocus());
      |});
      |addEventListener('focus', function () { tell('win focus'); });
      |addEventListener('blur', function () { tell('win blur'); });
      |tell('height 400');
      |addEventListener('load', function () { tell('ready'); });
      |</script></body></html>""".stripMargin)

  private def logged(log: File, words: String, seconds: Double): Boolean = {
    val until = System.nanoTime() + (seconds * 1e9).toLong
    def has: Boolean = log.isFile && new String(java.nio.file.Files.readAllBytes(log.toPath), "UTF-8").contains(words)
    while (!has && System.nanoTime() < until) Thread.sleep(100L)
    has
  }

  // xdotool on display `display` alone: an environment of its own, so nothing reaches another display
  private def xdotool(display: String, args: String*): String = {
    val pb = new ProcessBuilder((Seq("timeout", "10", "xdotool") ++ args)*)
    val env = pb.environment()
    env.clear()
    env.put("PATH", "/usr/bin:/bin")
    env.put("DISPLAY", display)
    pb.redirectErrorStream(true)
    val p = pb.start()
    val out = scala.io.Source.fromInputStream(p.getInputStream, "UTF-8").mkString
    p.waitFor(20L, java.util.concurrent.TimeUnit.SECONDS)
    out.trim
  }

  private lazy val hasXdotool: Boolean = new File("/usr/bin/xdotool").canExecute

  // the selection's colour, inside the line
  private def pixel(png: File): (Int, Int, Int) = {
    val (px, w, _) = QtOnDisplay.decode(png)
    val c = px(245 * w + 200)
    ((c >> 16) & 0xff, (c >> 8) & 0xff, c & 0xff)
  }

  private val active = (51, 103, 209)

  for (round <- 1 to 3; renderer <- QtOnDisplay.renderers) {
    s"A sandboxed WebView under the $renderer renderer, pressed by X input (round $round)" should {
      "draw its selection active after the first press, inactive after a press away, and active again after a press back" in {
        assume(hasXdotool, "xdotool is needed to press as X input")
        // (the JVM's web library is built with Qt 6.4, the oldest supported, which cannot reach a page's frame from raster:
        // there the first press is still a race, everyui_qt_web's PressScript)
        if (renderer == "raster" && !SpecApps.native) pending
        val dir = new File(root, s"$round/$renderer")
        val shot = (name: String) => new File(dir, name + ".png")
        val done = (n: Int) => new File(dir, "done" + n)
        (1 to 3).foreach(n => done(n).delete())
        var display = ""
        // (each press asked of the walk's log, made by xdotool, and said done by a file the walk awaits)
        val walk = List("until:webgrow heard ready:60", "until:webgrow height 400:10", "activate", "wait:1",
          "log:press1", "await:" + done(1).getPath + ":30", "until:webgrow heard selected:10", "wait:1",
          "screen:" + shot("active"), "log:press2", "await:" + done(2).getPath + ":30", "wait:1",
          "screen:" + shot("away"), "log:press3", "await:" + done(3).getPath + ":30",
          "until:webgrow heard selected:10", "wait:1", "screen:" + shot("back"), "quit").mkString(";")
        val ran = QtOnDisplay.run(SpecApps.example, Seq("--demo=webgrow", "--size=900x640", "--src=" + page.toURI.toString,
          "--ground=20a0a0", "--sandboxed=1"), walk, "1", dir, renderer = renderer,
          env = d => { display = d; QtWebFileSpec.silent }, wm = true, alongside = log => {
            val window = () => xdotool(display, "search", "--onlyvisible", "--name", "EveryUI").linesIterator.toList
              .lastOption.getOrElse("")
            List((1, 450, 450), (2, 450, 60), (3, 450, 450)).foreach { case (n, x, y) =>
              if (logged(log, "[walk] log:press" + n, 60)) {
                xdotool(display, "mousemove", "--window", window(), x.toString, y.toString, "click", "1")
                done(n).createNewFile()
              }
            }
          })
        withClue(ran.lines.filter(l => l.contains("heard") || l.contains("press")).mkString("\n")) {
          ran.code shouldBe 0
          val (a, w, b) = (pixel(shot("active")), pixel(shot("away")), pixel(shot("back")))
          withClue(s"active $a away $w back $b: ") {
            a shouldBe active
            w should not be active
            b shouldBe active
          }
        }
      }
    }
  }
}

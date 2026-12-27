package everyui.qt

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.File

/** Which WebView's page has the keyboard (`WebView.focusedPage`) on Qt, under each renderer, on an X display of the
  * spec's own: a press in a page, a press on the plain box outside it, a press in another page, another app's window put
  * in front and taken away again, and the view hidden while its page is focused. The example's `--demo=webgrow`
  * (WebGrowDemo, its second page over its band), which logs `webgrow keyboard <first|second|none>` as it changes; each
  * step's is the last of them once they have stopped (QtWalk's `settle`), as the focus going from one page to another may
  * be none for a moment between. */
class QtWebFocusedSpec extends AnyWordSpec with Matchers {
  QtLayerSpec.started

  private val root = SpecTarget("everyui-qt-web-focused-spec").getAbsoluteFile

  private lazy val page: File = {
    root.mkdirs()
    val f = new File(root, "page.html")
    java.nio.file.Files.write(f.toPath,
      """<!doctype html><html><head><meta charset="utf-8"><style>html{overflow:hidden}html,body{margin:0;background:#ffffff}
        |p{margin:20px;font:20px sans-serif}</style></head><body><p>Words in the page</p><script>
        |function tell(m) { parent.postMessage(m, '*'); }
        |tell('height 400');
        |addEventListener('load', function () { tell('ready'); });
        |</script></body></html>""".stripMargin.getBytes("UTF-8"))
    f
  }

  // each step, what does it, and the page that has the keyboard after it: the view stands at 20, 120 and the second at
  // 300, 20, 200 by 80, over the band
  private val steps: List[(String, String, String)] = List(
    ("pressed", "wclick:450:300", "first"),
    ("outside", "wclick:700:60", "none"),
    ("again", "wclick:450:300", "first"),
    ("other", "wclick:400:60", "second"),
    ("returned", "wclick:450:300", "first"),
    ("away", "away", "none"),
    ("back", "back", "first"),
    ("hidden", "key:F10", "none"))

  for (renderer <- QtOnDisplay.renderers; sandboxed <- List(false, true)) {
    s"A ${if (sandboxed) "sandboxed " else ""}WebView under the $renderer renderer" should {
      "say its page has the keyboard while it has, and no longer" in {
        val walk = ("until:webgrow heard ready:60" :: "until:webgrow second heard ready:60" :: "activate" :: "wait:1" ::
          steps.flatMap((name, step, _) => List("log:" + name, step, "settle:webgrow keyboard :0.5"))) ++
          List("log:end", "quit")
        val address = page.toURI.toString
        val ran = QtOnDisplay.run(SpecApps.example, Seq("--demo=webgrow", "--size=900x640", "--src=" + address,
          "--second=" + address, "--glow=1") ++ (if (sandboxed) Seq("--sandboxed=1") else Nil), walk.mkString(";"), "1",
          new File(root, renderer + (if (sandboxed) "/sandboxed" else "/plain")), renderer = renderer,
          env = _ => QtWebFileSpec.silent)
        withClue(ran.lines.takeRight(60).mkString("\n")) {
          ran.code shouldBe 0
          ran.lines.filter(_.contains("ran out")) shouldBe Nil
          val said = steps.map { (name, _, _) =>
            name -> ran.after("[walk] log:" + name).drop(1).takeWhile(!_.contains("[walk] log:"))
              .filter(l => l.contains("webgrow keyboard ") && !l.contains("[walk]"))
              .map(_.split("webgrow keyboard ", 2).last.trim).lastOption.getOrElse("nothing said")
          }
          said shouldBe steps.map((name, _, who) => name -> who)
        }
      }
    }
  }
}

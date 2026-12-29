package everyui.qt

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.File

/** Which WebView's page has the keyboard (`WebView.focusedPage`) on Qt, under each renderer, on an X display of the
  * spec's own: a press in a page, a press on the plain box outside it, a press in another page, another app's window put
  * in front and taken away again, and the view hidden while its page is focused. The example's `--demo=webgrow`
  * (WebGrowDemo, its second page over its band), which logs `webgrow keyboard <first|second|none>` as it changes; each
  * step's is the last of them once they have stopped (QtWalk's `settle`), as the focus going from one page to another may
  * be none for a moment between. And the page given the keyboard by the app (`WebView.focusPage`), never pressed: the
  * keys typed after it heard by the page (a sandboxed one's frame, not the document it is in), and by none of the
  * app's. */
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
        |addEventListener('keydown', function (e) { tell('key ' + e.key); });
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

  private def run(renderer: String, sandboxed: Boolean, name: String, args: Seq[String],
                  walk: List[String]): QtOnDisplay.Ran = {
    val address = page.toURI.toString
    QtOnDisplay.run(SpecApps.example, Seq("--demo=webgrow", "--size=900x640", "--src=" + address, "--second=" + address,
      "--glow=1") ++ args ++ (if (sandboxed) Seq("--sandboxed=1") else Nil), walk.mkString(";"), "1",
      new File(root, renderer + (if (sandboxed) "/sandboxed" else "/plain") + name), renderer = renderer,
      env = _ => QtWebFileSpec.silent)
  }

  // the demo's own lines from the walk's mark `from` to its next, without their "webgrow "
  private def between(ran: QtOnDisplay.Ran, from: String): List[String] =
    ran.after("[walk] log:" + from).drop(1).takeWhile(!_.contains("[walk] log:"))
      .filter(l => l.contains("webgrow ") && !l.contains("[walk]")).map(_.split("webgrow ", 2).last.trim).toList

  private val up: List[String] = List("until:webgrow heard ready:60", "until:webgrow second heard ready:60", "activate",
    "wait:1")

  for (renderer <- QtOnDisplay.renderers; sandboxed <- List(false, true)) {
    s"A ${if (sandboxed) "sandboxed " else ""}WebView under the $renderer renderer" should {
      "say its page has the keyboard while it has, and no longer" in {
        val walk = (up ++
          steps.flatMap((name, step, _) => List("log:" + name, step, "settle:webgrow keyboard :0.5"))) ++
          List("log:end", "quit")
        val ran = run(renderer, sandboxed, "", Nil, walk)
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
      "have the keyboard as the app gives it to its page, which hears what is typed" in {
        val ran = run(renderer, sandboxed, "-given", Seq("--field=1"), up ++ List(
          "log:given", "key:F2", "settle:webgrow keyboard :0.5", "keyin:a:0", "until:webgrow heard key a:10",
          "log:field", "wclick:140:46", "settle:webgrow keyboard :0.5", "keyin:b:0", "until:webgrow field b:10",
          "log:taken", "key:F2", "settle:webgrow keyboard :0.5", "keyin:c:0", "until:webgrow heard key c:10",
          "log:twice", "key:F2", "until:webgrow asked first:10", "keyin:d:0", "until:webgrow heard key d:10",
          "log:other", "key:F12", "settle:webgrow keyboard :0.5", "keyin:e:0", "until:webgrow second heard key e:10",
          "log:outside", "wclick:700:60", "settle:webgrow keyboard :0.5",
          // (asked of a view out of sight: given as it is shown again)
          "log:hidden", "key:F10", "key:F2", "wait:0.5",
          "log:shown", "key:F11", "settle:webgrow keyboard :0.5", "keyin:f:0", "until:webgrow heard key f:10",
          // (and not, the field pressed meanwhile)
          "log:away", "key:F10", "settle:webgrow keyboard :0.5", "key:F2", "wclick:140:46", "keyin:g:0",
          "until:webgrow field bg:10",
          "log:dropped", "key:F11", "until:webgrow shown again:10", "keyin:h:0", "until:webgrow field bgh:10",
          "log:end", "quit"))
        withClue(ran.lines.takeRight(80).mkString("\n")) {
          ran.code shouldBe 0
          ran.lines.filter(_.contains("ran out")) shouldBe Nil
          def keyboard(from: String): Option[String] =
            between(ran, from).filter(_.startsWith("keyboard ")).lastOption.map(_.stripPrefix("keyboard "))
          keyboard("given") shouldBe Some("first")
          keyboard("field") shouldBe Some("none")
          keyboard("taken") shouldBe Some("first")
          keyboard("twice") shouldBe None
          keyboard("other") shouldBe Some("second")
          keyboard("outside") shouldBe Some("none")
          keyboard("hidden") shouldBe None
          keyboard("shown") shouldBe Some("first")
          keyboard("away") shouldBe Some("none")
          keyboard("dropped") shouldBe None
          // nothing typed into the field but what was typed as it had the keyboard
          ran.lines.filter(l => l.contains("webgrow field ") && !l.contains("[walk]"))
            .map(_.split("webgrow field ", 2).last.trim) shouldBe List("b", "bg", "bgh")
        }
      }
      "be given to a page asked for before it has loaded, once it has" in {
        val ran = run(renderer, sandboxed, "-early", Seq("--give=1"), up ++ List(
          "until:webgrow keyboard first:10", "keyin:a:0", "until:webgrow heard key a:10", "quit"))
        withClue(ran.lines.takeRight(60).mkString("\n")) {
          ran.code shouldBe 0
          ran.lines.filter(_.contains("ran out")) shouldBe Nil
          ran.lines.exists(_.contains("webgrow asked first true")) shouldBe true
        }
      }
    }
  }
}

package everyui.qt

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.File

/** A web embed beside a picture drawn through a layer shows its own page, and the layer its own picture, straight after
  * the window's boxes are restacked and after the embed's box is put away and shown again, as a tab is, where Voidcraft's
  * desktop (0.1.83, the quick renderer, Qt 6.12.1, KDE, 2026-12-07) showed a Monaco tab's code blurred and squeezed into
  * the oval of its theme's glow (a box blurred and cut round, drawn through its layer and an effect) where the editor
  * stood, until the pointer moved over it and Chromium drew a fresh frame. In the example's `--demo=webgrow --glow=1`
  * (WebGrowDemo): a blue page 400 px tall in a view at 20, 120 (860 by 400), over part of a yellow glow at 500, 60 (380
  * by 560, rounded into an oval, blurred by 6), the glow showing below the view. F9 restacks the window's boxes (the glow
  * and the scroll the view is in each moved), F10 puts the view's box away and F11 shows it again. Each check is of
  * what the screen shows, within two seconds of waiting and with no input that would make the page draw again: the
  * page's blue in the view, where it stands over the glow and where it does not, and the glow's yellow below it. Under
  * each renderer; raster draws no layer, and is the reference. */
class QtEmbedLayerSpec extends AnyWordSpec with Matchers {
  QtLayerSpec.started

  private val root = SpecTarget("everyui-qt-embed-layer-spec").getAbsoluteFile

  private val blue = "3070e0"
  private val glow = "e0c020"

  private lazy val page: File = {
    root.mkdirs()
    val f = new File(root, "blue.html")
    java.nio.file.Files.write(f.toPath,
      s"""<!doctype html><html><head><meta charset="utf-8"><style>html{overflow:hidden}
         |html,body{margin:0;height:400px;background:#$blue}</style></head><body><script>
         |parent.postMessage('height 400', '*');
         |addEventListener('load', function () { parent.postMessage('ready', '*'); });
         |</script></body></html>""".stripMargin.getBytes("UTF-8"))
    f
  }

  // the page over the glow, the page clear of it, and the glow below the view (inside its oval, clear of its blurred edge)
  private def looks(seconds: Int): List[String] =
    List(s"shows:690:300:$blue:24:$seconds", s"shows:200:300:$blue:24:$seconds", s"shows:690:575:$glow:24:$seconds")

  for (renderer <- QtOnDisplay.renderers) {
    s"A web embed over a blurred glow under the $renderer renderer" should {
      "show its page, and the glow its own picture, straight after a restack and after being put away and shown" in {
        val dir = new File(root, renderer)
        val walk = (List("until:webgrow heard ready:60", "until:webgrow height 400:10") ++ looks(30) ++
          List("log:restacking", "key:F9", "until:webgrow restacked:5") ++ looks(2) ++
          List("log:restacking back", "key:F9", "until:webgrow restacked:5") ++ looks(2) ++
          List("log:hiding", "key:F10", "until:webgrow hidden:5", "wait:1", s"shows:690:300:$glow:24:5", "log:showing",
            "key:F11", "until:webgrow shown again:5") ++ looks(2) ++
          List("screen:" + new File(dir, "after.png"), "quit")).mkString(";")
        val ran = QtOnDisplay.run(SpecApps.example, Seq("--demo=webgrow", "--size=900x640", "--src=" + page.toURI.toString,
          "--glow=1", "--ground=808080"), walk, "1", dir, renderer = renderer, env = _ => QtWebFileSpec.silent)
        withClue(ran.lines.takeRight(40).mkString("\n")) {
          ran.code shouldBe 0
          ran.lines.filter(_.contains("ran out")) shouldBe Nil
          val said = ran.lines.filterNot(_.contains("[walk]"))
          said.count(_.contains("webgrow restacked")) shouldBe 2
          said.exists(_.contains("webgrow shown again")) shouldBe true
        }
      }
    }
  }
}

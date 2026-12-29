package everyui.qt

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.File

/** A web guest under the quick renderer draws its own page's picture or its ground, never a texture of anything else's.
  * Qt WebEngine lets a page's texture go while its node still draws with its name (as the window is covered on Wayland,
  * hidden or minimised), and the next texture made is given that name: Voidcraft's email page showed a date of the
  * header above it, blown up to fill its box (2026-12-26). In the example's `--demo=webgrow` (WebGrowDemo), a blue page
  * 400 px tall in a view at 20, 120: F6 lets the page's texture go and gives its name to a magenta one, the page asked
  * for nothing; the box shows its ground (what is behind it where it is clear, else the theme's background), and goes on
  * showing it. F7 lets the page be asked for a frame, and the page is back with no input to
  * it. F5 loses it the same way but as Qt does when the window is given no frame for a tenth of a second, the page's
  * picture copied first: the page never stops being drawn, though it is asked for nothing (Voidcraft's pages flickered to
  * their ground each time the compositor was late, 2026-12-27). F4 takes the view out of the window and puts it back, as an
  * app does a workspace's tabs: the page's last picture is drawn at once, where the box was empty until the page drew
  * again (Voidcraft, 2026-12-29). A guest that has lost nothing says nothing of its picture. */
class QtWebPictureSpec extends AnyWordSpec with Matchers {
  QtLayerSpec.started

  private val root = SpecTarget("everyui-qt-web-picture-spec").getAbsoluteFile
  private val blue = "3070e0"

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

  private val up = List("until:webgrow heard ready:60", "until:webgrow height 400:10", s"shows:450:300:$blue:24:30")
  private val said = "a web guest"

  private def run(name: String, args: Seq[String], steps: List[String]): List[String] = {
    val dir = new File(root, name)
    val ran = QtOnDisplay.run(SpecApps.example, Seq("--demo=webgrow", "--size=900x640", "--src=" + page.toURI.toString) ++ args,
      (up ++ steps ++ List("screen:" + new File(dir, "after.png"), "quit")).mkString(";"), "1", dir, renderer = "quick",
      env = _ => QtWebFileSpec.silent)
    withClue(ran.lines.takeRight(40).mkString("\n")) {
      ran.code shouldBe 0
      ran.lines.filter(_.contains("ran out")) shouldBe Nil
    }
    ran.lines
  }

  // the picture lost, its ground in its place while the page is asked for nothing, and the page back. (No restack
  // meanwhile: where Chromium draws in software, as on a private display, each update takes the page's picture anew)
  private def lost(name: String, args: Seq[String], ground: String): Unit = {
    val lines = run(name, args ++ Seq("--glow=1", "--ground=808080"), List("key:F6", "until:webgrow lost 1:5",
      s"shows:200:300:$ground:8:20", "wait:1", s"shows:200:300:$ground:8:5",
      "key:F7", "until:webgrow mending:5", s"shows:200:300:$blue:24:20"))
    withClue(lines.takeRight(40).mkString("\n")) {
      lines.count(l => l.contains(said) && l.contains("was let go while it was shown")) shouldBe 1
      lines.exists(_.contains("none came of five")) shouldBe false
    }
  }

  "A web guest whose picture was let go, under the quick renderer" should {
    "show what is behind it where it is clear, then its page again" in lost("clear", Seq("--clear=1"), "808080")
    "show the theme's background where it is not clear, then its page again" in lost("ground", Seq("--theme=dark"), "121212")
  }
  "A web guest whose window was given no frame" should {
    "go on showing its page, a copy of its picture, each time" in {
      val drop = List("key:F5", "until:webgrow dropped 1:5", "wait:0.3", s"shows:200:300:$blue:8:1")
      val lines = run("copied", Seq("--glow=1", "--theme=dark"), drop ++ drop ++ drop ++
        List("key:F7", "until:webgrow mending:5", "key:F10",
        "until:webgrow hidden:5", "key:F11", "until:webgrow shown again:5", s"shows:200:300:$blue:24:5", "wait:1"))
      withClue(lines.takeRight(40).mkString("\n")) {
        lines.count(l => l.contains(said) && l.contains("a copy of it is drawn (1 so far)")) shouldBe 1
        // (a blue page's copy is not black, and the log says so, and how long it stood once the page has drawn again)
        lines.exists(l => l.contains("(1 so far)") && l.contains(" 0% of the copy is black (0 nearly all black so far)")) shouldBe true
        lines.exists(l => l.contains("has drawn again: copy 1 of its picture stood ")) shouldBe true
        lines.exists(l => l.contains(said) && l.contains("its ground stands in")) shouldBe false
      }
    }
  }
  // (on Wayland, where Chromium draws on the graphics card and lets its texture go as its view leaves the window; in
  // software, as on a private X display, it keeps the picture itself, and nothing has to stand in)
  "A web guest taken out of its window and put back" should {
    "be drawn at once, with the picture it left with, until its page draws again" in {
      assume(new File("/dev/dri").exists(), "Chromium draws on no graphics card here")
      val dir = new File(root, "back")
      val away = List("key:F4", "until:webgrow back:5", "wait:0.3")
      // (out and in again in one turn, too soon for the page to have drawn: what is drawn is the picture held)
      val again = List("key:F3", "until:webgrow again:5", "wait:0.3")
      val ran = QtOnDisplay.run(SpecApps.example, Seq("--demo=webgrow", "--size=900x640", "--src=" + page.toURI.toString),
        (up.take(2) ++ List("wait:0.5") ++ away ++ again ++ away ++ again ++ List("quit")).mkString(";"), "1", dir, renderer = "quick",
        env = _ => QtWebFileSpec.silent, wayland = true)
      withClue(ran.lines.takeRight(40).mkString("\n")) {
        ran.code shouldBe 0
        ran.lines.filter(_.contains("ran out")) shouldBe Nil
        // (a page that drew before its box was wanted needs no picture held; one with neither would be said)
        ran.lines.exists(l => l.contains(said) && l.contains("the picture it left with is drawn")) shouldBe true
        ran.lines.filter(_.contains("with no picture")) shouldBe Nil
        ran.lines.exists(_.contains("none came of five")) shouldBe false
      }
    }
  }
  "A web guest that has lost nothing" should {
    "be asked for no frame, through a restack and being put away and shown" in {
      val lines = run("fine", Seq("--glow=1"), List("key:F9", "until:webgrow restacked:5", s"shows:200:300:$blue:24:5",
        "key:F10", "until:webgrow hidden:5", "key:F11", "until:webgrow shown again:5", s"shows:200:300:$blue:24:5", "wait:1"))
      lines.filter(_.contains(said)) shouldBe Nil
    }
  }
}

package everyui.qt

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.File

/** A WebView whose height follows its page's, inside a ScrollContainer and mostly below the fold, as Voidcraft's email
  * thread shows each message (the example's `--demo=webgrow`, WebGrowDemo): once the page says its height and the view
  * grows to it, the part of the view on the screen shows the page within a few seconds, with no input, under each
  * renderer; and so does a view first shown at a height its page did not load at, as a tab restored after a restart is
  * (`--late`). Before, the grown view stayed the ground colour but for a line at the bottom of what showed, until a
  * wheel's turn. Read from what the screen shows (`shows`), on an X display of the spec's own, the app's environment
  * built from nothing. */
class QtWebGrowSpec extends AnyWordSpec with Matchers {
  QtLayerSpec.started

  private val root = new File("target/everyui-qt-webgrow-spec").getAbsoluteFile

  // bands 200 px tall down 6000 px (taller than the screen), red, blue, green over again; the page says its height as it is laid out and each
  // time it changes, as Voidcraft's message pages do (its `fitScript`: nothing said until it has one)
  private val bands = List("c02050", "2050c0", "20c050")
  private lazy val page: File = {
    root.mkdirs()
    val f = new File(root, "grow.html")
    val divs = (0 until 30).map(i => s"""<div style="height:200px;background:#${bands(i % 3)}"></div>""").mkString
    // (`?steps=<ms>`: the bands put in a few at a time, that many milliseconds apart, as a message's pictures come)
    java.nio.file.Files.write(f.toPath, ("<!doctype html><html><head><meta charset=\"utf-8\"><style>html{overflow-y:hidden}" +
      "html,body{margin:0;background:#ffffff}</style></head><body>" + divs + "<script>(function () { var last = 0; " +
      "function post() { var b = document.body; var h = Math.ceil(Math.max(b.scrollHeight, b.getBoundingClientRect().bottom)); " +
      "if (Math.abs(h - last) < 2) return; last = h; parent.postMessage('height ' + h, '*'); } " +
      "var m = /steps=([0-9]+)/.exec(location.search); if (m) { var all = Array.prototype.slice.call(document.body.children, 0, 30); " +
      "all.forEach(function (d, i) { if (i >= 2) d.style.display = 'none'; }); var n = 2; " +
      "var t = setInterval(function () { for (var k = 0; k < 4 && n < 30; k++, n++) all[n].style.display = ''; if (n >= 30) clearInterval(t); }, +m[1]); } " +
      "post(); new ResizeObserver(post).observe(document.body); window.addEventListener('load', post); })();" +
      "</script></body></html>").getBytes("UTF-8"))
    f
  }

  // the window's points looked at (900 by 640, the view from 120 down, 20 in): y 200, 400 and 600, at page 80, 280 and
  // 480, red, blue and green, and 630 at its foot
  private val looks = List((200, bands(0)), (400, bands(1)), (600, bands(2)), (630, bands(2)))

  private def run(renderer: String, name: String, args: Seq[String], scale: String = "1",
                  wayland: Boolean = false, query: String = ""): QtOnDisplay.Ran = {
    val dir = new File(root, renderer + "/" + name)
    val walk = (List("until:webgrow height:60") ++ (if (args.exists(_.startsWith("--late"))) List("until:webgrow shown:60") else Nil) ++
      looks.map { case (y, c) => s"shows:450:$y:$c:24:6" } ++ List("screen:" + new File(dir, "grown.png"), "quit"))
      .mkString(";")
    QtOnDisplay.run(SpecApps.example, Seq("--demo=webgrow", "--size=900x640", "--src=" + page.toURI.toString + query) ++ args,
      walk, scale, dir, renderer = renderer, env = _ => QtWebFileSpec.silent, scratch = !wayland, wayland = wayland)
  }

  private def drawn(ran: QtOnDisplay.Ran): Unit = withClue(ran.lines.takeRight(40).mkString("\n")) {
    ran.code shouldBe 0
    ran.lines.exists(_.contains("until ran out")) shouldBe false
    ran.lines.exists(_.contains("webgrow height 6000")) shouldBe true
    ran.lines.filter(_.contains("shows ran out")) shouldBe Nil
    looks.foreach { case (y, c) => ran.lines.exists(_.contains(s"[walk] shows:450:$y:$c")) shouldBe true }
  }

  // as Voidcraft's thread holds each message: in a block with rounded corners that cuts it (here at its very edges, so
  // raster draws the block offscreen, through its effect), its page clear and sandboxed
  private val block = Seq("--rounded=1", "--pad=0", "--clear=1", "--sandboxed=1")

  for (renderer <- QtOnDisplay.renderers) {
    s"A WebView growing to its page's height in a scroll, drawn by $renderer" should {
      "show the page in what of it is on the screen, with no input" in {
        drawn(run(renderer, "grow", Nil))
      }
      "show it so in a rounded block that cuts it, clear and sandboxed" in {
        drawn(run(renderer, "block", block))
      }
      "show it so in a block fading in" in {
        drawn(run(renderer, "fading", Seq("--rounded=1", "--fade=1", "--clear=1", "--sandboxed=1")))
      }
      "show it where it is first shown at a height its page did not load at" in {
        drawn(run(renderer, "late", block ++ Seq("--late=2")))
      }
    }
  }
}

package everyui.qt

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.File

/** What a web guest's page does not use of the wheel goes on to the scrolls it is in, under each renderer (Voidcraft: in
  * an email thread, each message a WebView sized to its page's height in a ScrollContainer, the wheel over a message did
  * not scroll the thread under the quick renderer, where Qt WebEngine's item keeps every turn). The example's
  * `--demo=webgrow` (WebGrowDemo) as a program on an X display of the spec's own, its walk handing the wheel to the
  * window as the system does: a view grown to its page's 6000 pixels, plain and as the thread holds it (a rounded
  * block, clear and sandboxed), scrolls the thread by a notch down, a touchpad's pixels and a notch back; and a view
  * 300 high whose page is 600 tall, plain and sandboxed, scrolls its page first, by notches and by a touchpad's pixels,
  * and the thread only once its page is at its end, the way back its page first again. */
class QtWebChainSpec extends AnyWordSpec with Matchers {
  QtLayerSpec.started

  private val root = new File("target/everyui-qt-webchain-spec").getAbsoluteFile
  private val notch = 120.0

  private def write(name: String, body: String): File = {
    root.mkdirs()
    val f = new File(root, name)
    java.nio.file.Files.write(f.toPath, body.getBytes("UTF-8"))
    f
  }

  // bands 200 px tall down 6000 px, the page saying its height to the app as it is laid out (as Voidcraft's `fitScript`)
  private lazy val grown: File = write("grown.html", "<!doctype html><html><head><meta charset=\"utf-8\"><style>" +
    "html{overflow-y:hidden}html,body{margin:0;background:#ffffff}</style></head><body>" +
    (0 until 30).map(i => s"""<div style="height:200px;background:#${if (i % 2 == 0) "c02050" else "2050c0"}"></div>""").mkString +
    "<script>(function () { var last = 0; function post() { var h = Math.ceil(document.body.scrollHeight); " +
    "if (Math.abs(h - last) < 2) return; last = h; parent.postMessage('height ' + h, '*'); } " +
    "post(); new ResizeObserver(post).observe(document.body); window.addEventListener('load', post); })();" +
    "</script></body></html>")

  // a page 600 tall that scrolls in its view of 300, saying where it has scrolled to, and that it is ready
  private lazy val tall: File = write("tall.html", "<!doctype html><html><head><meta charset=\"utf-8\"><style>" +
    "html,body{margin:0;background:#ffffff}</style></head><body>" +
    (0 until 3).map(i => s"""<div style="height:200px;background:#${if (i % 2 == 0) "c02050" else "2050c0"}"></div>""").mkString +
    "<script>(function () { var said = -1; function post() { var y = Math.round(window.scrollY); " +
    "if (y === said) return; said = y; parent.postMessage('scroll ' + y, '*'); } " +
    "window.addEventListener('scroll', post); window.addEventListener('load', function () { post(); " +
    "parent.postMessage('ready', '*'); }); })();</script></body></html>")

  private def run(renderer: String, name: String, page: File, args: Seq[String], walk: List[String]): QtOnDisplay.Ran = {
    val dir = new File(root, renderer + "/" + name)
    QtOnDisplay.run(SpecApps.example, Seq("--demo=webgrow", "--size=900x640", "--watch=1", "--src=" + page.toURI.toString) ++ args,
      (walk :+ "log:end" :+ "quit").mkString(";"), "1", dir, renderer = renderer, env = _ => QtWebFileSpec.silent)
  }

  // the last of `what` ("scroll", the thread; "heard scroll", the page) said before the walk's `log:<step>`
  private def at(ran: QtOnDisplay.Ran, step: String, what: String): Double = {
    val mark = "webgrow " + what + " "
    ran.before("[walk] log:" + step).filter(_.contains(mark)).lastOption
      .map(l => l.substring(l.indexOf(mark) + mark.length).trim.takeWhile(c => c.isDigit || c == '-' || c == '.').toDouble)
      .getOrElse(0.0)
  }

  private def clue(ran: QtOnDisplay.Ran): String =
    ran.lines.filter(l => l.contains("[walk]") || l.contains("webgrow")).takeRight(60).mkString("\n")

  // the view from 120 down, 20 in, 860 wide: the wheel at 450, 400 over it
  private val overGrown: List[String] = List("until:webgrow height 6000:60", "activate", "wait:1", "hover:450:400", "wait:0.3",
    "log:notch", "notchat:450:400:1:0:0", "wait:1",
    "log:pan", "pan:450:400:0:40", "wait:1",
    "log:back", "notchat:450:400:-1:0:0", "wait:1")

  // the view 300 high from 120 down: the wheel at 450, 250 over it, and over it still as the thread moves by a notch
  private val overTall: List[String] = List("until:webgrow heard ready:60", "activate", "wait:1", "hover:450:250", "wait:0.3",
    "log:n1", "notchat:450:250:1:0:0", "wait:1",
    "log:n2", "notchat:450:250:1:0:0", "wait:1",
    "log:n3", "notchat:450:250:1:0:0", "wait:1",
    "log:n4", "notchat:450:250:1:0:0", "wait:1",
    "log:up", "notchat:450:250:-1:0:0", "wait:1",
    "log:p1", "pan:450:250:0:60", "wait:1",
    "log:p2", "pan:450:250:0:60", "wait:1",
    "log:p3", "pan:450:250:0:60", "wait:1")

  private def grows(ran: QtOnDisplay.Ran): Unit = withClue(clue(ran)) {
    ran.code shouldBe 0
    ran.lines.exists(_.contains("until ran out")) shouldBe false
    def thread(step: String): Double = at(ran, step, "scroll")
    thread("notch") shouldBe 0.0
    thread("pan") shouldBe notch +- 2.0
    thread("back") shouldBe notch + 40.0 +- 2.0
    thread("end") shouldBe 40.0 +- 2.0
  }

  private def chains(ran: QtOnDisplay.Ran): Unit = withClue(clue(ran)) {
    ran.code shouldBe 0
    ran.lines.exists(_.contains("until ran out")) shouldBe false
    def thread(step: String): Double = at(ran, step, "scroll")
    def page(step: String): Double = at(ran, step, "heard scroll")
    // (each step's state is what was said by the next step's start)
    page("n2") shouldBe notch +- 2.0
    thread("n2") shouldBe 0.0
    page("n3") shouldBe 2 * notch +- 2.0
    // the third notch takes the page to its end, 300, the thread left
    page("n4") shouldBe 300.0 +- 2.0
    thread("n4") shouldBe 0.0
    // the fourth, the page at its end, scrolls the thread
    page("up") shouldBe 300.0 +- 2.0
    thread("up") shouldBe notch +- 2.0
    // back up: the page first
    page("p1") shouldBe 300.0 - notch +- 2.0
    thread("p1") shouldBe notch +- 2.0
    // a touchpad's pixels: the page to its end, then the thread
    page("p2") shouldBe 300.0 - notch + 60.0 +- 2.0
    page("p3") shouldBe 300.0 +- 2.0
    thread("p3") shouldBe notch +- 2.0
    page("end") shouldBe 300.0 +- 2.0
    thread("end") shouldBe notch + 60.0 +- 2.0
  }

  private val block = Seq("--rounded=1", "--pad=0", "--clear=1", "--sandboxed=1")

  for (renderer <- QtOnDisplay.renderers) {
    s"The wheel over a web guest drawn by $renderer" should {
      "scroll the thread over a view grown to its page" in {
        grows(run(renderer, "grown", grown, Nil, overGrown))
      }
      "scroll the thread over a view grown to its page in a rounded block, clear and sandboxed" in {
        grows(run(renderer, "grown-block", grown, block, overGrown))
      }
      "scroll a page that can scroll first, and the thread at its end" in {
        chains(run(renderer, "tall", tall, Seq("--start=300", "--below=1000"), overTall))
      }
      "scroll a sandboxed page that can scroll first, and the thread at its end" in {
        chains(run(renderer, "tall-sandboxed", tall, Seq("--start=300", "--below=1000", "--sandboxed=1"), overTall))
      }
    }
  }
}

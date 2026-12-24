package everyui.qt

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.File

/** A mouse wheel's notch over a web guest moves it as far as the same page moves in Chrome on the same machine at the
  * same scale, and a touchpad's turn by its pixels exactly. Chrome on Linux gives a page a notch as a tick
  * (`wheelDeltaY` 120) and 120 pixels (`deltaY`), at any scale (`chromeNotch`); Qt WebEngine made a notch a tick and 60
  * pixels (its lines a notch times 20), so a page Chromium scrolls itself went half as far (a plain page: 60 where
  * Chrome went 120), where xterm.js's scrollback and Monaco, which count ticks, went as far as in Chrome. Each is held to
  * the same page in a headless Chrome of the spec's own (ChromePage) given Chrome's notch: a plain page (the example's
  * `--demo=webpage`), xterm.js's scrollback and its mouse reports (the terminal demo's `--check=wheel`, the same files:
  * `EVERYUI_QT_TERMINAL_SITE`), and Monaco (the gallery's `--check=input`; `EVERYUI_QT_MONACO_SITE`). The guest's notch
  * is handed to the window as the platform hands it (`notchat`): its angle alone, as X11 gives it, and with the
  * compositor's 15 pixels beside it, as Wayland gives it, on an X display of the spec's own at 1 and 1.75
  * (QtOnDisplay) and on a headless KWin at 1.75 (`wayland`), under each renderer. */
class QtGuestWheelSpec extends AnyWordSpec with Matchers {
  QtLayerSpec.started

  /** What a wheel's notch gives a page in Chrome on Linux: 120 pixels, a tick (`wheelDeltaY`), whatever the scale. */
  private val chromeNotch = 120.0

  private def site(name: String): String = sys.env.get(name).filter(s => s.nonEmpty && new File(s).isDirectory)
    .getOrElse(throw new IllegalStateException(name + " names no directory: the build sets it (Test / envVars)"))

  // what the terminal check writes (everyui.terminal.demo.TerminalWheelCheck)
  private val written = (1 to 300).map(i => "line " + i.toString).mkString("\r\n")
  // (everyui.terminal.TerminalOptions.monospace: the terminal's module is not on the specs' class path)
  private val monospace = "'Roboto Mono', 'SF Mono', Menlo, Consolas, 'DejaVu Sans Mono', 'Liberation Mono', " +
    "'Apple Color Emoji', 'Segoe UI Emoji', 'Noto Color Emoji', monospace"

  private val root = SpecTarget("everyui-qt-guest-wheel-spec").getAbsoluteFile

  private def write(name: String, text: String): File = {
    root.mkdirs()
    val f = new File(root, name)
    java.nio.file.Files.write(f.toPath, text.getBytes("UTF-8"))
    f
  }

  // the terminal's page in Chrome: xterm.js made as the terminal's bridge makes it (everyui.terminal.TerminalOptions'
  // defaults, its padding), the same three hundred lines written, at the bottom; the lines one notch up takes it back,
  // or with `mouse` the mouse's reports asked for, how many wheel reports one notch up sends
  private def chromeTerminal(scale: Double, mouse: Boolean): Int = {
    val base = new File(site("EVERYUI_QT_TERMINAL_SITE")).toURI.toString.stripSuffix("/") + "/"
    val page = write("terminal.html",
      s"""<!doctype html><html><head><meta charset="utf-8">
         |<link rel="stylesheet" href="${base}xterm.css"><link rel="stylesheet" href="${base}bridge/everyui-terminal.css">
         |<script src="${base}xterm.js"></script><script src="${base}addon-fit.js"></script></head>
         |<body style="margin:0"><div class="everyui-terminal" style="width:1280px;height:800px">
         |<div class="everyui-terminal-unscaled" id="t"></div></div><script>
         |var term = new Terminal({ fontFamily: ${ChromePage.quote(monospace)},
         |  fontSize: 13, lineHeight: 1, scrollback: 1000, cursorBlink: true, cursorStyle: 'block', allowTransparency: true });
         |var fit = new FitAddon.FitAddon();
         |term.loadAddon(fit);
         |term.open(document.getElementById('t'));
         |fit.fit();
         |window.written = false;
         |window.reports = 0;
         |term.onData(function (d) {
         |  window.reports += d.split('\\x1b[<').filter(function (r) { return /^6[45];/.test(r); }).length;
         |});
         |term.write(${ChromePage.quote(written + (if (mouse) "\u001b[?1000h\u001b[?1006h" else ""))},
         |  function () { window.written = true; });
         |</script></body></html>""".stripMargin)
    val chrome = ChromePage.open(page.toURI.toString, 1280, 800, scale,
      new File(root, "chrome-terminal-" + scale + (if (mouse) "-mouse" else "")))
    try {
      chrome.until("window.written") shouldBe true
      chrome.pause(0.5)
      chrome.wheel(640.0, 400.0, -chromeNotch)
      // (read once it has stopped moving: none at the bottom before, and no report sent)
      chrome.settled(if (mouse) "window.reports" else "term.buffer.active.baseY - term.buffer.active.viewportY", "0").toInt
    } finally chrome.close()
  }

  // Monaco's page in Chrome: an editor of the same two hundred lines filling the same box; how far one notch down
  // scrolls it
  private def chromeMonaco(scale: Double): Int = {
    val base = new File(site("EVERYUI_QT_MONACO_SITE")).toURI.toString.stripSuffix("/") + "/"
    val text = (1 to 200).map(i => "line " + i.toString).mkString("\n")
    val page = write("monaco.html",
      s"""<!doctype html><html><head><meta charset="utf-8">
         |<link rel="stylesheet" href="${base}vs/editor/editor.main.css"><script src="${base}require.js"></script></head>
         |<body style="margin:0"><div id="e" style="width:1280px;height:800px"></div><script>
         |window.editor = null;
         |require.config({ paths: { vs: ${ChromePage.quote(base + "vs")} } });
         |require(['vs/editor/editor.main'], function () {
         |  window.editor = monaco.editor.create(document.getElementById('e'), { value: ${ChromePage.quote(text)},
         |    language: 'plaintext' });
         |});
         |</script></body></html>""".stripMargin)
    val chrome = ChromePage.open(page.toURI.toString, 1280, 800, scale, new File(root, "chrome-monaco-" + scale))
    try {
      chrome.until("window.editor !== null", 60.0) shouldBe true
      chrome.pause(1.0)
      chrome.wheel(640.0, 400.0, chromeNotch)
      chrome.settled("Math.round(editor.getScrollTop())", "0").toInt
    } finally chrome.close()
  }

  private lazy val terminalIn: Map[String, Int] = List("1", "1.75").map(s => s -> chromeTerminal(s.toDouble, false)).toMap
  private lazy val reportsIn: Map[String, Int] = List("1", "1.75").map(s => s -> chromeTerminal(s.toDouble, true)).toMap
  private lazy val monacoIn: Map[String, Int] = List("1", "1.75").map(s => s -> chromeMonaco(s.toDouble)).toMap

  // a plain page, scrolled by Chromium itself (by the turn's distance, where xterm.js and Monaco count its ticks): it
  // says where it is once a scroll has settled
  private lazy val page: File = write("page.html",
    """<!doctype html><html><head><meta charset="utf-8"><style>html,body{margin:0}body{height:6000px;
      |background:linear-gradient(#fff,#88f)}</style></head><body><script>
      |var t = 0;
      |addEventListener('scroll', function () { clearTimeout(t); t = setTimeout(function () {
      |  parent.postMessage('scroll ' + Math.round(scrollY), '*'); }, 400); });
      |addEventListener('load', function () { parent.postMessage('ready', '*'); });
      |</script></body></html>""".stripMargin)

  // the page in Chrome: where a notch down takes it, then where a touchpad's 40 pixels down more take it
  private def chromePage(scale: Double): (Int, Int) = {
    val chrome = ChromePage.open(page.toURI.toString, 860, 600, scale, new File(root, "chrome-page-" + scale))
    try {
      chrome.wheel(400.0, 300.0, chromeNotch)
      val notched = chrome.settled("Math.round(scrollY)", "0").toInt
      chrome.wheel(400.0, 300.0, 40.0)
      (notched, chrome.settled("Math.round(scrollY)", notched.toString).toInt)
    } finally chrome.close()
  }

  private lazy val pageIn: Map[String, (Int, Int)] = List("1", "1.75").map(s => s -> chromePage(s.toDouble)).toMap

  // (on X11 at 1 and 1.75, and on Wayland at 1.75: a notch's pixels as each gives them)
  private val places = List(("X11", "1", false, 0.0), ("X11", "1.75", false, 0.0), ("Wayland", "1.75", true, 15.0))

  for (renderer <- QtOnDisplay.renderers; (platform, scale, wayland, pixels) <- places) {
    s"A notch and a touchpad's turn over a page under the $renderer renderer on $platform at $scale" should {
      "scroll it as far as Chrome's notch, and then by the touchpad's pixels exactly" in {
        val dir = new File(root, s"page-$renderer-$platform-$scale")
        // (a second first for the page to be drawn, which Qt WebEngine says nothing of. The page says where it is 400 ms
        // after it last moved, so that is where it stopped; each place by its own words, as `until` hears every line
        // since the walk began)
        val (atNotch, atPad) = (chromeNotch.toInt, chromeNotch.toInt + 40)
        val ran = QtOnDisplay.run(SpecApps.example, Seq("--demo=webpage", "--size=900x640", "--src=" + page.toURI),
          s"until:webpage heard ready:60;wait:1;log:notching;notchat:420:320:1:$pixels;" +
            s"until:webpage heard scroll $atNotch:10;log:padding;wheelat:420:320:40;" +
            s"until:webpage heard scroll $atPad:10;log:padded;quit",
          scale, dir, renderer = renderer, wayland = wayland)
        // (the page's own words, not the walk's steps, which name the place they wait for)
        def last(from: String, to: String): Option[Int] = ran.after("[walk] log:" + from)
          .takeWhile(!_.contains("[walk] log:" + to))
          .filter(l => l.contains("webpage heard scroll ") && !l.contains("[walk]"))
          .map(_.split("heard scroll ").last.trim.toInt).lastOption
        withClue(ran.lines.takeRight(30).mkString("\n")) {
          ran.code shouldBe 0
          ran.lines.exists(_.contains("[walk] until ran out")) shouldBe false
          val (notched, padded) = pageIn(scale)
          notched shouldBe chromeNotch.toInt
          padded shouldBe notched + 40
          last("notching", "padding") shouldBe Some(notched)
          last("padding", "padded") shouldBe Some(padded)
        }
      }
    }
    s"A notch over the terminal under the $renderer renderer on $platform at $scale" should {
      "take it back as many lines as Chrome's notch takes the same xterm.js" in {
        val dir = new File(root, s"terminal-$renderer-$platform-$scale")
        val ran = QtOnDisplay.run(SpecApps.terminalDemo, Seq("--check=wheel"),
          s"until:wheel ready:60;log:notching;notchat:640:400:-1:${-pixels};settle:wheel back:0.75;log:notched;quit",
          scale, dir, renderer = renderer, wayland = wayland)
        val backs = ran.after("[walk] log:notching").takeWhile(!_.contains("[walk] log:notched"))
          .filter(_.contains("wheel back ")).map(_.split("wheel back ").last.trim.toInt)
        withClue(ran.lines.takeRight(30).mkString("\n")) {
          ran.code shouldBe 0
          ran.lines.exists(_.matches(".*\\[walk\\] [a-z]+ ran out.*")) shouldBe false
          val want = terminalIn(scale)
          want should be > 0
          backs.lastOption shouldBe Some(want)
        }
      }
    }
    s"A notch over the terminal asked for the mouse's reports under the $renderer renderer on $platform at $scale" should {
      "send as many wheel reports as Chrome's notch has the same xterm.js send" in {
        val dir = new File(root, s"reports-$renderer-$platform-$scale")
        val ran = QtOnDisplay.run(SpecApps.terminalDemo, Seq("--check=wheel", "--mouse=1"),
          s"until:wheel ready:60;log:notching;notchat:640:400:-1:${-pixels};settle:wheel reports:0.75;log:notched;quit",
          scale, dir, renderer = renderer, wayland = wayland)
        val counts = ran.after("[walk] log:notching").takeWhile(!_.contains("[walk] log:notched"))
          .filter(_.contains("wheel reports ")).map(_.split("wheel reports ").last.trim.toInt)
        withClue(ran.lines.takeRight(30).mkString("\n")) {
          ran.code shouldBe 0
          ran.lines.exists(_.matches(".*\\[walk\\] [a-z]+ ran out.*")) shouldBe false
          val want = reportsIn(scale)
          want should be > 0
          counts.lastOption shouldBe Some(want)
        }
      }
    }
    s"A notch over Monaco under the $renderer renderer on $platform at $scale" should {
      "scroll it as far as Chrome's notch scrolls the same editor" in {
        val dir = new File(root, s"monaco-$renderer-$platform-$scale")
        val ran = QtOnDisplay.run(SpecApps.monacoGallery, Seq("--check=input", "--assets=" + QtOnDisplay.assets),
          s"until:monaco ready:120;wait:2;log:notching;notchat:640:400:1:$pixels;settle:monaco scroll:0.75;log:notched;quit",
          scale, dir, renderer = renderer, wayland = wayland)
        val tops = ran.after("[walk] log:notching").takeWhile(!_.contains("[walk] log:notched"))
          .filter(_.contains("[ui] monaco scroll ")).map(_.split("monaco scroll ").last.trim.toInt)
        withClue(ran.lines.takeRight(30).mkString("\n")) {
          ran.code shouldBe 0
          ran.lines.exists(_.matches(".*\\[walk\\] [a-z]+ ran out.*")) shouldBe false
          val want = monacoIn(scale)
          want should be > 0
          tops.lastOption shouldBe Some(want)
        }
      }
    }
  }
}

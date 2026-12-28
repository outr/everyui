package everyui.qt

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.File

/** A sandboxed WebView's page on Qt as the web has it, where Voidcraft's report of 2026-12-07 found it otherwise (its
  * email reader, in the example's `--demo=webgrow`, WebGrowDemo: a page clear and sandboxed, as the thread's messages
  * are, in a ScrollContainer under a band of plain box), under each renderer, on an X display of the spec's own:
  *
  * its frame in the theme's colour scheme, so a clear page of the same scheme shows the box behind it (it was drawn on
  * Chromium's opaque #121212 where the host document said no scheme), followed as the theme changes while the page is
  * open, and a page of the other scheme on the opaque canvas of its own a browser gives it, as on the web; a press on the
  * plain box outside it taking its focus, as a browser's blurs an iframe (the keys typed after it not the page's);
  * and a drag that starts in it selecting its words and scrolling nothing round it (the thread moved some 180 px). Every
  * wait counts waiting the program did, not the clock (QtWalk). */
class QtWebGuestSpec extends AnyWordSpec with Matchers {
  QtLayerSpec.started

  private val root = SpecTarget("everyui-qt-web-guest-spec").getAbsoluteFile

  private def write(name: String, text: String): File = {
    root.mkdirs()
    val f = new File(root, name)
    java.nio.file.Files.write(f.toPath, text.getBytes("UTF-8"))
    f
  }

  // the window's ground under the view, a colour neither scheme's canvas is
  private val ground = "20a0a0"
  // what the page draws of its own, to know it is drawn: a band across its top
  private val mark = "c02050"
  // the canvas Chromium draws a dark page on in a frame of the other scheme
  private val darkCanvas = "121212"

  // A page clear but for its band, saying `scheme` as Voidcraft's messages say the theme's, 400 px tall (the view is
  // made so): its band at the window's y 120 to 220, clear below it (y 400 looked at, beside its words)
  private def schemePage(scheme: String): File = write("scheme-" + scheme + ".html",
    s"""<!doctype html><html><head><meta charset="utf-8"><meta name="color-scheme" content="$scheme">
       |<style>:root{color-scheme:$scheme}html{overflow:hidden}html,body{margin:0;background:transparent}
       |#mark{height:100px;background:#$mark}#rest{height:300px;font:16px sans-serif}</style></head>
       |<body><div id="mark"></div><div id="rest">Words</div><script>
       |parent.postMessage('height 400', '*');
       |addEventListener('load', function () { parent.postMessage('ready', '*'); });
       |</script></body></html>""".stripMargin)

  // A page that says its focus coming and going (with `document.hasFocus()` once it has gone) and the keys it has
  private lazy val focusPage: File = write("focus.html",
    """<!doctype html><html><head><meta charset="utf-8"><style>html{overflow:hidden}html,body{margin:0;background:#ffffff}
      |p{margin:20px;font:20px sans-serif}</style></head><body><p>Words to select in the page</p><script>
      |function tell(m) { parent.postMessage(m, '*'); }
      |addEventListener('focus', function () { tell('focus ' + document.hasFocus()); });
      |addEventListener('blur', function () { setTimeout(function () { tell('blur ' + document.hasFocus()); }, 0); });
      |addEventListener('keydown', function (e) { tell('key ' + e.key); });
      |tell('height 400');
      |addEventListener('load', function () { tell('ready'); });
      |</script></body></html>""".stripMargin)

  // A page all of one field, saying the keys it hears with what each is in, and the field's words
  private lazy val fieldPage: File = write("field.html",
    """<!doctype html><html><head><meta charset="utf-8"><style>body{margin:0;background:#ffffff}
      |input{position:absolute;left:0;top:0;width:880px;height:390px;font-size:30px}</style></head><body><input id="i"><script>
      |function tell(words) { parent.postMessage(words, '*'); }
      |addEventListener('keydown', function (e) { tell('key ' + e.key + ' in ' + e.target.tagName); });
      |document.getElementById('i').addEventListener('input', function (e) { tell('value ' + e.target.value); });
      |tell('height 400');
      |addEventListener('load', function () { tell('ready'); });
      |</script></body></html>""".stripMargin)

  // Fifty lines of words, 1500 px tall (the view is made so, most of it below the fold), saying how much of it is
  // selected as that changes
  private lazy val wordsPage: File = write("words.html",
    """<!doctype html><html><head><meta charset="utf-8"><style>html{overflow:hidden}html,body{margin:0;background:#ffffff}
      |p{margin:0;height:30px;font:20px sans-serif}</style></head><body><script>
      |for (var i = 0; i < 50; i++) document.write('<p>Words to select, line ' + i + '</p>');
      |document.addEventListener('selectionchange', function () {
      |  var n = String(getSelection()).length; if (n) parent.postMessage('selected ' + n, '*'); });
      |parent.postMessage('height 1500', '*');
      |addEventListener('load', function () { parent.postMessage('ready', '*'); });
      |</script></body></html>""".stripMargin)

  private def run(renderer: String, name: String, page: File, args: Seq[String], walk: String): QtOnDisplay.Ran =
    QtOnDisplay.run(SpecApps.example, Seq("--demo=webgrow", "--size=900x640", "--src=" + page.toURI.toString,
      "--clear=1", "--sandboxed=1", "--ground=" + ground) ++ args, walk, "1", new File(root, renderer + "/" + name),
      renderer = renderer, env = _ => QtWebFileSpec.silent)

  private def heard(ran: QtOnDisplay.Ran, from: String = "", to: String = "\u0000"): List[String] =
    ran.after(from).takeWhile(!_.contains(to)).filter(l => l.contains("webgrow heard ") && !l.contains("[walk]"))
      .map(_.split("webgrow heard ", 2).last.trim)

  private def clean(ran: QtOnDisplay.Ran): Unit = withClue(ran.lines.takeRight(40).mkString("\n")) {
    ran.code shouldBe 0
    ran.lines.filter(_.contains("ran out")) shouldBe Nil
  }

  for (renderer <- QtOnDisplay.renderers) {
    s"A clear, sandboxed WebView under the $renderer renderer" should {
      "show what is behind a page of the theme's scheme, dark or light, and again as the theme comes back to it" in {
        // (each scheme's page drawn first in a theme of its own scheme, clear; then the theme switched to the other and
        // back, and clear again. Not asked: the page on its own canvas while the theme is the other, as a browser would
        // draw it. Chromium in Qt WebEngine decides a frame's canvas as its page loads and keeps a frame that loaded
        // clear clear, a new scheme on its iframe and a fresh layout of it notwithstanding, short of loading it again)
        for (scheme <- List("dark", "light")) {
          val ran = run(renderer, "scheme-" + scheme, schemePage(scheme), Seq("--theme=" + scheme),
            s"until:webgrow heard ready:60;shows:450:170:$mark:24:30;shows:450:400:$ground:24:30;log:switching;" +
              s"key:F8;wait:1;shows:450:170:$mark:24:30;log:back;key:F8;shows:450:400:$ground:24:30;quit")
          withClue(scheme + ": ") {
            clean(ran)
            ran.lines.exists(_.contains("webgrow theme " + scheme)) shouldBe true
            ran.lines.exists(_.contains("webgrow theme " + (if (scheme == "dark") "light" else "dark"))) shouldBe true
            ran.lines.count(_.contains(s"[walk] shows:450:400:$ground")) shouldBe 2
          }
        }
      }
      "show a page of the other scheme on its own canvas, as a browser does, while the theme is not its" in {
        // (the case Voidcraft's reader met: a dark page in a frame that was light; then the theme dark, and clear; then
        // light again, and on its canvas again)
        val ran = run(renderer, "scheme-other", schemePage("dark"), Seq("--theme=light"),
          s"until:webgrow heard ready:60;shows:450:170:$mark:24:30;shows:450:400:$darkCanvas:24:30;log:switching;" +
            s"key:F8;shows:450:400:$ground:24:30;log:back;key:F8;shows:450:400:$darkCanvas:24:30;quit")
        clean(ran)
        ran.lines.exists(_.contains(s"[walk] shows:450:400:$ground")) shouldBe true
        ran.lines.count(_.contains(s"[walk] shows:450:400:$darkCanvas")) shouldBe 2
      }
      "lose its focus to a press on a plain box outside it, as a browser blurs an iframe" in {
        // (the window given the system's focus, which a display with no window manager gives none; pressed in the page,
        // through the window as a person's press comes, so the application's filters hear it: its focus and a key; then
        // on the band above it, which takes no focus: a key typed after that is not the page's. The page's own `blur`
        // is no sign here: on this display Chromium blurs the page just after the press that focuses it, though the
        // keys stay its, so `document.hasFocus()` is never true for long. So the key is pressed once the page has said no
        // more of its focus for half a second: one sent as it first heard of it, sooner than a person's could be, was
        // lost now and then under raster)
        val ran = run(renderer, "focus", focusPage, Nil,
          "until:webgrow heard ready:60;activate;wait:1;wclick:450:300;settle:webgrow heard :0.5;keyin:a:0;" +
            "until:webgrow heard key a:10;log:pressing;wclick:450:60;wait:1;keyin:c:0;wait:1;log:pressed;quit")
        clean(ran)
        withClue(heard(ran).mkString("\n")) {
          heard(ran, "[walk] log:pressing", "[walk] log:pressed").exists(_.startsWith("key ")) shouldBe false
          heard(ran, "", "[walk] log:pressing") should contain("key a")
        }
      }
      "give its keys to a field pressed in it, whichever of the press and the view's focus Chromium heard last" in {
        // (which is last is a race: the field was let go of with its frame's blur in one press of six on a starved machine,
        // and the page heard no key at all in one of ten)
        val ran = run(renderer, "field", fieldPage, Nil,
          "until:webgrow heard ready:60;activate;wait:1;wclick:450:300;until:webgrow keyboard first:10;wait:0.5;" +
            "keyin:a:0;until:webgrow heard key a:10;keyin:b:0;until:webgrow heard value ab:10;quit")
        clean(ran)
        heard(ran).filter(h => h.startsWith("key ") || h.startsWith("value ")) shouldBe
          List("key a in INPUT", "value a", "key b in INPUT", "value ab")
      }
      "keep a drag that starts in it to its page, scrolling nothing round it" in {
        // (the words dragged over from low in the view to higher, as a person selects; the scroll it is in said as it
        // moves: it never does)
        val ran = run(renderer, "drag", wordsPage, Seq("--watch=1"),
          "until:webgrow heard ready:60;until:webgrow height 1500:10;wait:1;log:dragging;wdrag:200:450:600:250;" +
            "until:webgrow heard selected:10;wait:1;log:dragged;quit")
        clean(ran)
        val moved = ran.after("[walk] log:dragging").takeWhile(!_.contains("[walk] log:dragged"))
          .filter(_.contains("webgrow scroll ")).map(_.split("webgrow scroll ").last.trim)
        withClue(ran.lines.takeRight(40).mkString("\n")) {
          heard(ran, "[walk] log:dragging", "[walk] log:dragged").exists(_.startsWith("selected ")) shouldBe true
          moved.filterNot(_ == "0") shouldBe Nil
        }
      }
    }
  }
}

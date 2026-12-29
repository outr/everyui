package everyui.qt

import org.scalatest.BeforeAndAfterAll
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.File

/** What a page can reach of another WebView's on Qt: nothing. A sandboxed page is framed in a document of the layer's own
  * (`Hosts`, everyui_qt_web.cpp), which holds the page's address whole, a token in its fragment with it, or a `data:`
  * page's words; until 0.1.137 it was answered to whoever asked for it, so a script of any site in any WebView could
  * count through the views and read each. A page of the spec's own server asks for fifty views' documents at both schemes,
  * by XMLHttpRequest, by `fetch` and in frames, with a sandboxed view beside it whose address holds a secret: it reads
  * none, and none is shown it (the page beside is not asked of the server again). The example's `--demo=webpage
  * --beside=`, under each renderer. */
class QtWebFramingSpec extends AnyWordSpec with Matchers with BeforeAndAfterAll {
  QtLayerSpec.started

  private val root = SpecTarget("everyui-qt-webframing-spec").getAbsoluteFile
  private val secret = "secret-4711"

  /** Asks, in each address `views/n` stands for, and says how many it asked, how many it read, and whether what it read
    * held the secret. */
  private val asker: String =
    s"""<!doctype html><html><head><meta charset="utf-8"></head><body><script>
       |var asked = 0, over = 0, read = 0, found = 0, sent = false;
       |function took(words) { over++; if (words) { read++; if (words.indexOf('secret-') >= 0) found++; } done(); }
       |function done() { if (sent && over === asked) setTimeout(function () {
       |  parent.postMessage('asked ' + asked + ' read ' + read + ' found ' + found, '*'); }, 1500); }
       |['everyui-page', 'everyui-page-open'].forEach(function (scheme) { for (var i = 1; i <= 50; i++) (function (at) {
       |  asked += 3;
       |  try { var x = new XMLHttpRequest(); x.onloadend = function () { took(x.responseText); }; x.open('GET', at); x.send(); }
       |  catch (e) { took(''); }
       |  try { fetch(at).then(function (r) { return r.text(); }).then(took, function () { took(''); }); } catch (e) { took(''); }
       |  var f = document.createElement('iframe'); f.onload = function () { f.onload = null; var words = '';
       |    try { words = f.contentDocument.documentElement.outerHTML; if (words.indexOf('iframe') < 0) words = ''; } catch (e) { }
       |    took(words); };
       |  f.src = at; document.body.appendChild(f);
       |})(scheme + '://frame/' + i + '/1'); });
       |sent = true; done();
       |setTimeout(function () { parent.postMessage('waited ' + asked + ' over ' + over + ' read ' + read + ' found ' + found, '*'); }, 8000);
       |</script></body></html>""".stripMargin

  private val beside: String =
    """<!doctype html><html><head><meta charset="utf-8"></head><body style="background:#20c050">beside</body></html>"""

  private lazy val server = {
    val dir = new File(root, "site")
    dir.mkdirs()
    for ((name, words) <- List("ask.html" -> asker, "beside-quick.html" -> beside, "beside-raster.html" -> beside,
      "beside-quick-sandboxed.html" -> beside, "beside-raster-sandboxed.html" -> beside))
      java.nio.file.Files.write(new File(dir, name).toPath, words.getBytes("UTF-8"))
    new PageServer(dir)
  }
  override def afterAll(): Unit = server.close()

  for (renderer <- QtOnDisplay.renderers) {
    s"A page in a WebView under the $renderer renderer" should {
      for ((name, args) <- List("" -> Nil, "-sandboxed" -> List("--sandbox=allow-scripts", "--hear=1")))
        s"read nothing of the document another view's page is framed in${if (name.isEmpty) "" else ", nor of its own, sandboxed"}" in {
          val page = "beside-" + renderer + name + ".html"
          val ran = QtOnDisplay.run(SpecApps.example, Seq("--demo=webpage", "--size=900x640",
            "--beside=" + server.http + page + "#" + secret, "--src=" + server.http + "ask.html#own-" + secret) ++ args,
            "until:webpage heard :60;wait:0.5;quit", "1", new File(root, renderer + name), renderer = renderer,
            env = _ => QtWebFileSpec.silent)
          withClue(ran.lines.takeRight(30).mkString("\n")) {
            ran.code shouldBe 0
            ran.lines.exists(_.contains("[walk] until ran out")) shouldBe false
            ran.lines.exists(_.contains("webpage beside loaded")) shouldBe true
            val said = ran.lines.filter(_.contains("webpage heard ")).map(_.split("webpage heard ", 2).last.trim)
            said.headOption.getOrElse("") should endWith(" read 0 found 0")
            // the page beside shown once, by its own view: in no frame of the asker's
            server.times(page) shouldBe 1
          }
        }
    }
  }
}

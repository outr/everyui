package everyui.component

import java.io.File
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.Files
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** The web's frame host (`WebView.frameHost`): which sources a WebView shows through it (HTML the app made, in a view
  * sandboxed with scripts and without the app's origin, where the app names a host), and the host's own page
  * (everyui-web's everyui-frame/frame.html), its script run in Node over a window of its own: it says it is ready with
  * the token of its address, writes over itself the HTML its parent hands it with that token and nothing else, says it
  * has shown it, and listens no more. */
class WebViewFrameHostSpec extends AnyWordSpec with Matchers {
  private val scripts = Some(Set("allow-scripts"))
  private val host = Some(WebView.frameShell)

  "A WebView's source" should {
    "go through the frame host where it is HTML the app made, in a view sandboxed with scripts" in {
      WebView.framed("blob:https://app.example/1d2c", scripts, host) shouldBe true
      WebView.framed("data:text/html;charset=utf-8,%3Cp%3E", Some(Set("allow-scripts", "allow-popups")), host) shouldBe true
      WebView.framed(" BLOB:https://app.example/1d2c ", scripts, host) shouldBe true
    }
    "load as it is where the app names no host, which is the default" in {
      WebView.frameHost shouldBe None
      WebView.framed("blob:https://app.example/1d2c", scripts, None) shouldBe false
      WebView.framed("blob:https://app.example/1d2c", scripts, Some(" ")) shouldBe false
    }
    "load as it is where it is an address of the web, or not HTML" in {
      WebView.framed("https://www.youtube.com/embed/x", scripts, host) shouldBe false
      WebView.framed("page.html", scripts, host) shouldBe false
      WebView.framed("data:image/png;base64,AAAA", scripts, host) shouldBe false
    }
    "load as it is where the view is not sandboxed, has the app's origin, or runs no script" in {
      WebView.framed("blob:https://app.example/1d2c", None, host) shouldBe false
      WebView.framed("blob:https://app.example/1d2c", Some(Set("allow-scripts", "allow-same-origin")), host) shouldBe false
      WebView.framed("blob:https://app.example/1d2c", Some(Set.empty), host) shouldBe false
    }
  }

  // everyui-web's frame host, found from wherever the tests run
  private lazy val shell: String = {
    val path = "web/src/main/resources/" + WebView.frameShell
    val found = Iterator.iterate(new File(".").getAbsoluteFile)(_.getParentFile).takeWhile(_ != null)
      .map(new File(_, path)).find(_.isFile).getOrElse(fail(s"no $path above ${new File(".").getAbsolutePath}"))
    new String(Files.readAllBytes(found.toPath), UTF_8)
  }

  private def run(js: String): String = {
    val node = new ProcessBuilder("node", "-").redirectErrorStream(true).start()
    node.getOutputStream.write(js.getBytes(UTF_8))
    node.getOutputStream.close()
    val printed = new String(node.getInputStream.readAllBytes(), UTF_8).trim
    node.waitFor() shouldBe 0
    printed
  }

  // the host's script in a frame whose address has `hash`, then `body` (messages delivered with `deliver`), printing
  // what it posted to its parent and what it did to its document
  private def framed(hash: String, body: String): String = {
    val script = """(?s)<script>(.*)</script>""".r.findFirstMatchIn(shell).map(_.group(1)).getOrElse(fail("the frame host has no script"))
    "var posted = [], listeners = [], written = [];\n" +
      "var parent = { postMessage: function (m, o) { posted.push([m, o]); } };\n" +
      "var window = { addEventListener: function (t, f) { if (t === 'message') listeners.push(f); },\n" +
      "  removeEventListener: function (t, f) { listeners = listeners.filter(function (g) { return g !== f; }); } };\n" +
      "var location = { hash: " + "\"" + hash + "\"" + " };\n" +
      "var document = { open: function () { written.push('open'); }, write: function (h) { written.push(h); },\n" +
      "  close: function () { written.push('close'); } };\n" +
      "function deliver(source, data) { listeners.slice().forEach(function (f) { f({ source: source, data: data }); }); }\n" +
      script + "\n" + body + "\nconsole.log(JSON.stringify({ posted: posted, written: written }));\n"
  }

  "The frame host's page" should {
    "say it is ready, write the HTML its parent hands it with its token over itself, say so, and listen no more" in {
      run(framed("#t0k", """
        deliver({}, { everyuiFrame: "show", token: "t0k", html: "<p>not its parent</p>" });
        deliver(parent, { everyuiFrame: "show", token: "another", html: "<p>another token</p>" });
        deliver(parent, { everyuiFrame: "show", token: "t0k", html: 7 });
        deliver(parent, "<p>a string</p>");
        deliver(parent, { everyuiFrame: "show", token: "t0k", html: "<p>hello</p>" });
        deliver(parent, { everyuiFrame: "show", token: "t0k", html: "<p>again</p>" });
      """)) shouldBe
        """{"posted":[[{"everyuiFrame":"ready","token":"t0k"},"*"],[{"everyuiFrame":"shown","token":"t0k"},"*"]],""" +
          """"written":["open","<p>hello</p>","close"]}"""
    }
    "do nothing with no token in its address" in {
      run(framed("", """deliver(parent, { everyuiFrame: "show", token: "", html: "<p>x</p>" });""")) shouldBe
        """{"posted":[],"written":[]}"""
    }
  }
}

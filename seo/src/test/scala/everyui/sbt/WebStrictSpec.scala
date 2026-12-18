package everyui.sbt

import everyui.seo.{BundleManifest, BundlePolicy}
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.File
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.Files

/** A page made ready for the strict policy (`WebStrict`): its inline styles and scripts moved to files, the strict meta
  * and the default Trusted Types policy first, and what cannot be moved refused. */
class WebStrictSpec extends AnyWordSpec with Matchers {
  private val page = """<!doctype html>
    |<html>
    |<head>
    |  <meta charset="utf-8">
    |  <title>A</title>
    |  <style id="everyui-fonts">
    |  @font-face { font-family: 'Open Sans'; src: url(fonts/OpenSans.latin.woff2) format('woff2'); }
    |  html { background: url("/images/a.png"); } b { background: url(data:image/png;base64,AA==); }
    |  </style>
    |  <script type="application/ld+json">{"a":1}</script>
    |</head>
    |<body>
    |  <div id="app"></div>
    |  <script>window.started = 1;</script>
    |  <script src="main.js"></script>
    |</body>
    |</html>
    |""".stripMargin

  "A page made strict" should {
    val (html, files) = WebStrict.page(page)
    val named = files.toMap

    "move its inline styles into a sheet, linked where they were, their relative addresses made the sheet's" in {
      html should not include "<style"
      val sheet = files.collectFirst { case (n, css) if n.endsWith(".css") => n -> css }.getOrElse(fail("no sheet"))
      html should include(s"""<link rel="stylesheet" href="${WebStrict.directory}/${sheet._1}" id="everyui-fonts">""")
      sheet._2 should include("url(../fonts/OpenSans.latin.woff2)")
      sheet._2 should include("url(\"/images/a.png\")")
      sheet._2 should include("url(data:image/png;base64,AA==)")
    }
    "move its inline scripts into files, and leave its data blocks and its scripts' addresses" in {
      val script = files.collectFirst { case (n, js) if n.startsWith("page-") && n.endsWith(".js") => n -> js }
        .getOrElse(fail("no script"))
      script._2 shouldBe "window.started = 1;"
      html should include(s"""<script src="${WebStrict.directory}/${script._1}"></script>""")
      html should include("""<script type="application/ld+json">{"a":1}</script>""")
      html should include("""<script src="main.js"></script>""")
      WebBundleManifest.inlineScripts(html) shouldBe empty
    }
    "say it is strict, and make the default Trusted Types policy before any other script, after the charset" in {
      val meta = html.indexOf(WebStrict.meta)
      val policy = html.indexOf(s"""<script src="${WebStrict.directory}/${WebStrict.policyFile}"></script>""")
      meta should be > html.indexOf("<meta charset")
      policy should be > meta
      policy should be < html.indexOf("<title>")
      named(WebStrict.policyFile) shouldBe WebStrict.policyScript
      WebStrict.policyScript should include("createPolicy(\"default\"")
      WebStrict.policyScript should not include "createHTML"
    }
    "be made once: a page made strict again is as it was" in {
      WebStrict.page(html)._1 shouldBe html
    }
    "refuse what it cannot move: a style attribute, an inline handler, a javascript: address" in {
      WebStrict.refused(html) shouldBe empty
      WebStrict.refused("""<div style="color: red">""").size shouldBe 1
      WebStrict.refused("""<img src="a.png" onload="go()">""").size shouldBe 1
      WebStrict.refused("""<a href="javascript:go()">""").size shouldBe 1
      WebStrict.refused("""<script>var s = '<div style="x">';</script>""") shouldBe empty
    }
    "write its files into the bundle, which its manifest lists, with no inline script for the policy to name" in {
      val out = Files.createTempDirectory("strict-page").toFile
      Files.write(new File(out, "index.html").toPath, page.getBytes(UTF_8))
      Files.write(new File(out, "main.js").toPath, "main();".getBytes(UTF_8))
      val written = WebStrict.writeTo(out)
      written.map(_.getName) should contain(WebStrict.policyFile)
      WebBundleManifest.write(out)
      val manifest = BundleManifest.read(out)
      manifest.inlineScripts shouldBe empty
      manifest.file(WebStrict.directory + "/" + WebStrict.policyFile).map(_.role) shouldBe Some("script")
      BundlePolicy.strictPage(manifest) should startWith("script-src 'self'; worker-src 'self'; style-src 'self';")
      val bad = Files.createTempDirectory("strict-bad").toFile
      Files.write(new File(bad, "index.html").toPath,
        "<html><head></head><body><div style=\"x\"></div></body></html>".getBytes(UTF_8))
      an[RuntimeException] should be thrownBy WebStrict.writeTo(bad)
    }
  }
}

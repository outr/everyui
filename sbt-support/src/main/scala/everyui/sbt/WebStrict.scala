package everyui.sbt

import java.io.File
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.Files
import java.util.regex.Matcher

/** A web bundle's page made ready for the strict policy (everyui-seo's `BundlePolicy.strictPage`), under which every
  * script the page runs is a file its manifest lists by its SHA-256: from the bundle task, once everything that writes
  * into index.html has (the scripts, the faces, `WebApp.write`), before `WebBundle.seal`:
  *
  * {{{
  *   everyuiWebScripts.value.writeTo(out, baseDirectory.value / "index.html")
  *   everyuiWebFaceFiles.value.writeTo(out)
  *   IO.copyDirectory(everyuiWebGuests.value, out)
  *   WebStrict.writeTo(out)
  *   WebBundle.seal(out)
  * }}}
  *
  * It moves each of the page's inline `<style>` elements (the faces' rules among them) into a style sheet of its own
  * under `everyui-strict/`, linked where it was (its `id` and `media` kept, its relative `url(…)`s made relative to the
  * sheet), and each inline script into a script file there, loaded where it was with its other attributes (a JSON
  * data block stays: it runs nothing). It puts `<meta name="everyui-policy" content="strict">` first in the head
  * (after its charset), which tells the runtime to write its own rules into constructed style sheets and hand its
  * sinks Trusted Types, and before every other script `everyui-strict/trusted-types.js`, which makes the page's
  * `default` Trusted Types policy: a string handed to a script sink with no policy of its own (a library's `new
  * Worker` of its own file, the service worker's registration) is let through only as an address of the page's own
  * origin, and no string is made markup or script. Sealed, the directory moves under the bundle's base with the
  * rest, fingerprinted.
  *
  * What it cannot move fails the build, naming each: a `style` attribute in the page's markup, an inline event
  * handler (`onload=`), a `javascript:` address. Answers the files written. Plain Scala, for an sbt build. (0.1.97) */
object WebStrict {
  /** The directory the page's styles and scripts are moved into. */
  val directory: String = "everyui-strict"

  /** What tells the runtime its page is strict. */
  val meta: String = """<meta name="everyui-policy" content="strict">"""

  /** The script that makes the page's `default` Trusted Types policy, first in the page. */
  val policyFile: String = "trusted-types.js"

  /** The `default` policy: a script's address only of the page's own origin (http or https), no markup, no script. */
  val policyScript: String =
    """(function () {
      |  var tt = window.trustedTypes;
      |  if (!tt || typeof tt.createPolicy !== "function" || tt.defaultPolicy) return;
      |  tt.createPolicy("default", {
      |    createScriptURL: function (url) {
      |      try {
      |        var u = new URL(url, document.baseURI);
      |        if ((u.protocol === "https:" || u.protocol === "http:") && u.origin === location.origin) return u.href;
      |      } catch (e) {}
      |      console.warn("[everyui] refused a script from " + url + ": not of the page's own origin");
      |      return null;
      |    }
      |  });
      |})();
      |""".stripMargin

  /** Writes the page in `out` made strict, and its moved styles and scripts into `out/everyui-strict/`. */
  def writeTo(out: File): Seq[File] = {
    val page = new File(out, "index.html")
    if (!page.isFile) sys.error(s"$out has no index.html to make strict")
    val (html, files) = this.page(new String(Files.readAllBytes(page.toPath), UTF_8))
    val wrong = refused(html)
    if (wrong.nonEmpty) sys.error(s"$page has what a strict policy refuses, which WebStrict cannot move: " +
      wrong.mkString("; "))
    val dir = new File(out, directory)
    dir.mkdirs()
    val written = files.map { case (name, text) =>
      val f = new File(dir, name)
      Files.write(f.toPath, text.getBytes(UTF_8))
      f
    }
    Files.write(page.toPath, html.getBytes(UTF_8))
    written
  }

  /** `html` made strict, and the files it now names, by their names in `everyui-strict/` and their text. A page made
    * strict already is answered as it is. */
  def page(html: String): (String, Seq[(String, String)]) = {
    val files = Seq.newBuilder[(String, String)]
    val styled = replace(html, style) { m =>
      val css = m.group(2)
      if (css.trim.isEmpty) ""
      else {
        val name = "page-" + WebScripts.hash(css.getBytes(UTF_8)) + ".css"
        files += name -> relocated(css)
        val kept = Seq("id", "media").flatMap(a => attribute(m.group(1), a).map(v => s""" $a="$v""""))
        s"""<link rel="stylesheet" href="$directory/$name"${kept.mkString}>"""
      }
    }
    val scripted = replace(styled, script) { m =>
      val attributes = m.group(1)
      val body = m.group(2)
      if (src.findFirstIn(attributes).isDefined || dataBlock.findFirstIn(attributes).isDefined || body.isEmpty) m.group(0)
      else {
        val name = "page-" + WebScripts.hash(body.getBytes(UTF_8)) + ".js"
        files += name -> body
        s"""<script$attributes src="$directory/$name"></script>"""
      }
    }
    val marked = if (scripted.contains("name=\"everyui-policy\"")) scripted else {
      files += policyFile -> policyScript
      val first = s"""\n  $meta\n  <script src="$directory/$policyFile"></script>"""
      // after the charset, where the page says it, else first in the head
      charset.findFirstMatchIn(scripted).orElse(head.findFirstMatchIn(scripted)) match {
        case Some(h) => scripted.substring(0, h.end) + first + scripted.substring(h.end)
        case None => sys.error("the page has no <head> to make strict")
      }
    }
    (marked, files.result().distinct)
  }

  /** What in `html` a strict policy refuses that cannot be moved to a file: each `style` attribute, inline event
    * handler and `javascript:` address, as it is written. */
  def refused(html: String): Seq[String] = {
    val markup = script.pattern.matcher(html).replaceAll("<script>")
    (styleAttribute.findAllMatchIn(markup).map(m => "a style attribute in " + m.group(0).take(60)) ++
      handler.findAllMatchIn(markup).map(m => "an inline handler in " + m.group(0).take(60)) ++
      javascriptUrl.findAllMatchIn(markup).map(m => "a javascript: address in " + m.group(0).take(60))).toSeq
  }

  /** A style sheet's relative `url(…)`s made relative to `everyui-strict/`, as they were relative to the page. */
  def relocated(css: String): String = url.replaceAllIn(css, m => {
    val quote = m.group(1)
    val to = m.group(2).trim
    val absolute = to.startsWith("/") || to.startsWith("#") || """(?i)^[a-z][a-z0-9+.-]*:""".r.findFirstIn(to).isDefined
    Matcher.quoteReplacement("url(" + quote + (if (absolute) to else "../" + to.stripPrefix("./")) + quote + ")")
  })

  private val style = """(?is)<style\b([^>]*)>(.*?)</style\s*>""".r
  private val script = """(?is)<script\b([^>]*)>(.*?)</script\s*>""".r
  private val src = """(?i)\ssrc\s*=""".r
  private val dataBlock = """(?i)\stype\s*=\s*["']?[^"'\s>]*json""".r
  private val head = """(?i)<head\b[^>]*>""".r
  private val charset = """(?i)<meta\s+charset\s*=[^>]*>""".r
  private val url = """url\(\s*(['"]?)([^'")]+)\1\s*\)""".r
  private val styleAttribute = """(?is)<[a-z][^>]*?\sstyle\s*=[^>]*>""".r
  private val handler = """(?is)<[a-z][^>]*?\son[a-z]+\s*=[^>]*>""".r
  private val javascriptUrl = """(?is)<[a-z][^>]*?=\s*["']?\s*javascript:[^>]*>""".r

  private def attribute(attributes: String, name: String): Option[String] =
    ("""(?i)\s""" + name + """\s*=\s*["']([^"']*)["']""").r.findFirstMatchIn(attributes).map(_.group(1))

  private def replace(text: String, pattern: scala.util.matching.Regex)(f: scala.util.matching.Regex.Match => String): String =
    pattern.replaceAllIn(text, m => Matcher.quoteReplacement(f(m)))
}

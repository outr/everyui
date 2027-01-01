package everyui.webcheck

import com.sun.net.httpserver.{HttpExchange, HttpServer}
import everyui.seo.{BundleManifest, BundlePolicy, BundlePolicyOptions, StrictPolicyOptions}
import rapid.*

import java.net.InetSocketAddress
import java.nio.file.{Files, Path, Paths}
import java.util.concurrent.ConcurrentLinkedQueue
import scala.concurrent.duration.*

/** The example app under the strict Content-Security-Policy (`BundlePolicy.strictPage`), in a real (headless, muted)
  * Chrome, twice:
  *
  *  1. **Enforced.** The page made strict (sbt-everyui's `WebStrict`: its styles and scripts moved to files, the
  *     strict meta and the default Trusted Types policy first), with its manifest, served at http://127.0.0.1:<port>
  *     with the strict policy as its `Content-Security-Policy`, each demo loaded in turn. Any breach the document hears
  *     (`securitypolicyviolation`, heard by a listener put in before the page's own scripts), any error left uncaught,
  *     and any file asked for that the manifest does not list fails it; and the runtime is held to have taken the
  *     strict path: no `<style>` element in the page, its rules in adopted sheets, the page's `default` policy made.
  *  2. **Reported.** The page as it was (inline styles and script), served with its policy of before as
  *     `Content-Security-Policy` and strict as `Content-Security-Policy-Report-Only`: the breaches strict would make
  *     are reported (what the policy of before refuses is said, not failed), and those the runtime hears reach
  *     `PolicyViolations` (its default report, `[ui] WARN Content-Security-Policy: …`), the runtime's own style
  *     element among them.
  *
  * Exits 1 where a check fails.
  *
  *   StrictPolicyCheck <strict page dir> <report-only page dir> [--chrome <binary>] [demo ...]
  */
object StrictPolicyCheck extends RapidApp {
  private val usage = "usage: StrictPolicyCheck <strict page dir> <report-only page dir> [--chrome <binary>] [demo ...]"

  // what reaches no server of another origin: the net demo's own server, a stream, a call are left out
  private val demos = List("", "hello", "widgets", "fields", "chat", "rows", "markdown", "menus", "charts", "svg", "looks",
    "pictures", "busy", "icons", "tv", "richlist", "tabs", "pdf", "webview")

  // every breach the document hears, from before the page's own scripts run, said on the console
  private val listener = "document.addEventListener('securitypolicyviolation', function (e) { console.log('[csp] ' + " +
    "e.disposition + ' ' + e.effectiveDirective + ' ' + (e.blockedURI || 'inline') + ' at ' + e.sourceFile + ':' + " +
    "e.lineNumber + (e.sample ? ' (' + e.sample + ')' : '')); });"

  override def run(args: List[String]): Task[Unit] = {
    def option(name: String): Option[String] = args.dropWhile(_ != name).drop(1).headOption
    val chrome = option("--chrome").getOrElse(DevTools.defaultChrome)
    def named(rest: List[String]): List[String] = rest match {
      case o :: _ :: more if o.startsWith("--") => named(more)
      case d :: more => d :: named(more)
      case Nil => Nil
    }
    val (strictDir, plainDir) = args match {
      case s :: p :: _ => (Paths.get(s).toAbsolutePath, Paths.get(p).toAbsolutePath)
      case _ => sys.error(usage)
    }
    val chosen = named(args.drop(2)) match {
      case Nil => demos
      case some => some
    }
    var failed = List.empty[String]
    def check(what: String, ok: Boolean): Unit = {
      println((if (ok) "[strict] ok " else "[strict] FAILED ") + what)
      System.out.flush()
      if (!ok) failed :+= what
    }

    val enforced = BundlePolicyOptions(strict = Some(StrictPolicyOptions()))
    val reported = BundlePolicyOptions(strict = Some(StrictPolicyOptions(reportOnly = true)))
    val strictManifest = BundleManifest.read(strictDir.toFile)
    val plainManifest = BundleManifest.read(plainDir.toFile)
    check("the strict page has no inline script left (its manifest names none)", strictManifest.inlineScripts.isEmpty)
    check("the strict page's policy refuses inline styles and requires Trusted Types",
      !BundlePolicy.strictPage(strictManifest).contains("'unsafe-inline'") &&
        BundlePolicy.strictPage(strictManifest).contains("require-trusted-types-for 'script'"))

    val (strictSite, strictOrigin, strictUnlisted) = serve(strictDir, strictManifest, enforced)
    val (plainSite, plainOrigin, _) = serve(plainDir, plainManifest, reported)

    def lines(b: DevTools): List[String] = b.lines.toArray.map(_.toString).toList

    // each demo loaded, until it has drawn (or for 30 s), then two seconds more for what it does after
    def visit(b: DevTools, origin: String, demo: String): Task[Unit] = for {
      _ <- b.navigate(origin + "/" + (if (demo.isEmpty) "" else "?demo=" + demo))
      _ <- DevTools.until(b.value("var a = document.getElementById('app'); return !!a && a.childElementCount > 0"),
        30.0)(j => scala.util.Try(j.asBoolean).getOrElse(false))
      _ <- Task.sleep(2.seconds)
    } yield ()

    val strictRun = DevTools.around(chrome) { b =>
      b.addScript(listener).flatMap { _ =>
        chosen.foldLeft(Task.unit) { (before, demo) =>
          before.flatMap { _ =>
            val from = b.lines.size
            for {
              _ <- visit(b, strictOrigin, demo)
              taken <- b.value("return [document.querySelectorAll('style').length, " +
                "(document.adoptedStyleSheets || []).length, !!(window.trustedTypes && trustedTypes.defaultPolicy)]")
            } yield {
              val said = lines(b).drop(from)
              val name = if (demo.isEmpty) "the app's first screen" else "demo=" + demo
              val breaches = said.filter(_.startsWith("[csp] "))
              check(s"$name: no breach of the strict policy" + breaches.map("\n    " + _).mkString, breaches.isEmpty)
              val uncaught = said.filter(l => l.contains("[uncaught]") || l.contains("[ui] uncaught"))
              check(s"$name: no error left uncaught" + uncaught.map("\n    " + _).mkString, uncaught.isEmpty)
              val t = taken.asVector
              check(s"$name: no <style> element, the runtime's rules adopted, the default Trusted Types policy made " +
                s"(${t.map(_.toString).mkString(", ")})",
                t(0).asInt == 0 && t(1).asInt > 0 && t(2).asBoolean)
            }
          }
        }
      }
    }.guarantee(Task(strictSite.stop(0)))

    val plainRun = DevTools.around(chrome) { b =>
      b.addScript(listener).flatMap { _ =>
        chosen.take(4).foldLeft(Task.unit) { (before, demo) =>
          before.flatMap { _ =>
            val from = b.lines.size
            visit(b, plainOrigin, demo).map { _ =>
              val said = lines(b).drop(from)
              val name = "report-only, " + (if (demo.isEmpty) "the app's first screen" else "demo=" + demo)
              val refused = said.filter(_.startsWith("[csp] enforce "))
              // (what the policy of before refuses is said, not held against it: a busy ring's blob worker, refused by its
              // worker-src 'self', falls back to the page's timer)
              refused.foreach(l => println("[strict] (refused under the policy of before) " + l))
              val reportedThere = said.filter(_.startsWith("[csp] report "))
              check(s"$name: what strict would refuse is reported (${reportedThere.size})", reportedThere.nonEmpty)
              val uncaught = said.filter(l => l.contains("[uncaught]") || l.contains("[ui] uncaught"))
              check(s"$name: no error left uncaught" + uncaught.map("\n    " + _).mkString, uncaught.isEmpty)
              // the runtime's default report: the first of each kind, as the log says it
              val heard = said.filter(_.contains("WARN Content-Security-Policy: "))
              check(s"$name: the breaches reach PolicyViolations (${heard.size} told)" + heard.take(6).map("\n    " + _).mkString,
                heard.exists(_.contains(" would refuse ")))
              check(s"$name: the runtime's own style element is among them",
                demo.nonEmpty || heard.exists(l => l.contains("style-src") && l.contains("would refuse inline")))
            }
          }
        }
      }
    }.guarantee(Task(plainSite.stop(0)))

    strictRun.flatMap(_ => plainRun).map { _ =>
      val unlisted = strictUnlisted.toArray.map(_.toString).distinct.toList
      check("every file the strict page asked for is one its manifest lists" + unlisted.map("\n    " + _).mkString,
        unlisted.isEmpty)
      println(if (failed.isEmpty) "[strict] all passed" else "[strict] failed: " + failed.size)
      if (failed.nonEmpty) sys.exit(1)
    }
  }

  /** `dir` served as its manifest lists it, with the headers `options` give; what was asked for and is not listed kept
    * (but a favicon, which the browser asks for itself). */
  private def serve(dir: Path, manifest: BundleManifest,
                    options: BundlePolicyOptions): (HttpServer, String, ConcurrentLinkedQueue[String]) = {
    val unlisted = new ConcurrentLinkedQueue[String]()
    val site = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0)
    site.createContext("/", (x: HttpExchange) => try {
      val asked = x.getRequestURI.getPath.stripPrefix("/")
      val path = if (asked.isEmpty) manifest.page else asked
      val file = dir.resolve(path).normalize()
      if (file.startsWith(dir) && Files.isRegularFile(file) && manifest.file(path).isDefined) {
        val bytes = Files.readAllBytes(file)
        val headers = if (path == manifest.page) BundlePolicy.pageHeaders(manifest, options)
          else BundlePolicy.headers(manifest, path, options)
        headers.foreach { case (name, value) => x.getResponseHeaders.set(name, value) }
        x.sendResponseHeaders(200, bytes.length.toLong)
        x.getResponseBody.write(bytes)
      }
      else {
        if (path != "favicon.ico") unlisted.add(path)
        x.sendResponseHeaders(404, -1)
      }
    } catch { case _: java.io.IOException => () } finally x.close())
    site.start()
    (site, "http://127.0.0.1:" + site.getAddress.getPort.toString, unlisted)
  }
}

package everyui.webcheck

import com.sun.net.httpserver.{HttpExchange, HttpServer}
import everyui.seo.{BundleManifest, BundlePolicy, BundlePolicyOptions, StrictPolicyOptions}
import rapid.*

import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.{Files, Path, Paths}
import java.util.concurrent.{CountDownLatch, Executors}

/** The microphone and a `PcmPlayer` under the policies EveryUI's own servers send, in a real (headless, muted) Chrome
  * with its fake microphone (`--use-fake-device-for-media-stream`, no device, bus or sound server of the machine's):
  * the voice page (webcheck/voice-page), sealed as an app's bundle is, served under a path of its own (`/app/`) with
  * the headers its manifest gives, once under `BundlePolicy.page`'s policy and once made strict under `strictPage`'s.
  * Under each, with the capture worklet's file (everyui-audio/capture.js) served, both captures are held to hear sound
  * through the worklet; and with the file not there, answered with the page's HTML (as a single-page host answers what
  * it does not know), and never answered, through the ScriptProcessor in its place. In every one each capture records
  * through one node alone, its microphone's tracks are stopped after it, the player plays to its end, and no policy is
  * broken. Exits 1 where a check fails.
  *
  *   MicrophoneCheck <page dir> <strict page dir> [--chrome <binary>]
  */
object MicrophoneCheck extends RapidApp {
  private val usage = "usage: MicrophoneCheck <page dir> <strict page dir> [--chrome <binary>]"
  private val prefix = "/app/"
  // (a page's sound starts only after a touch: allowed here, where nobody touches it)
  private val flags = List("--use-fake-device-for-media-stream", "--use-fake-ui-for-media-stream",
    "--autoplay-policy=no-user-gesture-required")
  // nothing of the desktop's: no bus, no sound server
  private val quiet = Map("DBUS_SESSION_BUS_ADDRESS" -> "unix:path=/nonexistent/everyui-microphone-check-bus",
    "PULSE_SERVER" -> "unix:/nonexistent/everyui-microphone-check-pulse",
    "PIPEWIRE_REMOTE" -> "/nonexistent/everyui-microphone-check-pipewire")

  // from before the page's own scripts: every breach, each node a capture records through as it is made, and the
  // microphones opened
  private val watch =
    """document.addEventListener('securitypolicyviolation', function (e) {
      |  console.log('[csp] ' + e.disposition + ' ' + e.effectiveDirective + ' ' + (e.blockedURI || 'inline'));
      |});
      |window.checkStreams = [];
      |var opens = MediaDevices.prototype.getUserMedia;
      |MediaDevices.prototype.getUserMedia = function (c) {
      |  return opens.call(this, c).then(function (s) { window.checkStreams.push(s); return s; });
      |};
      |window.AudioWorkletNode = new Proxy(window.AudioWorkletNode, { construct: function (t, a) {
      |  var node = Reflect.construct(t, a);
      |  console.log('[node] worklet');
      |  return node;
      |} });
      |var makes = BaseAudioContext.prototype.createScriptProcessor;
      |BaseAudioContext.prototype.createScriptProcessor = function (a, b, c) {
      |  console.log('[node] processor');
      |  return makes.call(this, a, b, c);
      |};
      |""".stripMargin

  override def run(args: List[String]): Task[Unit] = {
    val chrome = args.dropWhile(_ != "--chrome").drop(1).headOption.getOrElse(DevTools.defaultChrome)
    val (pageDir, strictDir) = args match {
      case p :: s :: _ => (Paths.get(p).toAbsolutePath, Paths.get(s).toAbsolutePath)
      case _ => sys.error(usage)
    }
    var failed = List.empty[String]
    def check(what: String, ok: Boolean): Unit = {
      println((if (ok) "[microphone] ok " else "[microphone] FAILED ") + what)
      System.out.flush()
      if (!ok) failed :+= what
    }

    // one bundle under one policy, its worklet's file answered as `answer` says
    def visit(under: String, dir: Path, options: BundlePolicyOptions, answer: String): Task[Unit] = Task.defer {
      val manifest = BundleManifest.read(dir.toFile)
      val worklet = manifest.files.map(_.path).find(_.endsWith("everyui-audio/capture.js"))
      val name = s"$under, the worklet's file $answer"
      check(s"$name: the manifest lists it, served as a script (${worklet.getOrElse("not there")})", worklet.exists(w =>
        BundlePolicy.headers(manifest, w, options).contains("Content-Type" -> "text/javascript; charset=utf-8")))
      val (site, origin, close) = serve(dir, manifest, options, answer)
      DevTools.around(chrome, flags = flags, env = quiet) { b =>
        def lines: List[String] = b.lines.toArray.map(_.toString).toList
        for {
          _ <- b.addScript(watch)
          _ <- b.navigate(origin + prefix)
          _ <- DevTools.until(Task(lines), 60.0)(_.contains("[voice-page] done"))
          stopped <- b.value("return window.checkStreams.length + ' ' + window.checkStreams.every(function (s) { " +
            "return s.getTracks().every(function (t) { return t.readyState === 'ended'; }); })")
        } yield {
          val said = lines
          val captured = said.filter(_.startsWith("[voice-page] capture "))
          check(s"$name: two captures heard the microphone" + captured.map("\n    " + _).mkString,
            captured.size == 2 && captured.forall(l => !l.endsWith("level=0") && !l.endsWith("level=0.0")))
          val ended = said.filter(_.startsWith("[voice-page] ended "))
          check(s"$name: each ended as the page stopped it (${ended.mkString(", ")})",
            ended == List("[voice-page] ended 1 Stopped", "[voice-page] ended 2 Stopped"))
          val nodes = said.filter(_.startsWith("[node] "))
          val expected = if (answer == "served") "[node] worklet" else "[node] processor"
          check(s"$name: each recorded through one node, ${expected.stripPrefix("[node] ")} (${nodes.mkString(", ")})",
            nodes == List(expected, expected))
          check(s"$name: both microphones closed after (${stopped.asString})", stopped.asString == "2 true")
          check(s"$name: a PcmPlayer played to its end", said.contains("[voice-page] drained"))
          val breaches = said.filter(_.startsWith("[csp] "))
          check(s"$name: no policy broken" + breaches.map("\n    " + _).mkString, breaches.isEmpty)
          val uncaught = said.filter(_.contains("[uncaught]"))
          check(s"$name: no error left uncaught" + uncaught.map("\n    " + _).mkString, uncaught.isEmpty)
        }
      }.guarantee(Task {
        close()
        site.stop(0)
      })
    }

    val policies = List(("the page's policy", pageDir, BundlePolicyOptions()),
      ("the strict policy", strictDir, BundlePolicyOptions(strict = Some(StrictPolicyOptions()))))
    val visits = for {
      (under, dir, options) <- policies
      answer <- List("served", "not there", "answered with HTML", "never answered")
    } yield visit(under, dir, options, answer)
    visits.foldLeft(Task.unit)((before, one) => before.flatMap(_ => one)).map { _ =>
      println(if (failed.isEmpty) "[microphone] all passed" else "[microphone] failed: " + failed.size)
      if (failed.nonEmpty) sys.exit(1)
    }
  }

  /** `dir` served under `/app/` as its manifest lists it, with the headers `options` give, but the worklet's file as
    * `answer` says; what lets go of the requests never answered comes third. */
  private def serve(dir: Path, manifest: BundleManifest, options: BundlePolicyOptions,
                    answer: String): (HttpServer, String, () => Unit) = {
    val over = new CountDownLatch(1)
    val threads = Executors.newCachedThreadPool()
    val site = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0)
    site.setExecutor(threads)
    site.createContext("/", (x: HttpExchange) => try {
      val asked = x.getRequestURI.getPath
      val path = if (asked == prefix) manifest.page else asked.stripPrefix(prefix)
      val file = dir.resolve(path).normalize()
      val there = asked.startsWith(prefix) && file.startsWith(dir) && Files.isRegularFile(file) && manifest.file(path).isDefined
      val worklet = path.endsWith("everyui-audio/capture.js")
      if (worklet && answer == "never answered") over.await()
      if (worklet && answer == "answered with HTML") {
        val html = "<!doctype html><title>Voice page</title>".getBytes(UTF_8)
        x.getResponseHeaders.set("Content-Type", "text/html; charset=utf-8")
        x.sendResponseHeaders(200, html.length.toLong)
        x.getResponseBody.write(html)
      }
      else if (there && (!worklet || answer == "served")) {
        val bytes = Files.readAllBytes(file)
        val headers = if (path == manifest.page) BundlePolicy.pageHeaders(manifest, options)
          else BundlePolicy.headers(manifest, path, options)
        headers.foreach { case (name, value) => x.getResponseHeaders.set(name, value) }
        x.sendResponseHeaders(200, bytes.length.toLong)
        x.getResponseBody.write(bytes)
      }
      else x.sendResponseHeaders(404, -1)
    } catch { case _: java.io.IOException => () } finally x.close())
    site.start()
    (site, "http://127.0.0.1:" + site.getAddress.getPort.toString, () => {
      over.countDown()
      threads.shutdown()
    })
  }
}

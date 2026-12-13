package everyui.qt

import org.scalatest.BeforeAndAfterAll
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.File

/** A WebView on Qt keeps the contract the web's and Android's keep, where 205c9ef4 and QtWebFileSpec leave it: every
  * kind of source (`https:`, `http:`, `file:`, `data:`, `Files.source`, a path of the app's own), a profile of the
  * app's own kept from one run to the next, `run`, the navigation and new windows as Android's go (a sandboxed page
  * only to a page; a new window replacing the page where popups are allowed, and opening nowhere where they are not),
  * what plays in a page told before it is loaded (`Platform.canPlay`, `WebView.problem`), and its page read by a screen
  * reader as an embed's is. The example's `--demo=webpage` (WebPageDemo), on an X display of the spec's own
  * (QtOnDisplay), under each renderer, its pages served on this machine alone (PageServer). Every wait counts waiting
  * the program did, not the clock (QtWalk's `until`, QtOnDisplay's bound, PageServer.ran), and the `https:` server and
  * the app's trust of its certificate are checked ready before the app starts; a page over `https:` that never says it
  * is ready is reported with what it was doing (`httpsReport`). */
class QtWebViewSpec extends AnyWordSpec with Matchers with BeforeAndAfterAll {
  QtLayerSpec.started

  private val root = SpecTarget("everyui-qt-webview-spec").getAbsoluteFile

  private def write(dir: File, name: String, text: String): File = {
    dir.mkdirs()
    val f = new File(dir, name)
    java.nio.file.Files.write(f.toPath, text.getBytes("UTF-8"))
    f
  }

  /** A page that says it is ready, with how it was loaded (`ready <scheme>`), and which, by its address's query, keeps
    * a value (`store=`), reads it back (`read=1`), goes to another address (`go=`, `still here` where it is kept) or
    * holds a link to `second.html` in a new window across its middle; it has a heading and a button for a reader, and
    * answers what is run in it (`tell`). It says things to its parent, as a framed page does (WebViewParent). */
  private val probe: String =
    """<!doctype html><html><head><meta charset="utf-8"><title>Probe page</title>
      |<style>html,body{margin:0;height:100%;background:#2050c0}a{position:absolute;left:0;top:200px;width:100%;
      |height:200px;display:block;background:#c02050}</style></head>
      |<body><h1>Probe heading</h1><button>Probe button</button><a href="second.html" target="_blank">second</a><script>
      |function tell(m) { parent.postMessage(m, '*'); }
      |var q = location.search;
      |function after(name) { var i = q.indexOf(name + '='); return i < 0 ? '' : decodeURIComponent(q.substring(i + name.length + 1).split('&')[0]); }
      |tell('ready ' + location.protocol);
      |if (after('store')) { try { localStorage.setItem('kept', after('store')); tell('stored'); } catch (e) { tell('storage threw'); } }
      |if (after('read')) { try { tell('kept ' + localStorage.getItem('kept')); } catch (e) { tell('storage threw'); } }
      |if (after('go')) setTimeout(function () { location.href = after('go'); setTimeout(function () { tell('still here'); }, 1500); }, 300);
      |if (after('origin')) { var c = 'none'; try { c = 'read ' + document.cookie.length; } catch (e) { c = 'threw'; } tell('origin ' + self.origin + ' cookies ' + c); }
      |if (after('readfile')) fetch(after('readfile')).then(function (r) { return r.text(); }).then(function (t) { tell('file read ' + t.length); }, function () { tell('file refused'); });
      |</script></body></html>""".stripMargin

  private val second: String =
    """<!doctype html><html><head><meta charset="utf-8"></head><body style="background:#20c050"><script>
      |parent.postMessage('second ' + location.protocol, '*');
      |</script></body></html>""".stripMargin

  private lazy val site: File = {
    val dir = new File(root, "site")
    write(dir, "probe.html", probe)
    write(dir, "second.html", second)
    write(dir, "elsewhere.html", second)
    dir
  }
  private var serving: Option[PageServer] = None
  private lazy val server = {
    val s = new PageServer(site)
    serving = Some(s)
    s
  }

  // (its servers stopped, the TLS one with them)
  override def afterAll(): Unit = serving.foreach(_.close())

  private def run(renderer: String, name: String, args: Seq[String], walk: String, home: Option[File] = None,
                  env: Map[String, String] = Map.empty): QtOnDisplay.Ran = {
    val dir = home.getOrElse(new File(root, renderer + "/" + name))
    QtOnDisplay.run(SpecApps.example, Seq("--demo=webpage", "--size=900x640") ++ args, walk, "1", dir,
      renderer = renderer, env = _ => QtWebFileSpec.silent ++ env)
  }

  /** What a page over `https:` was doing as it ran, for a run whose page never said it was ready: its loading as the
    * layer told it (EVERYUI_QT_WEB_TRACE: `[webview] loading`, `loaded`, `failed to load`, none of them where it never
    * finished), the engine's own words about TLS and certificates (its log at warnings and over), the errors in its
    * network log (`--log-net-log`: each `net_error` and how often, -202 an authority it does not trust, -102 a refused
    * connection, -7 a timeout) and whether it reached the server's address at all, and the server's and the home's state
    * as they are now (`PageServer.tlsState`). */
  private def httpsReport(ran: QtOnDisplay.Ran, netLog: File, home: File): String = {
    val loading = ran.lines.filter(_.contains("[webview] "))
    val engine = ran.lines.filter(l => List("ssl", "SSL", "cert", "CERT", "handshake", "net_error", "ERR_")
      .exists(w => l.contains(w))).takeRight(12)
    val net = if (!netLog.isFile) "no network log" else {
      val text = new String(java.nio.file.Files.readAllBytes(netLog.toPath), "UTF-8")
      val errors = "\"net_error\":(-?[0-9]+)".r.findAllMatchIn(text).map(_.group(1)).toList
        .groupBy(identity).map((e, all) => e + " x" + all.size).mkString(", ")
      "network log " + text.length + " bytes, errors: " + (if (errors.isEmpty) "none" else errors) +
        ", the server's address " + (if (text.contains(server.https.stripPrefix("https://").stripSuffix("/")))
        "reached" else "never named")
    }
    List("page: " + (if (loading.isEmpty) "never told loading" else loading.mkString(" / ")),
      "engine: " + (if (engine.isEmpty) "nothing on TLS" else engine.mkString(" / ")), net,
      "server: " + server.tlsState(home), "last lines:\n" + ran.lines.takeRight(30).mkString("\n")).mkString("\n")
  }

  private def heard(ran: QtOnDisplay.Ran): List[String] =
    ran.lines.filter(_.contains("webpage heard ")).map(_.split("webpage heard ", 2).last.trim)

  private def clean(ran: QtOnDisplay.Ran): Unit = withClue(ran.lines.takeRight(30).mkString("\n")) {
    ran.code shouldBe 0
    ran.lines.exists(_.contains("[walk] until ran out")) shouldBe false
  }

  /** A page served on this machine alone, at its address's root, only once `release` is let go: a page slow to come,
    * as one from a machine far away is, for as long as the spec wants. Anything else asked of it (a favicon) is not
    * there. Its address, and what stops it. */
  private def heldServer(page: String, release: java.util.concurrent.CountDownLatch): (String, () => Unit) = {
    val socket = new java.net.ServerSocket(0, 50, java.net.InetAddress.getByName("127.0.0.1"))
    val serving = new Thread(() => {
      while (!socket.isClosed) {
        try {
          val s = socket.accept()
          val answering = new Thread(() => {
            try {
              s.setSoTimeout(130000)
              val in = s.getInputStream
              val head = new StringBuilder
              while (!head.toString.endsWith("\r\n\r\n")) {
                val b = in.read()
                if (b < 0) throw new IllegalStateException("closed")
                head.append(b.toChar)
              }
              val path = head.toString.linesIterator.next().split(' ').lift(1).getOrElse("/")
              val out = s.getOutputStream
              if (path != "/" && !path.startsWith("/?"))
                out.write("HTTP/1.0 404 Not Found\r\nContent-Length: 0\r\n\r\n".getBytes("US-ASCII"))
              else {
                release.await(120L, java.util.concurrent.TimeUnit.SECONDS)
                val bytes = page.getBytes("UTF-8")
                out.write(("HTTP/1.0 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: " +
                  bytes.length + "\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n").getBytes("US-ASCII"))
                out.write(bytes)
              }
              out.flush()
            } catch { case _: Throwable => () } finally s.close()
          })
          answering.setDaemon(true)
          answering.start()
        } catch { case _: Throwable => () }
      }
    })
    serving.setDaemon(true)
    serving.start()
    ("http://127.0.0.1:" + socket.getLocalPort + "/", () => socket.close())
  }

  for (renderer <- QtOnDisplay.renderers) {
    s"A WebView under the $renderer renderer" should {
      "show a page over http:, as its own origin" in {
        val ran = run(renderer, "http", Seq("--src=" + server.http + "probe.html"), "until:webpage heard ready:60;quit")
        clean(ran)
        heard(ran) should contain("ready http:")
      }
      "show a page over https:" in {
        // (its certificate made for the run, trusted by the app's own NSS database alone: the server ready once a client
        // trusting that certificate alone is handed a page, the home once it lists it trusted, both before the app starts)
        val home = server.trustingHome(new File(root, renderer + "/https/home"))
        val address = server.https + "probe.html"
        // (what the page does told, for a report of a run whose page is never ready: its loading, and the engine's
        // network log and its words on TLS)
        val netLog = new File(root, renderer + "/https/netlog.json")
        netLog.delete()
        val ran = run(renderer, "https", Seq("--src=" + address), "until:webpage heard ready:60;quit",
          env = Map("HOME" -> home.getAbsolutePath, "EVERYUI_QT_WEB_TRACE" -> "1",
            "QTWEBENGINE_CHROMIUM_FLAGS" -> ("--mute-audio --enable-logging=stderr --log-level=1 --log-net-log=" +
              netLog.getAbsolutePath)))
        // (the report made only for a run that failed: it asks the server and the home again)
        val ready = ran.code == 0 && !ran.lines.exists(_.contains("[walk] until ran out")) &&
          heard(ran).contains("ready https:")
        if (!ready) fail("the page over https: never said it was ready (status " + ran.code + ")\n" +
          httpsReport(ran, netLog, home))
      }
      "show a file" in {
        val ran = run(renderer, "file", Seq("--src=" + new File(site, "probe.html").toURI.toString.replace("file:/", "file:///")),
          "until:webpage heard ready:60;quit")
        clean(ran)
        heard(ran) should contain("ready file:")
      }
      "show a data: address" in {
        // (drawn: its ground at the middle of the view, where the window's grey would show without it)
        val page = "data:text/html;base64," + java.util.Base64.getEncoder.encodeToString(
          "<body style=\"margin:0;background:#c08020\"></body>".getBytes("UTF-8"))
        val ran = run(renderer, "data", Seq("--src=" + page), "shows:450:320:c08020:24:60;quit")
        clean(ran)
        ran.lines.exists(_.contains("[walk] shows ran out")) shouldBe false
      }
      "show the theme's ground while a page is slow to come, and say it has painted once it has" in {
        // (the theme's background as the app has it, which the view is drawn on before its page paints)
        val first = run(renderer, "ground", Seq("--src=about:blank"), "wait:1;quit")
        clean(first)
        val ground = first.lines.find(_.contains("webpage ground ")).get.split("webpage ground ").last.split(' ').head
        // (the page answered only once the walk has seen the view on that ground: its own ground then covers it)
        val release = new java.util.concurrent.CountDownLatch(1)
        val (address, close) = heldServer("<!doctype html><html><body style=\"margin:0;background:#3070a0\">" +
          "<script>parent.postMessage('ready held', '*');</script></body></html>", release)
        val ran = try QtOnDisplay.run(SpecApps.example, Seq("--demo=webpage", "--size=900x640", "--src=" + address),
          s"until:webpage up:60;shows:450:320:$ground:8:60;log:release;until:webpage loaded true:60;" +
            "shows:450:320:3070a0:24:60;quit", "1", new File(root, renderer + "/held"), renderer = renderer,
          env = _ => QtWebFileSpec.silent,
          alongside = { log =>
            val over = PageServer.ran(120.0)
            def released: Boolean = log.isFile &&
              new String(java.nio.file.Files.readAllBytes(log.toPath), "UTF-8").contains("[walk] release")
            while (!released && !over()) Thread.sleep(100L)
            release.countDown()
          })
        finally close()
        clean(ran)
        withClue(ran.lines.filter(l => l.contains("webpage ") || l.contains("[walk]")).mkString("\n")) {
          ran.lines.exists(_.contains("[walk] shows ran out")) shouldBe false
          ran.lines.exists(_.contains("webpage ground " + ground + " painted false")) shouldBe true
          val released = ran.lines.indexWhere(_.contains("[walk] release"))
          val painted = ran.lines.indexWhere(_.contains("webpage painted true"))
          val loaded = ran.lines.indexWhere(_.contains("webpage loaded true"))
          released should be >= 0
          painted should be > released
          loaded should be > released
        }
      }
      "show a page given as bytes, through Files.source" in {
        val ran = run(renderer, "source", Seq("--file=" + new File(site, "probe.html").getAbsolutePath, "--type=text/html"),
          "until:webpage heard ready:60;quit")
        clean(ran)
        heard(ran) should contain("ready file:")
      }
      "show a path of the app's own, from its assets" in {
        val ran = run(renderer, "asset", Seq("--assets=" + site.getAbsolutePath, "--src=/probe.html"),
          "until:webpage heard ready:60;quit")
        clean(ran)
        heard(ran) should contain("ready file:")
      }
      "run what the app runs in it" in {
        val ran = run(renderer, "run", Seq("--src=" + server.http + "probe.html", "--run=tell('ran ' + document.title)"),
          "until:webpage heard ran:30;quit")
        clean(ran)
        heard(ran) should contain("ran Probe page")
      }
      "keep its storage in a profile of the app's own, from one run to the next" in {
        val home = new File(root, renderer + "/profile")
        ChromePage.removeAll(home)
        val first = run(renderer, "profile", Seq("--src=" + server.http + "probe.html?store=kept-value"),
          "until:webpage heard stored:60;wait:1;quit", Some(home))
        clean(first)
        val stores = Option(home.listFiles()).toList.flatten.flatMap(a => Option(new File(a, "QtWebEngine").listFiles())
          .toList.flatten).map(_.getName)
        withClue(stores) { stores should contain("pages") }
        val again = run(renderer, "profile", Seq("--src=" + server.http + "probe.html?read=1"),
          "until:webpage heard kept:60;quit", Some(home))
        clean(again)
        heard(again) should contain("kept kept-value")
      }
      "open a new window in its own place, where popups are allowed" in {
        val ran = run(renderer, "popup", Seq("--src=" + server.http + "probe.html"),
          "until:webpage heard ready:60;wait:1;click:450:320;until:webpage heard second:30;quit")
        clean(ran)
        heard(ran) should contain("second http:")
      }
      "open no new window from a sandboxed page without allow-popups, and one in its place with it" in {
        val refused = run(renderer, "popup-refused", Seq("--src=" + server.http + "probe.html",
          "--sandbox=allow-scripts", "--hear=1"), "until:webpage heard ready:60;wait:1;click:450:320;wait:3;quit")
        clean(refused)
        heard(refused).exists(_.startsWith("second")) shouldBe false
        val allowed = run(renderer, "popup-allowed", Seq("--src=" + server.http + "probe.html",
          "--sandbox=allow-scripts,allow-popups", "--hear=1"),
          "until:webpage heard ready:60;wait:1;click:450:320;until:webpage heard second:30;quit")
        clean(allowed)
        heard(allowed) should contain("second http:")
      }
      "give a sandboxed page an origin of its own, as an iframe's sandbox does, and its address's with allow-same-origin" in {
        val own = run(renderer, "origin-own", Seq("--src=" + server.http + "probe.html?origin=1", "--sandbox=allow-scripts",
          "--hear=1"), "until:webpage heard origin:30;quit")
        clean(own)
        heard(own) should contain("origin null cookies threw")
        val same = run(renderer, "origin-same", Seq("--src=" + server.http + "probe.html?origin=1",
          "--sandbox=allow-scripts,allow-same-origin", "--hear=1"), "until:webpage heard origin:30;quit")
        clean(same)
        heard(same) should contain("origin " + server.http.stripSuffix("/") + " cookies read 0")
        val open = run(renderer, "origin-open", Seq("--src=" + server.http + "probe.html?origin=1"),
          "until:webpage heard origin:30;quit")
        clean(open)
        heard(open) should contain("origin " + server.http.stripSuffix("/") + " cookies read 0")
      }
      "keep a sandboxed file's script from reading another file, whatever it allows" in {
        val other = new File(site, "elsewhere.html").toURI.toString.replace("file:/", "file:///")
        val source = new File(site, "probe.html").toURI.toString.replace("file:/", "file:///")
        for (allowed <- List("allow-scripts", "allow-scripts,allow-same-origin")) {
          val ran = run(renderer, "readfile-" + allowed.length, Seq("--src=" + source + "?readfile=" + other,
            "--sandbox=" + allowed, "--hear=1"), "until:webpage heard file:30;quit")
          clean(ran)
          withClue(allowed + ": ") { heard(ran) should contain("file refused") }
        }
        // and as bytes through Files.source, framed the same
        val bytes = run(renderer, "readfile-source", Seq("--file=" + new File(site, "probe.html").getAbsolutePath,
          "--type=text/html", "--sandbox=allow-scripts", "--hear=1"), "until:webpage heard ready:30;quit")
        clean(bytes)
        heard(bytes) should contain("ready file:")
      }
      "take a sandboxed page to another page, and nowhere else" in {
        val page = run(renderer, "go-page", Seq("--src=" + server.http + "probe.html?go=" + server.http + "second.html",
          "--sandbox=allow-scripts", "--hear=1"), "until:webpage heard second:30;quit")
        clean(page)
        val file = new File(site, "elsewhere.html").toURI.toString.replace("file:/", "file:///")
        val source = new File(site, "probe.html").toURI.toString.replace("file:/", "file:///")
        val kept = run(renderer, "go-file", Seq("--src=" + source + "?go=" + file, "--sandbox=allow-scripts", "--hear=1"),
          "until:webpage heard still here:30;quit")
        clean(kept)
        heard(kept) should contain("still here")
        heard(kept).exists(_.startsWith("second")) shouldBe false
      }
      "have its page read by a screen reader, as an embed's is" in {
        val dir = new File(root, renderer + "/access")
        dir.mkdirs()
        val read = new File(dir, "tree-read")
        read.delete()
        var bus: Option[AtSpiBus] = None
        var reader: Option[AtSpi] = None
        var tree = List.empty[(String, String)]
        try {
          val ran = QtOnDisplay.run(SpecApps.example, Seq("--demo=webpage", "--size=900x640",
            "--src=" + server.http + "probe.html"), "until:webpage heard ready:60;activate;wait:1;await:" +
            read.getPath + ":120;quit", "1", dir, renderer = renderer,
            env = { display =>
              val b = new AtSpiBus(display, new File(dir, "bus"))
              bus = Some(b)
              val r = new AtSpi(b.path)
              reader = Some(r)
              // (20 s of waiting this process did, as every wait here: PageServer.ran)
              val over = PageServer.ran(20.0)
              while (!r.registryUp && b.registryAlive && !over()) Thread.sleep(50L)
              b.env ++ QtWebFileSpec.silent
            },
            alongside = { log =>
              val over = PageServer.ran(90.0)
              def ready: Boolean = log.isFile &&
                new String(java.nio.file.Files.readAllBytes(log.toPath), "UTF-8").contains("webpage heard ready")
              while (!ready && !over()) Thread.sleep(100L)
              reader.foreach { r =>
                // (read once the engine has built its page's tree, as it does once asked)
                def readAll(): Unit = {
                  val windows = r.apps.map(r.children).find(_.exists(w => r.role(w) == "frame")).getOrElse(Nil)
                  tree = windows.flatMap(w => r.walk(w)).map((n, _) => (r.role(n), r.name(n)))
                }
                readAll()
                while (!tree.exists(_._2 == "Probe button") && !over()) {
                  Thread.sleep(250L)
                  readAll()
                }
              }
              read.createNewFile()
            })
          clean(ran)
        } finally {
          reader.foreach(_.close())
          bus.foreach(_.stop())
        }
        withClue(tree.mkString("\n")) {
          tree should contain(("push button", "Probe button"))
          tree.exists(t => t._1 == "heading" && t._2 == "Probe heading") shouldBe true
          tree.exists(_._1 == "web document") shouldBe true
        }
      }
      "tell what plays in a page and in a player, and say so where a page cannot play one" in {
        val types = List("video/webm", "audio/wav", "video/mp4", "audio/mp4", "audio/ogg", "video/webm;codecs=vp9",
          "video/x-ms-wmv")
        val ran = run(renderer, "canplay", Seq("--canplay=" + types.mkString(","), "--src=about:blank"),
          "until:webpage plays known:60;wait:0.5;quit")
        clean(ran)
        val said = ran.lines.filter(_.contains("webpage canplay ")).map(_.split("webpage canplay ").last.split(' ').toList)
          .map(p => p.head -> (p(1).toBoolean, p(2).toBoolean)).toMap
        // each answered at once, never waiting on the engine (the first question started its asking)
        val took = ran.lines.filter(_.contains("webpage canplay ")).map(_.split(" in ").last.stripSuffix(" ms").trim.toLong)
        // and the engine's own answers, once they are in
        val known = ran.lines.filter(_.contains("webpage plays known ")).map(_.split("webpage plays known ").last.split(' '))
          .map(p => p(0) -> p(1).toBoolean).toMap
        withClue(said.toString + "\n" + known + "\n" + took) {
          said.keySet shouldBe types.toSet
          said("video/webm")._1 shouldBe true
          said("audio/wav")._1 shouldBe true
          took.max should be < 250L
          known.keySet shouldBe types.toSet
          known("video/webm") shouldBe true
          known("audio/wav") shouldBe true
          known("video/webm;codecs=vp9") shouldBe true
          known("video/x-ms-wmv") shouldBe false
        }
        // an MP4 shown in a page: played where the engine says it plays one, else said in words, never loaded
        val mp4 = new File(root, "clip.mp4")
        java.nio.file.Files.write(mp4.toPath, Array[Byte](0, 0, 0, 24, 'f', 't', 'y', 'p', 'm', 'p', '4', '2'))
        val shown = run(renderer, "cannotplay", Seq("--file=" + mp4.getAbsolutePath, "--type=video/mp4"),
          "wait:5;quit")
        clean(shown)
        def problems(ran: QtOnDisplay.Ran): List[String] = ran.lines.filter(_.contains("webpage problem "))
          .map(_.split("webpage problem ").last.split(" on ").head.trim)
        if (said("video/mp4")._1) problems(shown).lastOption.getOrElse("none") shouldBe "none"
        else problems(shown).lastOption shouldBe Some("CannotPlay(video/mp4)")
        // a video no engine plays: said, and its words shown on the theme's ground across the view
        val wmv = new File(root, "clip.wmv")
        java.nio.file.Files.write(wmv.toPath, Array[Byte](0x30, 0x26, 0xb2.toByte, 0x75))
        val refused = run(renderer, "refused", Seq("--file=" + wmv.getAbsolutePath, "--type=video/x-ms-wmv",
          "--canplay=video/x-ms-wmv"), "wait:1;log:looking;wait:1;quit")
        clean(refused)
        problems(refused).lastOption shouldBe Some("CannotPlay(video/x-ms-wmv)")
        val ground = refused.lines.find(_.contains("webpage problem CannotPlay")).get.split(" on ").last.trim
        val looked = run(renderer, "refused-look", Seq("--file=" + wmv.getAbsolutePath, "--type=video/x-ms-wmv"),
          s"shows:120:320:$ground:12:60;quit")
        clean(looked)
        looked.lines.exists(_.contains("[walk] shows ran out")) shouldBe false
      }
    }
  }
}

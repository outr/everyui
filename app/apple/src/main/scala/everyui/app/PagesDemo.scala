package everyui.app

import everyui.async.Task
import everyui.component.{AudioPlayer, Embed, EmbedSite, TextView, WebView}
import everyui.file.{Files, SaveResult}
import everyui.render.{Downloads, Platform}
import everyui.theme.Theme
import everyui.tvos.uiMediaPlays
import everyui.ui

/** Pages and files on an iPhone or an iPad (`demo=pages`), each step logged as `pages <step> ok`, or `pages <step>
  * FAILED` and what came instead; one not heard of in 20 seconds fails.
  *
  *   source    HTML of the app's own (`Files.source`), sandboxed with scripts alone and heard: its script, let run by the
  *             nonce its own policy names, says its height to its parent, an origin of its own, its parent, its storage
  *             and another source all out of its reach
  *   picture   a picture from bytes, its size read
  *   sound     a sound from bytes in a page, which says how long it is (read by ranges)
  *   player    the same in the app's own player, where the app is built with one
  *   released  a picture let go, which then shows nothing
  *   painted   the first page said to have painted no later than it loaded
  *   frame     what a frame inside a page posts to its window, with its origin; not what the page makes up
  *   download  a Blob the page's script downloads, by its name, type and size (`save=download` saves it)
  *   refused   the same in a sandboxed page that may download nothing: never heard
  *   embed     a guest of the example's own in an embed: what it is told said back, its page a secure one whose workers
  *             start, and which reads its own files and no other of the app's
  *   kept      a file fetched once and kept (`Downloads`), listed by its size, and gone again
  *   lost      a save of an address that is not there: failed, with no sheet opened
  *
  * `save=bytes`, `later`, `url` or `stream` opens the system's sheet to save a file that way, and `save=all` each in turn;
  * what it answers is logged (`pages saved bytes as <name>`, `cancelled`, `failed: <why>`), for a hand to check. And the
  * whole screen takes files dragged from another app, each logged as it lands (`pages drop <name> … ok`). */
object PagesDemo {
  private var waiting: List[String] = Nil

  def run(): Unit = {
    ui.backgroundColor := Theme.background()
    val title = new TextView {
      content @= "Pages and files"
      color := Theme.text()
      font.size @= 20.0
    }
    title.position.left @= 16.0
    title.position.top @= 12.0
    ui.children += title
    source()
    picture()
    sound()
    frames()
    downloads()
    if (Platform.embeds()) embed() else Platform.log("pages embed not run: no guest runs here")
    kept()
    Files.dropTarget(ui)(over => Platform.log("pages drop " + (if (over) "over" else "gone")))(files =>
      files.foreach(f => f.bytes.map(b => Platform.log("pages drop " + f.name + " " + f.mime + " " + f.size.toString +
        (if (b.length.toLong == f.size) " ok" else " FAILED read " + b.length.toString))).start()))
    begin("lost")
    Files.saveUrl("/no-such-file.txt", "lost.txt").map {
      case SaveResult.SaveFailed(_) => came("lost", true, "")
      case _ => came("lost", false, "it did not fail")
    }.start()
    val save = Platform.launchArg("save")
    if (save == "all") saves(List("bytes", "later", "url", "stream"))
    else if (save.nonEmpty && save != "download") saves(List(save))
    Platform.after(20.0, () => waiting.foreach(step => Platform.log("pages " + step + " FAILED nothing was heard")))
  }

  private def begin(step: String): Unit = waiting = step :: waiting

  private def came(step: String, good: Boolean, what: String): Unit = if (waiting.contains(step)) {
    waiting = waiting.filterNot(_ == step)
    Platform.log("pages " + step + (if (good) " ok" else " FAILED " + what))
  }

  // each way of saving, the next once the one before is over
  private def saves(ways: List[String]): Unit = ways.headOption.foreach { way =>
    val words = "Saved by everyui's example, " + way + ".\n"
    val task =
      if (way == "later") Files.saveLater("later.txt")(Task.pure(Right(words.getBytes("UTF-8"))))
      else if (way == "url") {
        val source = Files.source(words.getBytes("UTF-8"), "text/plain")
        Files.saveUrl(source, "url.txt").map { result =>
          Files.release(source)
          result
        }
      }
      else if (way == "stream") Files.saveStream("stream.txt")(sink => sink.write(words.getBytes("UTF-8"))
        .flatMap(in => if (in) sink.write("And a second piece.\n".getBytes("UTF-8")) else Task.pure(false))
        .map(in => if (in) Right(()) else Left("a piece was not written")))
      else Files.save(words.getBytes("UTF-8"), "bytes.txt")
    task.map { result =>
      Platform.log("pages saved " + way + (result match {
        case SaveResult.Saved(name) => " as " + name.getOrElse("a name not said")
        case SaveResult.Cancelled => " cancelled"
        case SaveResult.SaveFailed(why) => " failed: " + why
      }))
      saves(ways.drop(1))
    }.start()
  }

  private def page(top: Double, height: Double): WebView = {
    val view = new WebView("pagesBridge")
    view.position.left @= 16.0
    view.position.top @= top
    view.size.width := ui.size.width() - 32.0
    view.size.height @= height
    ui.children += view
    view
  }

  private def source(): Unit = {
    begin("source")
    val other = Files.source("another page's words".getBytes("UTF-8"), "text/plain")
    val html = "<!doctype html><html><head><meta charset=\"utf-8\">" +
      "<meta http-equiv=\"Content-Security-Policy\" content=\"default-src 'none'; script-src 'nonce-demo'; connect-src *\">" +
      "</head><body><p>A page the app made: caf\u00e9</p><script nonce=\"demo\">" +
      "function tried(f) { try { f(); return 'reached'; } catch (e) { return 'kept'; } }" +
      "function say(other) { parent.postMessage({ height: document.documentElement.scrollHeight, origin: self.origin, " +
      "parent: tried(function () { return parent.document.title; }), " +
      "storage: tried(function () { return localStorage.length; }), other: other, " +
      "words: document.querySelector('p').textContent.slice(-4) }, '*'); }" +
      "fetch('" + other + "').then(function () { say('reached'); }, function () { say('kept'); });" +
      "</script></body></html>"
    val view = page(56.0, 120.0)
    view.sandbox @= Some(Set("allow-scripts"))
    view.hearSandboxed(said => came("source", !said.contains("\"height\":0") && said.contains("\"height\":") &&
      said.contains("\"origin\":\"null\"") && said.contains("\"parent\":\"kept\"") && said.contains("\"storage\":\"kept\"") &&
      said.contains("\"other\":\"kept\"") && said.contains("caf\u00e9"), said))
    view.source @= Files.source(html.getBytes("UTF-8"), "text/html")
  }

  private def picture(): Unit = {
    begin("picture")
    val svg = "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"40\" height=\"20\"><rect width=\"40\" height=\"20\" fill=\"#c04040\"/></svg>"
    val shown = Files.source(svg.getBytes("UTF-8"), "image/svg+xml")
    Platform.loadImage(shown, (w, h) => {
      came("picture", w == 40.0 && h == 20.0, w.toString + " by " + h.toString)
      begin("released")
      Files.release(shown)
      Platform.loadImage(shown, (gone, _) => came("released", gone <= 0.0, "it is still " + gone.toString + " wide"))
    })
  }

  private def made(words: String): String = Files.source(("<!doctype html><html><head><meta charset=\"utf-8\"></head>" +
    "<body>" + words + "</body></html>").getBytes("UTF-8"), "text/html")

  // a page whose script makes up a message of another site's before its frame, of an origin of its own, posts one
  private def frames(): Unit = {
    begin("painted")
    begin("frame")
    val view = page(260.0, 60.0)
    view.hearFrames((origin, words) => came("frame", origin == "null" && words == "{\"from\":\"frame\"}", origin + " " + words))
    view.painted.attach(there => if (there) came("painted", true, ""))
    view.source @= made("<p>A page with a frame</p><script>window.dispatchEvent(new MessageEvent('message', " +
      "{ origin: 'https://example.com', data: 'made up', source: window.parent }));</script>" +
      "<iframe sandbox=\"allow-scripts\" srcdoc=\"<script>parent.postMessage({ from: 'frame' }, '*')</script>\"></iframe>")
  }

  private def downloads(): Unit = {
    begin("download")
    val script = "<script>var a = document.createElement('a'); a.href = URL.createObjectURL(new Blob(['twelve bytes'], " +
      "{ type: 'text/plain' })); a.download = 'from a page.txt'; document.body.appendChild(a); " +
      "setTimeout(function () { a.click(); }, 300);</script>"
    val view = page(328.0, 60.0)
    view.onDownload @= Some(d => {
      came("download", d.name == "from a page.txt" && d.mime == "text/plain" && d.size.forall(_ == 12L), d.toString)
      if (Platform.launchArg("save") == "download") d.save()
    })
    view.source @= made("<p>A page that downloads</p>" + script)
    begin("refused")
    val kept = page(396.0, 60.0)
    kept.sandbox @= Some(Set("allow-scripts"))
    kept.onDownload @= Some(_ => came("refused", false, "it was handed over"))
    kept.source @= made("<p>A page that may not</p>" + script)
    Platform.after(6.0, () => came("refused", true, ""))
  }

  private def kept(): Unit = {
    begin("kept")
    val source = Files.source("kept on the device".getBytes("UTF-8"), "text/plain")
    Downloads.fetch(source, "pages demo", "../a file.txt", at => {
      Files.release(source)
      Downloads.list("pages demo", found => Downloads.drop("pages demo", () => Downloads.list("pages demo", left =>
        came("kept", at.nonEmpty && found.length == 1 && found.exists(f => f._2 == 18L) && left.isEmpty,
          at.getOrElse("nothing") + ", " + found.toString + " then " + left.toString))))
    })
  }

  private def embed(): Unit = {
    begin("embed")
    val guest = new Embed("demo", EmbedSite("demo", "everyui-demo/1", "host.html"))
    guest.position.left @= 16.0
    guest.position.top @= 464.0
    guest.size.width := ui.size.width() - 32.0
    guest.size.height @= 60.0
    guest.backgroundColor := Theme.surface()
    guest.hear(said => came("embed", said == "{\"echo\":\"hello \\\"you\\\"\",\"secure\":true,\"worker\":\"works\",\"own\":\"read\"," +
      "\"outside\":\"none\",\"page\":\"kept\"}", said))
    // (pressed, it has the focus, and a keyboard's keys; held, or clicked with the other button, it says where)
    guest.focused.attach(on => Platform.log("pages embed focused " + on.toString))
    guest.secondary.attach(at => Platform.log("pages embed secondary " + at.x.round.toString + " " + at.y.round.toString))
    guest.send("hello \"you\"")
    ui.children += guest
  }

  private def sound(): Unit = {
    val wav = Files.source(silence(2), "audio/wav")
    begin("sound")
    val view = page(192.0, 60.0)
    view.hear(said => if (said.startsWith("length ")) came("sound", said == "length 2", said))
    view.loaded.attach(there => if (there) view.run("(function () { var tries = 0; var timer = setInterval(function () { " +
      "var m = document.querySelector('video, audio'); if (!(m && m.duration > 0) && ++tries < 60) return; " +
      "clearInterval(timer); pagesBridge.postMessage('length ' + (m ? Math.round(m.duration) : 'of nothing')); }, 250); })()"))
    view.source @= wav
    if (uiMediaPlays()) {
      begin("player")
      val player = new AudioPlayer
      ui.children += player
      player.source @= wav
      Platform.after(1.5, () => {
        val seconds = player.duration()
        came("player", seconds > 1.5 && seconds < 2.5, seconds.toString + " s")
      })
    }
  }

  // so many seconds of nothing, as a WAV: one channel of 8 bits at 8000 a second, whose silence is 128
  private def silence(seconds: Int): Array[Byte] = {
    val count = seconds * 8000
    val all = new Array[Byte](44 + count)
    def put(at: Int, words: String): Unit = {
      var i = 0
      while (i < words.length) {
        all(at + i) = words.charAt(i).toInt.toByte
        i += 1
      }
    }
    def number(at: Int, size: Int, value: Int): Unit = {
      var i = 0
      var rest = value
      while (i < size) {
        all(at + i) = (rest % 256).toByte
        rest = rest / 256
        i += 1
      }
    }
    put(0, "RIFF")
    number(4, 4, 36 + count)
    put(8, "WAVEfmt ")
    number(16, 4, 16)
    number(20, 2, 1)
    number(22, 2, 1)
    number(24, 4, 8000)
    number(28, 4, 8000)
    number(32, 2, 1)
    number(34, 2, 8)
    put(36, "data")
    number(40, 4, count)
    var i = 44
    while (i < all.length) {
      all(i) = -128
      i += 1
    }
    all
  }
}

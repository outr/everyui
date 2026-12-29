package everyui.qt

import everyui.component.WebView
import everyui.render.Platform
import everyui.ui

/** `--demo=webpage` (the Qt example only): a WebView filling the window inside a margin of `margin`, on a grey ground,
  * showing `--src=<address>` with a bridge named `pageBridge`, for the checks of a page on Qt (QtWebViewSpec,
  * QtGuestWheelSpec). Before the source: `--sandbox=none` (nothing allowed) or its flags by commas, `--hear=1` to hear a
  * sandboxed page, `--agent=<words>`, `--clear=1`, `--download=hook` (each download logged and saved) or `keep`
  * (logged alone). `--beside=<address>` shows another page in a view of its own beside it, sandboxed with scripts, and the
  * source only once that has loaded (`webpage beside loaded`), for what one view's page can reach of another's
  * (QtWebFramingSpec). `--file=<path>` of `--type=<mime>` shows a file's bytes through `Files.source` in place of `--src`, and
  * `--canplay=<types>` logs `webpage canplay <type> <in a page> <in a player> in <ms>` for each (by commas), answered at
  * once, and `webpage plays known <type> <in a page>` once the engine's own answers are in. Once the page says
  * something with `ready` in it: `--ask=<request>` asks it, and `--run=<script>` runs in it. Logs `webpage up <address>`
  * (or `webpage none` without a web view), `webpage heard <words>`, `webpage frame <origin> <words>`, `webpage answered
  * <reply>` (`none` unanswered), `webpage download <name> <type>`, `webpage problem <problem or none> on <the
  * theme's ground>`, `webpage ground <the theme's ground> painted <painted>` as it starts, and `webpage painted <b>` and
  * `webpage loaded <b>` as they change. */
object WebPageDemo {
  val margin: Double = 20.0

  def run(): Unit = {
    ui.backgroundColor @= everyui.Color.fromHex("#808080")
    val view = new WebView("pageBridge")
    view.position.left @= margin
    view.position.top @= margin
    view.size.width := ui.size.width() - 2 * margin
    view.size.height := ui.size.height() - 2 * margin
    ui.children += view
    def arg(name: String): String = Host.args.getOrElse(name, "")
    arg("sandbox") match {
      case "" => ()
      case "none" => view.sandbox @= Some(Set.empty[String])
      case flags => view.sandbox @= Some(flags.split(',').filter(_.nonEmpty).toSet)
    }
    if (arg("agent").nonEmpty) view.agent @= arg("agent")
    view.clear @= arg("clear") == "1"
    if (arg("download").nonEmpty) view.onDownload @= Some(d => {
      Platform.log("webpage download " + d.name + " " + d.mime)
      if (arg("download") == "hook") d.save()
    })
    var readied = false
    val heard: String => Unit = words => {
      Platform.log("webpage heard " + words)
      if (!readied && words.contains("ready")) {
        readied = true
        if (arg("ask").nonEmpty) view.ask(arg("ask"))(reply => Platform.log("webpage answered " + reply.getOrElse("none")))
        if (arg("run").nonEmpty) view.run(arg("run"))
      }
    }
    if (arg("hear") == "1") view.hearSandboxed(heard) else view.hear(heard)
    view.hearFrames((origin, words) => Platform.log("webpage frame " + origin + " " + words))
    // what the page shows as it comes, and the ground the view is drawn on until it has painted
    Platform.log("webpage ground " + everyui.theme.Theme.background().toHex.stripPrefix("#") + " painted " +
      view.painted().toString)
    view.painted.attach(p => Platform.log("webpage painted " + p.toString))
    view.loaded.attach(l => Platform.log("webpage loaded " + l.toString))
    view.problem.attach(p => Platform.log("webpage problem " + p.map(_.toString).getOrElse("none") + " on " +
      everyui.theme.Theme.background().toHex.stripPrefix("#")))
    // what plays here, in a page and in a player, answered at once; and once the engine's own answers are in, a page's
    // again
    val kinds = arg("canplay").split(',').filter(_.nonEmpty).toList
    kinds.foreach { kind =>
      // (what the answer kept this thread, less what it waited for a CPU, which is the machine's)
      val (asked, waited) = (System.nanoTime(), Progress.waitedHere())
      val inPage = Platform.canPlay(kind, everyui.media.PlayIn.WebView)
      val took = math.max(0L, (System.nanoTime() - asked) / 1000000L - (Progress.waitedHere() - waited))
      Platform.log("webpage canplay " + kind + " " + inPage + " " + Platform.canPlay(kind, everyui.media.PlayIn.VideoView) +
        " in " + took.toString + " ms")
    }
    def known(tries: Int): Unit =
      if (everyui.render.WebGuest.playsKnown) kinds.foreach(kind =>
        Platform.log("webpage plays known " + kind + " " + Platform.canPlay(kind, everyui.media.PlayIn.WebView)))
      else if (tries < 300) Platform.after(0.1, () => known(tries + 1))
    if (kinds.nonEmpty) known(0)
    val address = if (arg("file").nonEmpty)
      everyui.file.Files.source(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(arg("file"))), arg("type"))
    else arg("src")
    if (!Platform.webViews()) Platform.log("webpage none")
    else {
      def up(): Unit = {
        view.source @= address
        Platform.log("webpage up " + address)
      }
      if (arg("beside").isEmpty) up() else {
        val beside = new WebView("besideBridge")
        beside.sandbox @= Some(Set("allow-scripts"))
        beside.position.left := view.position.left() + view.size.width() - 200.0
        beside.position.top @= margin
        beside.size.width @= 200.0
        beside.size.height @= 100.0
        ui.children += beside
        var asked = false
        beside.loaded.attach(l => if (l && !asked) {
          asked = true
          Platform.log("webpage beside loaded")
          up()
        })
        beside.source @= arg("beside")
      }
    }
  }
}

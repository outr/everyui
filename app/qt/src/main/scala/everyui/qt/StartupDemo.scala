package everyui.qt

import everyui.audio.Microphone
import everyui.component.{Container, Embed, ImageView, TextView}
import everyui.markdown.{MarkdownStyle, MarkdownView}
import everyui.render.Platform
import everyui.theme.Theme
import everyui.ui

/** `--demo=startup` (the Qt example only): a first window as a chat app's is at its launch, for the launch probe
  * (QtLaunchSpec, with `--measure=1`): a list of conversations, each a picture, a name and its last line; a
  * conversation's answer in Markdown (MarkdownDemo's document); and whether the microphone records, asked as the window
  * is built, a voice button shown where it does. The pictures are `--pictures=<dir>`'s files (every `.png` and `.jpg`
  * in it, in the order of their names), else the example's own. With `--embed=<seconds>`, a web guest (the airspace
  * demo's site) is shown that long after the window is built, of the program's own running (`QtWalk.waited`), not of
  * the clock; with `--embed=key`, as the key e is pressed, `startup plays known` logged once the web engine has said what
  * it plays, for a check to press it then. Logs `startup built` once the window is made, `startup microphone
  * <true|false> in <ms> ms` and, once Qt Multimedia's own answer is in, `startup microphone known <true|false> after <ms>
  * ms`, and `startup embed shown, plays known <true|false>` as the guest is put in (whether the web engine had been started and asked what it plays).
  * With `--warm=0`, the web engine is not started ahead of the guest (`WebGuest.warmUp`). With `--content=<seconds>`, the
  * app says it will tell when its first content is drawn (`FirstContent.expect`) and tells it that long after the first
  * paint, on the clock as a server's answer, logging `startup content drawn`: as a chat app whose transcript waits for
  * its server, the web engine's start and Qt Multimedia's backend held back until then. */
object StartupDemo {
  def run(): Unit = {
    ui.backgroundColor := Theme.background()
    // `--warm=0`: no web engine until the first guest asks for it
    if (Host.args.get("warm").contains("0")) everyui.render.WebGuest.warmUp = false
    // `--content=<seconds>`: the first content drawn that long after the first paint, as a transcript its server sent
    val content = Host.args.get("content").flatMap(_.toDoubleOption)
    if (content.nonEmpty) everyui.app.FirstContent.expect()
    val dir = Host.args.get("pictures").map(new java.io.File(_)).filter(_.isDirectory)
    val pictures = dir match {
      case Some(d) => Option(d.listFiles()).toList.flatten
        .filter(f => f.getName.endsWith(".png") || f.getName.endsWith(".jpg")).sortBy(_.getName).map("file://" + _.getAbsolutePath)
      case None => List("images/logo.png", "images/icon.png", "images/everyui-mark.png", "images/poster.jpg")
    }
    val rows = if (pictures.isEmpty) 0 else math.max(24, pictures.size)
    val list = new Container
    list.size.width @= 300.0
    list.size.height := ui.size.height()
    list.backgroundColor := Theme.surface()
    (0 until rows).foreach { i =>
      val picture = new ImageView
      picture.sizedByPicture @= false
      picture.size.width @= 40.0
      picture.size.height @= 40.0
      picture.radius @= 20.0
      picture.position.left @= 12.0
      picture.position.top @= 8.0 + i * 52.0
      everyui.image.Image(pictures(i % pictures.size)).map(loaded => picture.image @= loaded).startUnit()
      val name = TextView.bound("Conversation " + (i + 1), 14.0, Theme.text())
      name.font.weight @= everyui.component.types.FontWeight.SemiBold
      name.position.left @= 64.0
      name.position.top @= 8.0 + i * 52.0
      val line = TextView.bound("The last thing said in it, cut short where it runs past the list's edge " + i, 12.0,
        Theme.muted())
      line.maxWidth @= 220.0
      line.maxLines @= 1
      line.position.left @= 64.0
      line.position.top @= 28.0 + i * 52.0
      list.children ++= List(picture, name, line)
    }
    val answer = new MarkdownView(everyui.app.MarkdownDemo.sample, MarkdownStyle.compact, base = "")
    answer.position.left @= 320.0
    answer.position.top @= 16.0
    answer.size.width := math.min(760.0, ui.size.width() - 340.0)
    ui.children ++= List(list, answer)
    // whether the microphone records, as an app asks it to show its voice button
    val asked = System.nanoTime()
    val hears = Microphone.supported
    Platform.log("startup microphone " + hears + " in " + ((System.nanoTime() - asked) / 1000000L).toString + " ms")
    // and Qt Multimedia's own answer, once it is in
    def known(): Unit = if (everyui.render.AudioAccess.known) Platform.log("startup microphone known " +
      Microphone.supported + " after " + ((System.nanoTime() - asked) / 1000000L).toString + " ms")
      else Platform.after(0.02, () => known())
    known()
    if (hears) {
      val voice = TextView.bound("Voice", 14.0, Theme.text())
      voice.position.left := ui.size.width() - 80.0
      voice.position.top @= 16.0
      ui.children += voice
    }
    def show(): Unit = {
      val embed = new Embed("airspace", AirspaceDemo.site)
      embed.position.left @= 320.0
      embed.position.top @= 360.0
      embed.size.width @= 600.0
      embed.size.height @= 300.0
      ui.children += embed
      Platform.log("startup embed shown, plays known " + everyui.render.WebGuest.playsKnown)
    }
    if (Host.args.get("embed").contains("key")) {
      def plays(): Unit = if (everyui.render.WebGuest.playsKnown) Platform.log("startup plays known")
        else Platform.after(0.05, () => plays())
      plays()
      var shown = false
      everyui.focus.Focus.onKeyEvent(e => if (e.name == "e" && !shown) {
        shown = true
        show()
        true
      } else false)
    }
    Host.args.get("embed").flatMap(_.toDoubleOption).foreach { seconds =>
      // `seconds` of the program's own running, not of the clock (QtWalk.waited): a spell in which it did not run (the
      // machine's time given to others, the web engine's warming held up with it) put the guest in by the clock before
      // the engine it was to find ready had answered, and QtLaunchSpec read that as the guest paying for the engine
      val over = QtWalk.waited(seconds, 0.25)
      def look(): Unit = if (!over()) Platform.after(0.25, () => look()) else show()
      look()
    }
    // (on the clock, as a server's answer comes: a client starved of the CPU does not make its server slower, and the
    // backend's own wait for it, `QtDesktop.contentWait`, is on the clock too; from the first paint, which that wait and
    // the engine's start are counted from: from the window built, a machine busy enough painted it later than this, and
    // there was nothing left to hold)
    content.foreach { seconds =>
      def answer(): Unit = Platform.after(seconds, () => {
        Platform.log("startup content drawn")
        everyui.app.FirstContent.drawn()
      })
      if (Host.firstPaint >= 0.0) answer() else Host.onWindow(Ids.FirstPaint, (_, _, _) => answer())
    }
    Platform.log("startup built")
  }
}

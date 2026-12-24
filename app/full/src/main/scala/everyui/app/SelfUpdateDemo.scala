package everyui.app

import everyui.background.{Background, Work}
import everyui.push.{Notice, NoticeTap}
import everyui.render.Platform
import everyui.theme.Theme
import everyui.ui
import everyui.update.{AppUpdate, SelfUpdate, UpdateEvent, UpdateSource, UpdateWhen}

/** The example updating itself (`everyui.update.SelfUpdate`), at `/selfupdate` (SelfUpdateScreen), and
  * `/selfupdate/install` (SelfUpdateInstallScreen), where the "Update ready" notice leads. `demo=selfupdate` opens it, and
  * so does a launch at either path.
  *
  * The update is what the launch names: `update=` a file on the device (`/data/local/tmp/next.apk`, put there by adb) or an
  * address (`http://127.0.0.1:8099/next.apk`, this machine's through `adb reverse`), `size=` its bytes and `sha=` its
  * SHA-256; `when=` unused (the default), asked or now; `wifi=1` only over a network that is not metered; `header=` the
  * value of an Authorization header sent with it. `offer=1` offers it as the app starts (`offer=installer` hands the
  * address to `Platform.installApp` instead, which always asks), and `busy=1` has the app
  * say it is busy until the button lets go. `sync=` runs the twenty second work so many seconds on. ExampleBackground
  * hears what becomes of it (`onUpdate`) and posts the notices. */
object SelfUpdateDemo extends everyui.app.screen.ScreenManager {
  lazy val main: SelfUpdateScreen = new SelfUpdateScreen
  lazy val installing: SelfUpdateInstallScreen = new SelfUpdateInstallScreen

  /** The update the launch names, or None. */
  def update: Option[AppUpdate] = {
    val at = Platform.launchArg("update")
    val header = Platform.launchArg("header")
    if (at.isEmpty) None
    else {
      val source =
        if (at.contains("://"))
          UpdateSource.FromAddress(at, if (header.isEmpty) Map.empty else Map("Authorization" -> header))
        else UpdateSource.FromPath(at)
      val when = Platform.launchArg("when") match {
        case "now" => UpdateWhen.RightAway
        case "asked" => UpdateWhen.WhenAsked
        case _ => UpdateWhen.WhenUnused
      }
      Some(AppUpdate(source, Platform.launchArg("size").toLongOption.getOrElse(0L), Platform.launchArg("sha"), when,
        unmetered = Platform.launchArg("wifi") == "1"))
    }
  }

  /** The launch's update offered; what came of it, in words. */
  def offer(): String = update match {
    case None => "The launch names no update (update=, size=, sha=)"
    case Some(u) => SelfUpdate.offer(u).map(why => "Refused: " + why.toString).getOrElse("Offered")
  }

  /** What an app says of its update with nobody looking at it (ExampleBackground.onUpdate). */
  def heard(event: UpdateEvent): Unit = event match {
    case UpdateEvent.UpdateNeedsPerson =>
      say("Update ready", "Tap to install it", "/selfupdate/install")
    case UpdateEvent.UpdateDone(from) =>
      if (from.asked && !from.returned) say("Updated", "From " + from.fromName + " to " + from.toName, "/selfupdate")
    case UpdateEvent.UpdateRefused(why) =>
      Platform.log("example update: refused, " + why.toString)
    case UpdateEvent.UpdateReady => ()
  }

  private def say(title: String, body: String, path: String): Unit =
    Platform.showNotice(Notice(title, body, tag = "selfupdate", onlyWhenHidden = false,
      tap = Some(NoticeTap.OpenApp(path))), () => ())

  def run(): Unit = {
    ui.backgroundColor := Theme.background()
    Background.register(ExampleBackground)
    if (Platform.launchArg("busy") == "1") main.hold()
    run(main, installing)
    Platform.launchArg("sync").toDoubleOption.foreach(s => Work.once("example.sync", data = Map("for" -> "the update"), delay = s))
    if (Platform.launchArg("offer") == "1") Platform.after(1.0, () => Platform.log("example update: " + offer()))
    if (Platform.launchArg("offer") == "installer") Platform.after(1.0, () => Platform.installApp(Platform.launchArg("update"),
      _ => (), failed => Platform.log("example installer: " + failed.getOrElse("Android has it"))))
  }
}

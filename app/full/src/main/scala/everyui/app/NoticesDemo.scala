package everyui.app

import everyui.background.Background
import everyui.push.{Notice, NoticeAction, NoticeImportance, NoticeTap}
import everyui.render.Platform
import everyui.theme.Theme
import everyui.ui

/** The app's own notices with an importance and buttons (`Notice.importance`, `Notice.actions`), at `/notices`
  * (NoticesScreen), and `/notices/opened` (NoticesOpenedScreen), where a notice's Open lands. `demo=notices` opens it,
  * and so does a launch at either path; with `post=1` the four notices are shown at once (a check's: the permission
  * given beforehand), else by the screen's button. ExampleBackground hears a notice's Pause (`onNoticeAction`). */
object NoticesDemo extends everyui.app.screen.ScreenManager {
  lazy val main: NoticesScreen = new NoticesScreen
  lazy val opened: NoticesOpenedScreen = new NoticesOpenedScreen

  /** The four: one of each importance, the High one with an Open and a Pause. */
  def post(): Unit = {
    List(
      Notice("Default notice", "As loud as the device's notifications", tag = "n-default", onlyWhenHidden = false),
      Notice("Quiet notice", "No sound", tag = "n-low", onlyWhenHidden = false, importance = NoticeImportance.Low),
      Notice("Silent notice", "Folded away", tag = "n-min", onlyWhenHidden = false, importance = NoticeImportance.Min),
      Notice("Urgent notice", "Stays until answered", tag = "n-high", onlyWhenHidden = false,
        importance = NoticeImportance.High, actions = Vector(
          NoticeAction("Open", NoticeTap.OpenApp("/notices/opened")),
          NoticeAction("Pause", NoticeTap.RunAction("pause", Map("n" -> "2")))))
    ).foreach(n => Platform.showNotice(n, () => Platform.log("notices: " + n.tag + " clicked")))
    Platform.log("notices: posted")
  }

  def run(): Unit = {
    ui.backgroundColor := Theme.background()
    // as the app starts: its BackgroundApp heard (a web page opened for a notice's action runs it now)
    Background.register(ExampleBackground)
    run(main, opened)
    if (Platform.launchArg("post") == "1") Platform.after(1.0, () => post())
  }
}

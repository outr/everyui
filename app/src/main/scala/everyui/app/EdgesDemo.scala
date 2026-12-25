package everyui.app

import everyui.app.screen.ScreenManager
import everyui.render.Platform
import everyui.theme.Theme
import everyui.{Color, Gradient, ui}
import reactify.*

/** What is behind a phone's bars (`demo=edges`): a picture with washes over it, which goes on behind the status and
  * navigation bars and round a cutout to the window's edge, while the screen's words, its line along the foot and the
  * box run past its edge stay inside the bars. Next goes to a screen with washes and no picture, one with neither
  * (behind the bars the theme's background), and one of a black of its own over everything, as a player's (the same).
  * Dialog puts one up, whose dimming is behind the bars while it is. `start=` names the first: picture, washes, plain or
  * black. On anything but a phone or a tablet the picture is the window's as it always was. */
object EdgesDemo extends ScreenManager {
  private val dimming = List(
    Gradient(180.0, Color.fromHex("#02041b").withAlpha(0.45), Color.fromHex("#0a1322").withAlpha(0.45)),
    Gradient(180.0, Color.fromHex("#02041b").withAlpha(0.0), Color.fromHex("#02041b").withAlpha(0.87)))

  lazy val picture: EdgesScreen = new EdgesScreen("picture", true, dimming, None, () => show(washed).startUnit())
  lazy val washed: EdgesScreen = new EdgesScreen("washes", false, dimming, None, () => show(plain).startUnit())
  lazy val plain: EdgesScreen = new EdgesScreen("plain", false, Nil, None, () => show(black).startUnit())
  lazy val black: EdgesScreen = new EdgesScreen("black", true, dimming, Some(Color.Black), () => show(picture).startUnit())

  def run(): Unit = {
    ui.backgroundColor := Theme.background()
    val start = Platform.launchArg("start")
    val first = if (start == "washes") washed else if (start == "plain") plain else if (start == "black") black else picture
    run(first)
  }
}

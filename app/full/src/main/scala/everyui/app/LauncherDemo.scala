package everyui.app

import everyui.app.screen.ScreenManager
import everyui.theme.Theme
import everyui.ui

/** The app on Android's launcher (LauncherShortcuts, Tiles), at `/launcher` (LauncherScreen): shortcuts for three
  * personas and a quick settings tile, each of which opens the app at `/launcher/<id>` (LauncherOpenedScreen), with it
  * open or closed. `demo=launcher` opens it, and so does a launch at either path. */
object LauncherDemo extends ScreenManager {
  lazy val main: LauncherScreen = new LauncherScreen
  lazy val opened: LauncherOpenedScreen = new LauncherOpenedScreen

  def run(): Unit = {
    ui.backgroundColor := Theme.background()
    run(main, opened)
  }
}

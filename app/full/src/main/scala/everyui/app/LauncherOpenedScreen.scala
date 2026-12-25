package everyui.app

import everyui.app.screen.{ScreenManager, UIScreen}
import everyui.async.Task
import everyui.component.{Button, Column, Component, TextView}
import everyui.net.*
import everyui.render.Platform
import everyui.theme.Theme
import reactify.*

/** Where a shortcut or the tile of the launcher demo opens the app (LauncherDemo), at `/launcher/<id>`: whose it is,
  * and the way back to the demo. */
class LauncherOpenedScreen extends UIScreen {
  override def manager: ScreenManager = LauncherDemo
  override def title: String = "A short chat"
  override def path: URLPath = path"/launcher/opened"
  override def pattern: Option[String] = Some("/launcher/:id")

  private val shown = Var("")
  private val words = new TextView {
    content := shown()
    font.size @= 22.0
    color := Theme.text()
  }
  private val back = new Button("Back to the demo", () => { manager.go("/launcher"); () })

  override def defaultFocus(): Component = back

  override def createUI(): Task[Unit] = Task {
    container.children += Column(12.0, padding = 16.0)(words, back)
  }

  override protected def activate(): Task[Unit] = super.activate().map { _ =>
    shown @= "A short chat: " + parameter("id").getOrElse("")
    Platform.log("launcher: opened at " + Platform.path())
  }
}

package everyui.app

import everyui.app.screen.{ScreenManager, UIScreen}
import everyui.async.Task
import everyui.component.{Button, ButtonStyle, Column, Component, TextView}
import everyui.net.*
import everyui.render.Platform
import everyui.theme.Theme

/** Where a notice's Open lands (NoticesDemo), at `/notices/opened`: says so, with the way back. */
class NoticesOpenedScreen extends UIScreen {
  override def manager: ScreenManager = NoticesDemo
  override def title: String = "Opened from a notice"
  override def path: URLPath = path"/notices/opened"

  private val back = new Button("Back to the notices", () => { manager.go("/notices"); () }, ButtonStyle.Filled)

  override def defaultFocus(): Component = back

  override def createUI(): Task[Unit] = Task {
    container.children += Column(12.0, padding = 16.0)(TextView("Opened from a notice", 22.0),
      TextView("The notice's Open brought the app here, at /notices/opened.", 14.0, Theme.muted()), back)
  }

  override protected def activate(): Task[Unit] = super.activate().map { _ =>
    Platform.log("notices: opened at " + Platform.path())
  }
}

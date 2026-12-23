package everyui.app

import everyui.app.screen.{ScreenManager, UIScreen}
import everyui.async.Task
import everyui.component.{Button, ButtonStyle, Column, Component, TextView}
import everyui.net.*
import everyui.render.Platform
import everyui.theme.Theme

/** The notices demo's own screen (NoticesDemo), at `/notices`: the notices' permission asked for, the four shown, and
  * one drawn by the app with the questions beside it. */
class NoticesScreen extends UIScreen {
  override def manager: ScreenManager = NoticesDemo
  override def title: String = "Notices"
  override def path: URLPath = path"/notices"

  private val show = new Button("Show the notices", () => {
    Platform.askNotificationPermission()
    NoticesDemo.post()
  }, ButtonStyle.Filled)

  private val gathered = new Button("Show one drawn by the app", () => {
    Platform.askNotificationPermission()
    NoticesDemo.gathered()
  }, ButtonStyle.Outlined)

  override def defaultFocus(): Component = show

  override def createUI(): Task[Unit] = Task {
    container.children += Column(12.0, padding = 16.0)(TextView("Notices", 22.0),
      TextView("A default, a quiet, a silent and an urgent notice; the urgent one with Open and Pause.", 14.0,
        Theme.muted()), show, gathered)
  }
}

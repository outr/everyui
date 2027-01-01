package everyui.app

import everyui.app.screen.{ScreenManager, UIScreen}
import everyui.async.Task
import everyui.component.{Button, ButtonStyle, Column, Component, TextView}
import everyui.net.*
import everyui.render.Platform

/** Where a press on one of PhoneNoticesDemo's notifications lands, at `/notices/opened`, with the way back. */
class PhoneNoticesOpenedScreen extends UIScreen {
  override def manager: ScreenManager = PhoneNoticesDemo
  override def title: String = "Opened from a notification"
  override def path: URLPath = path"/notices/opened"

  private val back = new Button("Back to the notifications", () => { manager.go("/notices"); () }, ButtonStyle.Filled)

  override def defaultFocus(): Component = back

  override def createUI(): Task[Unit] = Task {
    container.children += Column(12.0, padding = 16.0)(TextView("Opened from a notification", 22.0), back)
  }

  override protected def activate(): Task[Unit] = super.activate().map { _ =>
    Platform.log("notices: opened at " + Platform.path())
  }
}

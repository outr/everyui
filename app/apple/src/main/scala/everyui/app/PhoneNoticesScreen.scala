package everyui.app

import everyui.app.screen.{ScreenManager, UIScreen}
import everyui.async.Task
import everyui.component.{Button, ButtonStyle, Column, Component, TextView}
import everyui.net.*
import everyui.render.Platform
import everyui.theme.Theme

/** PhoneNoticesDemo's own screen, at `/notices`: a button for each of its notifications. */
class PhoneNoticesScreen extends UIScreen {
  override def manager: ScreenManager = PhoneNoticesDemo
  override def title: String = "Notifications"
  override def path: URLPath = path"/notices"

  private var unread = 0
  private val allow = new Button("Allow notifications", () => Platform.askNotificationPermission(), ButtonStyle.Filled)

  override def defaultFocus(): Component = allow

  override def createUI(): Task[Unit] = Task {
    container.children += Column(12.0, padding = 16.0)(TextView("Notifications", 22.0),
      TextView("The message and the approval come five seconds later: lock the phone meanwhile.", 14.0, Theme.muted()),
      allow,
      new Button("Subscribe", () => PhoneNoticesDemo.subscribe()),
      new Button("A message", () => PhoneNoticesDemo.message()),
      new Button("An approval", () => PhoneNoticesDemo.approval()),
      new Button("A notice of the app's own", () => PhoneNoticesDemo.notice()),
      new Button("Close them", () => PhoneNoticesDemo.closed()),
      new Button("One more unread", () => count(unread + 1)),
      new Button("All read", () => count(0)))
  }

  private def count(n: Int): Unit = {
    unread = n
    Platform.setBadge(n)
  }
}

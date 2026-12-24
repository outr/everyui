package everyui.app

import everyui.app.screen.{ScreenManager, UIScreen}
import everyui.async.Task
import everyui.component.{Button, ButtonStyle, Column, Component, TextView}
import everyui.net.*
import everyui.render.Platform
import everyui.theme.Theme
import everyui.update.SelfUpdate

/** Where the example's "Update ready" notice leads (SelfUpdateDemo), at `/selfupdate/install`: the update installed as
  * it opens, with Android's question over it where it asks one. */
class SelfUpdateInstallScreen extends UIScreen {
  override def manager: ScreenManager = SelfUpdateDemo
  override def title: String = "Installing the update"
  override def path: URLPath = path"/selfupdate/install"

  private val back = new Button("Back to the demo", () => { manager.go("/selfupdate"); () }, ButtonStyle.Filled)

  override def defaultFocus(): Component = back

  override def createUI(): Task[Unit] = Task {
    container.children += Column(12.0, padding = 16.0)(TextView("Installing the update", 22.0),
      TextView("The notice brought the app here.", 14.0, Theme.muted()), back)
  }

  override protected def activate(): Task[Unit] = super.activate().map { _ =>
    Platform.log("example update: from the notice, " + (if (SelfUpdate.install()) "installing" else "there is none"))
  }
}

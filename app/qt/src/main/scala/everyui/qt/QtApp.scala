package everyui.qt

import everyui.window.Relaunch

/** The example app on the Qt backend: `everyui.app.main` in a window (see [[QtDesktop]] for the options); with
  * `--demo=tray`, the tray, and with `--demo=windows`, its windows (the desktop example's `TrayDemo` and
  * `WindowsDemo`). Every other demo is an app by itself (`Relaunch.Independent`), so that the build's checks, which
  * launch it side by side, never hand themselves to another. */
object QtApp {
  def main(args: Array[String]): Unit = {
    val windows = args.contains("--demo=windows")
    QtDesktop.launch(args, "EveryUI", "images/everyui-mark.png",
      relaunch = if (windows) Relaunch.NewWindow else Relaunch.Independent)(() =>
      if (windows) everyui.desktop.WindowsDemo.run()
      else if (args.contains("--demo=tray")) everyui.desktop.TrayDemo.run() else everyui.app.main())
  }
}

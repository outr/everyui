package everyui.desktop

import everyui.window.Relaunch

/** The example app on the desktop: `everyui.app.main` in a window (see [[Desktop]] for the options); with
  * `--demo=tray`, the tray (`TrayDemo`); with `--demo=windows`, its windows (`WindowsDemo`). Every other demo is an app
  * by itself (`Relaunch.Independent`), so that the build's checks, which launch it side by side, never hand themselves
  * to another. */
object DesktopApp {
  def main(args: Array[String]): Unit = {
    val windows = args.contains("--demo=windows")
    Desktop.launch(args, "EveryUI", "images/everyui-mark.png",
      relaunch = if (windows) Relaunch.NewWindow else Relaunch.Independent)(() =>
      if (windows) WindowsDemo.run() else if (args.contains("--demo=tray")) TrayDemo.run() else everyui.app.main())
  }
}

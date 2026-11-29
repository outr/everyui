package everyui.qt

/** The example app on the Qt backend: `everyui.app.main` in a window (see [[QtDesktop]] for the options); with
  * `--demo=tray`, the tray (the desktop example's `TrayDemo`). */
object QtApp {
  def main(args: Array[String]): Unit =
    QtDesktop.launch(args, "EveryUI", "images/everyui-mark.png")(() =>
      if (args.contains("--demo=tray")) everyui.desktop.TrayDemo.run() else everyui.app.main())
}

package everyui.qt

/** The example app on the Qt backend: `everyui.app.main` in a window (see [[QtDesktop]] for the options). */
object QtApp {
  def main(args: Array[String]): Unit =
    QtDesktop.launch(args, "EveryUI", "images/everyui-mark.png")(() => everyui.app.main())
}

package everyui.qt

import everyui.window.Relaunch

/** The example app on the Qt backend: `everyui.app.main` in a window (see [[QtDesktop]] for the options); with
  * `--demo=tray`, the tray, and with `--demo=windows`, its windows (the desktop example's `TrayDemo` and
  * `WindowsDemo`; a launch again opens a new window in the running app, or with `--relaunch=raise` raises the one in
  * front); with `--demo=airspace`, a web guest under the overlays (`AirspaceDemo`, the Qt example's own); with
  * `--demo=input`, what a person does at the window (`InputDemo`, the Qt example's own); with `--demo=access`, what a
  * screen reader reads of a window (`AccessDemo`, the Qt example's own); with `--demo=webfile`, bytes shown in a
  * WebView through `Files.source` (`WebFileDemo`); with `--demo=webauth`, a page's security key put to the person in
  * EveryUI's dialog (`WebAuthDemo`); with `--demo=signin`, a sign-in at a site finished by itself at
  * its last address (`SignInDemo`); with `--demo=webpage`, a page in a WebView (`WebPageDemo`); with `--demo=webgrow`,
  * a WebView growing to its page's height in a scroll (`WebGrowDemo`); with `--demo=seethrough`, web guests on
  * translucent grounds over boxes of the app's own (`SeeThroughDemo`); with `--demo=call`, a
  * call (`CallDemo`); with `--demo=exit`, players made and the app ended one of the ways an app ends (`ExitDemo`, the Qt
  * example's own); with `--demo=emoji`, a colour emoji drawn large and what came of each face in its fonts/
  * (`EmojiDemo`); with `--demo=startup`, a first window as a chat app's is at launch, for the launch probe (`StartupDemo`, the
  * Qt example's own); with `--demo=tips`, a rail's rich tips and a plain one (`TipsDemo`, the Qt example's own); with `--demo=wheel`,
  * scrolls sideways inside a page that scrolls down (`WheelDemo`, the Qt example's own); with `--demo=grow`,
  * boxes of lines growing to their most (`GrowDemo`, the Qt example's own); with `--demo=streamedlist`, a Markdown list
  * streamed into a chat's bubble (`StreamedListDemo`, the Qt example's own); with `--demo=plays`, files played to their
  * end beside what `Platform.canPlay` says of them (`PlaysDemo`, the Qt example's own); with `--demo=putback`,
  * controls taken out of the window and put back (`PutBackDemo`, the Qt example's own); with `--demo=suggest`, a rich
  * composer's suggestion taken by Right after each way its focus moves (`SuggestDemo`, the Qt example's own); with
  * `--demo=echo`, the microphone with its echo cancelled (`EchoDemo`, the Qt example's own). Every other demo is an app
  * by itself (`Relaunch.Independent`), so that the build's checks, which launch it side by side, never hand themselves
  * to another. */
object QtApp {
  // the CPU time this thread has had, in milliseconds, as Linux counts it (0 elsewhere)
  private def worked(): Double =
    try new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("/proc/thread-self/schedstat")), "UTF-8")
      .split(' ').head.toDouble / 1000000.0
    catch { case _: Throwable => 0.0 }

  def main(args: Array[String]): Unit = {
    everyui.app.ScrollFeelDemo.worked = () => worked()
    val windows = args.contains("--demo=windows")
    val tray = args.contains("--demo=tray")
    // the airspace check run as a person's launch (`--auto=1`): chosen the primary as the app is, by its lock
    val elected = windows || (args.contains("--demo=airspace") && args.contains("--auto=1"))
    QtDesktop.launch(args, "EveryUI", "images/everyui-mark.png",
      relaunch = if (!elected) Relaunch.Independent else if (args.contains("--relaunch=raise")) Relaunch.Raise
        else Relaunch.NewWindow,
      setup = () => if (windows) everyui.desktop.WindowsDemo.setup() else if (tray) everyui.desktop.TrayDemo.run())(() =>
      if (windows) everyui.desktop.WindowsDemo.run()
      else if (tray) ()
      else if (args.contains("--demo=airspace")) AirspaceDemo.run()
      else if (args.contains("--demo=input")) InputDemo.run()
      else if (args.contains("--demo=access")) AccessDemo.run()
      else if (args.contains("--demo=webfile")) WebFileDemo.run()
      else if (args.contains("--demo=webpage")) WebPageDemo.run()
      else if (args.contains("--demo=webgrow")) WebGrowDemo.run()
      else if (args.contains("--demo=seethrough")) SeeThroughDemo.run()
      else if (args.contains("--demo=exit")) ExitDemo.run()
      else if (args.contains("--demo=webauth")) WebAuthDemo.run()
      else if (args.contains("--demo=signin")) SignInDemo.run()
      else if (args.contains("--demo=call")) CallDemo.run()
      else if (args.contains("--demo=emoji")) EmojiDemo.run()
      else if (args.contains("--demo=startup")) StartupDemo.run()
      else if (args.contains("--demo=tips")) TipsDemo.run()
      else if (args.contains("--demo=wheel")) WheelDemo.run()
      else if (args.contains("--demo=grow")) GrowDemo.run()
      else if (args.contains("--demo=streamedlist")) StreamedListDemo.run()
      else if (args.contains("--demo=plays")) PlaysDemo.run()
      else if (args.contains("--demo=putback")) PutBackDemo.run()
      else if (args.contains("--demo=suggest")) SuggestDemo.run()
      else if (args.contains("--demo=echo")) EchoDemo.run()
      else everyui.app.main())
  }
}

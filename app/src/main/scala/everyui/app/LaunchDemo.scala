package everyui.app

import everyui.{SettingsPage, SystemSettings, ui}
import everyui.apps.Apps
import everyui.component.TextView
import everyui.render.Platform

/** What the app was launched with, and each launch that reaches it once it runs (`Platform.onLaunch`): logged
  * ("[ui] launch: start open=…", "[ui] launch: later open=…") and written on the screen, with `launchArg("open")` as it
  * reads after each. On a Roku, ECP's `/launch/dev?open=…` to the running channel or to one suspended (Instant Resume)
  * is a later launch, as is `/input?open=…`; on Android, `am start --es open …` to the running activity. With
  * `component=<name>` one of the app's own components turned on, or off with `on=0` (`Apps.component`), at the start or by
  * a later launch, and `defaults=1` the system's page of default apps opened: each logged. */
object LaunchDemo {
  private val words = new TextView

  def run(): Unit = {
    words.position.left @= 40.0
    words.position.top @= 40.0
    ui.children += words
    show("start open=" + Platform.launchArg("open") + " contentId=" + Platform.launchArg("contentId") +
      " debugBuild=" + Platform.debugBuild)
    asked()
    Platform.onLaunch { params =>
      show("later " + params.toList.sortBy(_._1).map(p => p._1 + "=" + p._2).mkString(" ") +
        " | launchArg open=" + Platform.launchArg("open"))
      asked()
    }
  }

  private def asked(): Unit = {
    val name = Platform.launchArg("component")
    val on = Platform.launchArg("on") != "0"
    if (name.nonEmpty) show("component " + name + (if (on) " on: " else " off: ") + Apps.component(name, on))
    if (Platform.launchArg("defaults") == "1")
      SystemSettings.open(SettingsPage.DefaultApps).map(opened => show("default apps opened: " + opened)).start()
  }

  private def show(line: String): Unit = {
    words.content @= line
    Platform.log("launch: " + line)
  }
}

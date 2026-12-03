package everyui.activity

import android.app.NotificationManager
import android.os.{Handler, Looper}
import everyui.render.Platform

/** For a check (tools/check.sh's notices on the emulator): with `--es tap <label>`, a few seconds after the app starts
  * the button of that label on its urgent notice (`demo=notices`, tag n-high) is tapped as the system taps it, by
  * sending the button's own PendingIntent; said on the log ("notices: tapped Pause", or why not). */
object NoticeTaps {
  def whenAsked(activity: android.app.Activity): Unit =
    Option(activity.getIntent).flatMap(i => Option(i.getStringExtra("tap"))).filter(_.nonEmpty).foreach { label =>
      new Handler(Looper.getMainLooper).postDelayed(() => tap(activity, label), 4000L)
    }

  private def tap(activity: android.app.Activity, label: String): Unit = {
    val shown = activity.getSystemService(classOf[NotificationManager]).getActiveNotifications.toList
    shown.find(_.getTag == "tag:n-high").flatMap(n => Option(n.getNotification.actions).toList.flatten
      .find(a => String.valueOf(a.title) == label)) match {
      case Some(a) =>
        a.actionIntent.send()
        Platform.log("notices: tapped " + label)
      case None => Platform.log("notices: no " + label + " to tap among " + shown.map(_.getTag).mkString(" "))
    }
  }
}

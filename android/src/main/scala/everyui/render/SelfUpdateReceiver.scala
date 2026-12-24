package everyui.render

import android.content.{BroadcastReceiver, Context, Intent}

/** Where Android answers the app's update of itself (`SelfUpdateAccess`), the app open or closed, and the new version of
  * it where the old one ended as it went in: done, refused, or the person is to be asked. sbt-everyui declares it where
  * the build turns that on (`everyuiSelfUpdate`), for this app alone (not exported): Android sends its answers by the
  * PendingIntent it was handed, so no other app can have one started here. */
class SelfUpdateReceiver extends BroadcastReceiver {
  override def onReceive(context: Context, intent: Intent): Unit = if (intent != null) {
    val pending = goAsync()
    SelfUpdateAccess.answered(context, intent, () => pending.finish())
  }
}

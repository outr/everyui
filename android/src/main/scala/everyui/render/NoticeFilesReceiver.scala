package everyui.render

import android.content.{BroadcastReceiver, Context, Intent}

/** Where Android says a notification with pictures was dismissed (its delete intent: swiped away, or cleared with the
  * rest), so the files it showed are deleted (`NoticeFiles.letGo`), and where one of a group was, so the group's head
  * goes with the last of it (`NoticeGroups.left`). sbt-everyui declares it, not exported, beside
  * `PushService`. */
class NoticeFilesReceiver extends BroadcastReceiver {
  override def onReceive(context: Context, intent: Intent): Unit = {
    try NoticeFiles.letGo(context, intent)
    catch { case t: Throwable => android.util.Log.w("everyui", "notice: pictures not deleted: " + t) }
    try NoticeGroups.left(context, intent)
    catch { case t: Throwable => android.util.Log.w("everyui", "notice: a group's head not taken away: " + t) }
  }
}

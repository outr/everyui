package everyui.render

import android.app.Notification
import android.content.Context
import everyui.Color
import everyui.font.MaterialIcon
import everyui.push.{NoticeImportance, NoticeVisibility}

/** What a locked screen shows of a notification set on it (`NoticeVisibility`, by `NoticeLock`'s rules): its level,
  * and for a private one a public version with its public words, else the app's name and "New notification", never the
  * notification's own. A push's and a notice's alike. */
private[render] object NoticeCover {
  def apply(context: Context, builder: Notification.Builder, visibility: Option[NoticeVisibility], channel: String,
            importance: NoticeImportance, icon: Option[MaterialIcon], color: Option[Color]): Unit = {
    NoticeLock.level(visibility).foreach(v => builder.setVisibility(v))
    NoticeLock.publicVersion(visibility, context.getPackageManager.getApplicationLabel(context.getApplicationInfo).toString,
      PushCopy.word("push.newNotification")).foreach { (title, body) =>
      val shown = NoticeChannels.builder(context, channel, importance)
        .setSmallIcon(NoticeIcon.small(context, icon))
        .setContentTitle(title)
      if (body.nonEmpty) shown.setContentText(body)
      color.foreach(c => shown.setColor(NoticeIcon.argb(c)))
      builder.setPublicVersion(shown.build())
    }
  }
}

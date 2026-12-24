package everyui.render

import android.app.{Notification, PendingIntent}
import android.content.{Context, Intent}
import android.graphics.drawable.Icon
import android.os.Build
import everyui.push.{NoticeAction, NoticeTap}

/** A notice's buttons (`NoticeAction`), one of the app's own (`Notices`) or an ongoing one (`OngoingNotices`), put on its
  * notification. One that opens the app is its launch with the path; one that runs an action an explicit broadcast to
  * `BackgroundReceiver`, and so is a reply, whose intent alone may be written into (`NoticeReply`). One that requires an
  * unlock waits for it from Android 12; before, it opens the app, which the lock screen guards, and the action runs there
  * (`BackgroundAccess.unlocked`), a reply opening the app alone. */
private[render] object NoticeButtons {
  /** `actions` put on `builder`, of the notice the app knows by `name` and Android as `at`, whose own tap is `opens`.
    * `standing` for a notice no button takes away, whatever it says (`NoticeAction.stays`); `mark` who is signed in as it
    * is posted, for whom alone its actions run ("" for anyone). */
  def add(context: Context, builder: Notification.Builder, actions: Vector[NoticeAction], opens: Option[NoticeTap],
          name: String, at: (String, Int), standing: Boolean, mark: String): Unit = {
    val icon = NoticeIcon.of(context)
    actions.zipWithIndex.foreach { (a, i) =>
      val unlocking = a.opensToUnlock(Build.VERSION.SDK_INT)
      val typed = a.takesText && !unlocking && NoticeReply.supported
      val stays = standing || a.stays
      val does = if (typed) a.tap else a.plain(opens)
      val how = if (typed) "reply" else if (unlocking) "unlock " + path(opens) else "press"
      val said = NoticeButtonRules.said(does, how, stays, mark)
      val code = OngoingNotices.code(at._1, i + 1, said)
      val identifier = NoticeButtonRules.identifier(at._1, i + 1, said)
      val cancel = if (stays) None else Some(at._1)
      val chosen = does match {
        // not taken away as it is heard: Android spins on it until it is answered
        case NoticeTap.RunAction(action, args) if typed =>
          PendingIntent.getBroadcast(context, code, OngoingNotices.heard(context, BackgroundAccess.noticeIntent, name,
            action, args, None, identifier, mark)
            .putExtra(BackgroundAccess.replyTagExtra, at._1)
            .putExtra(BackgroundAccess.replyIdExtra, at._2)
            .putExtra(BackgroundAccess.staysExtra, stays), NoticeReply.flags)
        case NoticeTap.RunAction(action, args) if unlocking =>
          PendingIntent.getActivity(context, code, toUnlock(context, name, action, args, opens, cancel, identifier, mark),
            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT)
        case _ => OngoingNotices.pending(context, name, does, code, cancel, identifier, mark)
      }
      val button = new Notification.Action.Builder(Icon.createWithResource(context, icon), a.label, chosen)
      if (typed) button.addRemoteInput(NoticeReply.field(a.hint, a.label))
      if (a.requiresUnlock && Build.VERSION.SDK_INT >= 31) button.setAuthenticationRequired(true)
      builder.addAction(button.build())
    }
  }

  // the app opened, where the notice itself opens it, to run the action there
  private def toUnlock(context: Context, name: String, action: String, args: Map[String, String],
                       opens: Option[NoticeTap], cancel: Option[String], identifier: String, mark: String): Intent =
    OngoingNotices.opening(context, path(opens), cancel, identifier)
      .putExtra(BackgroundAccess.unlockedExtra, true)
      .putExtra(BackgroundAccess.noticeExtra, name)
      .putExtra(BackgroundAccess.actionExtra, action)
      .putExtra(BackgroundAccess.argsExtra, BackgroundAccess.bundle(args))
      .putExtra(BackgroundAccess.forExtra, mark)

  private def path(opens: Option[NoticeTap]): String = opens match {
    case Some(NoticeTap.OpenApp(p)) => p
    case _ => ""
  }
}

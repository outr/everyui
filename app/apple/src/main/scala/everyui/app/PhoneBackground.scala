package everyui.app

import everyui.async.Task
import everyui.background.BackgroundApp
import everyui.push.{DataPushNotice, PushAction, PushMessage, ReplyOutcome}
import everyui.render.Platform

/** What PhoneNoticesDemo's notifications run with the app away: each logged, a reply of "no" answered as not sent, and a
  * data push shown in words of the app's own. */
object PhoneBackground extends BackgroundApp {
  override def onPushAction(action: PushAction): Task[Unit] =
    Task(Platform.log("notices: " + action.id + " of " + action.message.tag.getOrElse("")))

  override def onPushReply(action: PushAction): Task[ReplyOutcome] = Task {
    val words = action.text.getOrElse("")
    Platform.log("notices: reply " + words)
    if (words == "no") ReplyOutcome.ReplyFailed() else ReplyOutcome.ReplyClosed
  }

  override def onNoticeAction(notice: String, action: String, args: Map[String, String]): Task[Unit] =
    Task(Platform.log("notices: " + action + " of " + notice + " n=" + args.getOrElse("n", "")))

  override def onPushNotice(data: Map[String, String]): Task[DataPushNotice] =
    Task(DataPushNotice.NoticeOf(PushMessage("Ann", "Opened here: " + data.getOrElse("sealed", ""), None)))
}

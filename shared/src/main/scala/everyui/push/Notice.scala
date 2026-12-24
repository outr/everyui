package everyui.push

import everyui.Color
import everyui.app.screen.ScreenManager
import everyui.background.Background
import everyui.font.MaterialIcon

/** A notification the app shows itself (`Platform.showNotice`), as a mail app tells of a new message: `title` and `body`;
  * `tag` names it, so a later one with the same tag replaces it rather than standing beside it (one per conversation),
  * and `Push.close(tag)` takes it away, "" for none; `icon` a picture's URL to show with it, "" for the platform's own
  * (on the web the browser shows the site's); `onlyWhenHidden` (the default) shows it only while the person is not
  * looking at the app: on the web, while the page is hidden or another window has the focus, on Android while the app
  * is not in front, on the desktop while the window that asked is minimised or another has the focus. `noticeIcon` is
  * the Material icon Android draws its small icon from, and its large icon on a circle of `noticeColor` (`LargeIcon`),
  * as a push's "noticeIcon" and "noticeColor" are, the app's `everyui_notice` and no large icon where it has none.
  * `conversation` makes it a message of a conversation, as a push's "noticeConversation" does (`PushConversation`): on
  * Android stacked with the conversation's others and headed by the sender's face, on the web titled with the sender
  * and the conversation (`PushConversation.heading`).
  *
  * `importance` is how much it interrupts: on the Linux desktop its urgency (Min and Low low, High and Urgent
  * critical, which a notification server keeps until it is dismissed); on Android its channel (Default the
  * notifications' own, Min, Low and High, with Urgent, each a channel beside it the person quietens apart) and, before
  * Android 8, its priority; on the web High and Urgent stay until answered (`requireInteraction`), Min and Low are
  * silent. `actions` are buttons on it (the first `Notice.mostActions`), each opening the app at a path
  * (`NoticeTap.OpenApp`, the window that asked brought to the front) or running the app's `BackgroundApp.onNoticeAction`
  * with the notice's tag, the action's name and args (`NoticeTap.RunAction`), as an ongoing notice's do: on the Linux
  * desktop, on Android (either takes the notice away unless it `stays`; an action runs with the app closed too, and one
  * with `input` takes words typed into the notification: `NoticeAction`) and on the web where the
  * page's service worker shows it (a browser shows a page's own notification with no buttons).
  *
  * `tap` is what a press on it does where it is to work with the app closed too, in place of the `onClick` it is shown
  * with (which a process that has ended since no longer has): the app opened at a path, or an action run. (0.1.108)
  *
  * The rest are Android's (0.1.108), where a notice may be shown with the app closed (from `BackgroundApp.onPush`);
  * every other platform takes them and shows the title and body:
  *  - `view` draws it from a widget's parts, each with a press of its own (`NoticeView`). Not a conversation's.
  *  - `channel` posts it on a channel of the app's own (`PushChannel`: its name, its group's heading in the settings,
  *    its importance), as a push's does, in place of its importance's.
  *  - `visibility` is what a locked screen shows of it, as a push's does (`NoticeVisibility`).
  *  - `onlyIfShowing` updates the notification shown with its tag, with no sound, and posts nothing where there is none:
  *    one the person swiped away stays away.
  *  - `set` keeps at most so many of a set standing (`NoticeSet`).
  *  - `timeoutAfter`, in seconds, has Android take it away by itself after that long, counted again by each update.
  *  - `tellsDismissal` has the person's swiping it away told to `BackgroundApp.onNoticeDismissed` with its tag, the
  *    app open or closed, as an ongoing notice's is: not a press, a timeout, nor the app's own taking it away. It
  *    needs a tag.
  *  - `group` stands it with the others of that group, a push's of the same `group` among them, as one card where there
  *    are two or more; EveryUI gives the group its head, which Android 16 asks of one it is not to fold with the
  *    app's others. None is a notice by itself (a conversation's and one with a `view` have a group of their own).
  *  - `alertOnce` sounds only as it first appears: shown again by its tag while it stands, it changes in place with no
  *    sound, as `onlyIfShowing` has it, but appears where none stands. (The web's too, for a notice with a tag.)
  *    (0.1.110) */
case class Notice(title: String, body: String = "", tag: String = "", icon: String = "", onlyWhenHidden: Boolean = true,
                  noticeIcon: Option[MaterialIcon] = None, noticeColor: Option[Color] = None,
                  conversation: Option[PushConversation] = None,
                  importance: NoticeImportance = NoticeImportance.Default,
                  actions: Vector[NoticeAction] = Vector.empty,
                  tap: Option[NoticeTap] = None, view: Option[NoticeView] = None,
                  channel: Option[PushChannel] = None, visibility: Option[NoticeVisibility] = None,
                  onlyIfShowing: Boolean = false, set: Option[NoticeSet] = None,
                  timeoutAfter: Option[Double] = None, tellsDismissal: Boolean = false,
                  group: Option[String] = None, alertOnce: Boolean = false) {
  /** The buttons shown: the first `Notice.mostActions`. */
  def shownActions: Vector[NoticeAction] = actions.take(Notice.mostActions)

  /** The buttons shown where nothing can be typed into a notification: a reply opens the app where the notice does
    * (`NoticeAction.plain`). */
  private[everyui] def plainActions: Vector[NoticeAction] = shownActions.map(a => a.copy(tap = a.plain(tap)))
}

object Notice {
  /** The most buttons a notice shows. */
  val mostActions: Int = 3

  /** What a press on `notice` does in the app that shows it: its `tap`, else `onClick`. */
  private[everyui] def clicked(notice: Notice, onClick: () => Unit): () => Unit = notice.tap match {
    case Some(NoticeTap.OpenApp(path)) =>
      () => if (path.nonEmpty) ScreenManager.running.foreach(_.go(path))
    case Some(NoticeTap.RunAction(name, args)) =>
      () => Background.noticeAction(notice.tag, name, args).start()
    case None => onClick
  }
}

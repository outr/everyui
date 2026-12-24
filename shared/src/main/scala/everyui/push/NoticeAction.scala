package everyui.push

/** A button on a notice, one of the app's own (`Notice.actions`) or an ongoing one (`OngoingNotice.actions`): its words,
  * and what a tap on it does. The rest are Android's (0.1.110), and as a push's buttons have them (`PushButton`):
  *  - `input` makes it a reply, for a button that runs an action (`NoticeTap.RunAction`): the person types into the
  *    notification itself, `hint` in the empty field (the label where it has none), and the words reach
  *    `BackgroundApp.onNoticeReply`, the app open or closed. The app answers by showing the notice again; where it
  *    shows nothing, EveryUI ends Android's spinner (`BackgroundApp.onNoticeReply`). Where nothing can be typed
  *    (Android before 7, or with no `BackgroundApp`, the web, the desktop) it is a plain button that opens the app where
  *    the notice's own `tap` does, and nothing runs (`plain`).
  *  - `stays` leaves the notice standing, for an app that shows it again in place: otherwise a tap on the button takes
  *    it away (a reply's, once it is answered). An ongoing notice stays either way.
  *  - `requiresUnlock` keeps it from running from a locked screen until the person unlocks the device: Android 12 and
  *    later ask, and then run it with the app left closed; before 12 it opens the app, which the lock screen guards, and
  *    the action runs there (`opensToUnlock`). */
case class NoticeAction(label: String, tap: NoticeTap, input: Boolean = false, hint: String = "",
                        stays: Boolean = false, requiresUnlock: Boolean = false) {
  private def runs: Boolean = tap match {
    case NoticeTap.RunAction(_, _) => true
    case NoticeTap.OpenApp(_) => false
  }

  /** Whether the person types into it: a reply to an action. One that opens the app takes no words. */
  def takesText: Boolean = input && runs

  /** Whether, on Android at `sdk`, it opens the app where it would have run with the app closed: one that requires an
    * unlock before Android 12, as a push's does (`PushButton.opensToUnlock`). */
  def opensToUnlock(sdk: Int): Boolean = requiresUnlock && runs && sdk < PushButton.unlockSdk

  /** What a tap on it does where nothing can be typed, on a notice whose own tap is `notice`: a reply opens the app
    * where the notice does; any other does what it says. */
  private[everyui] def plain(notice: Option[NoticeTap]): NoticeTap =
    if (!takesText) tap
    else notice match {
      case Some(NoticeTap.OpenApp(path)) => NoticeTap.OpenApp(path)
      case _ => NoticeTap.OpenApp("")
    }
}

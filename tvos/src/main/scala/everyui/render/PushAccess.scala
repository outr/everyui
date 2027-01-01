package everyui.render

import everyui.Permission
import everyui.app.screen.ScreenManager
import everyui.background.Background
import everyui.i18n.Words
import everyui.push.{AppleNotice, DataPushNotice, Push, PushAction, PushAnswer, PushChannel, PushFormat, PushMessage,
  PushToken, ReplyOutcome}
import everyui.tvos.{uiNoticeBadge, uiNoticeClose, uiNoticeCloseAll, uiNoticeCopy, uiNoticeDone, uiNoticeFront,
  uiNoticeMark, uiNoticeSettings, uiNoticeShow, uiPushForget, uiPushRegister}

/** Push notifications (`everyui.push.Push`) on an iPhone and an iPad, through Apple's push service (APNs), for an app
  * signed with the `aps-environment` entitlement (CONSUMING.md). An Apple TV shows an app's notifications as a badge at
  * most, never as something to read or tap, so there are none there: `supported` is false.
  *
  * What differs from Android is who shows one. A push with an alert iOS shows by itself, with the app closed and none of
  * its code run: in front of the app it shows nothing, and the app hears it (`Push.received`). A push that asks for the
  * app to be woken (`content-available`) comes to `came` here, in the background, started for it where the app was not
  * running: one with no alert is shown by the app, as Android's `PushService` shows a data message, or, a data push, goes
  * to its `BackgroundApp`; one with an alert and `"dataOnly": "true"` has its alert stand on the screen meanwhile, and
  * the app's own words take its place (`BackgroundApp.onPushNotice`). How one is shown is `AppleNotice`'s to say, and
  * what an alert's buttons are the notification service extension's (swift/extension). */
object PushAccess {
  private val wantedKept = "everyui.push.subscribed"
  private val tokenKept = "everyui.push.token"

  def supported(): Boolean = !Platform.tv()

  /** Heard from the first touch of `Push`; an app that subscribed before is registered again, as Apple asks of an app at
    * each start: where the token has changed, `Push.tokens` hears the new one. */
  def listen(): Unit = if (supported()) {
    AppleNotices.pushed = Some((kind, ticket, action, text, said) => came(kind, ticket, action, text, said))
    AppleNotices.listen()
    if (Platform.setting(wantedKept).nonEmpty) AppleNotices.read(p => if (p == Permission.Granted) register())
  }

  def permission(done: Permission => Unit): Unit =
    if (supported()) AppleNotices.read(done) else done(Permission.Refused)

  def permit(done: Boolean => Unit): Unit = AppleNotices.ask(done)

  // --- the token -----------------------------------------------------------------------------------------------------

  private var asked: List[PushAnswer => Unit] = Nil

  /** The device's token, once the person lets the app notify them. `key` is the web's: the token is for the app's bundle
    * id. Apple answers nothing at all while it cannot be reached, so that is said after twenty seconds; a token that
    * comes later is heard by `Push.tokens`. */
  def subscribe(key: String, done: PushAnswer => Unit): Unit =
    if (!supported()) done(PushAnswer.PushUnsupported)
    else permit { granted =>
      if (!granted) done(PushAnswer.PushDenied)
      else {
        Platform.saveSetting(wantedKept, "1")
        var answered = false
        val once = (a: PushAnswer) => if (!answered) {
          answered = true
          done(a)
        }
        asked = asked :+ once
        register()
        Platform.after(20.0, () => if (!answered) {
          asked = asked.filterNot(f => f eq once)
          once(PushAnswer.PushFailed("no answer from Apple's push service in 20 seconds"))
        })
      }
    }

  private def register(): Unit = uiPushRegister((token, service, why) => registered(token, service, why))

  private def registered(token: String, service: String, why: String): Unit = {
    val waiting = asked
    asked = Nil
    if (why.nonEmpty) {
      Platform.log("push: no token: " + why)
      waiting.foreach(f => f(PushAnswer.PushFailed(why)))
    }
    else {
      val said = service + ":" + token
      val before = Platform.setting(tokenKept)
      Platform.saveSetting(tokenKept, said)
      if (waiting.nonEmpty) waiting.foreach(f => f(PushAnswer.Subscribed(PushToken(service, token))))
      else if (before != said) Push.tokens @= PushToken(service, token)
    }
  }

  def unsubscribe(done: () => Unit): Unit = {
    if (supported()) {
      Platform.saveSetting(wantedKept, "")
      Platform.saveSetting(tokenKept, "")
      uiPushForget()
    }
    done()
  }

  // --- who is signed in ----------------------------------------------------------------------------------------------

  /** The mark of who is signed in kept (`Push.onlyFor`), and in the app group where there is one, for the extension. */
  def onlyFor(mark: String, done: Boolean => Unit): Unit =
    if (!supported()) done(true)
    else {
      val here = Platform.saveSettingNow(AppleNotices.markKept, mark)
      done(uiNoticeMark(mark) && here)
    }

  /** Every notification of the app's taken away, and the count on its icon. */
  def signedOut(done: () => Unit): Unit =
    if (!supported()) done()
    else {
      uiNoticeBadge(0)
      uiNoticeCloseAll(done)
    }

  // --- taking them away ----------------------------------------------------------------------------------------------

  def close(tag: String): Unit = if (supported()) uiNoticeClose(tag)

  def closeAll(): Unit = if (supported()) uiNoticeCloseAll(() => ())

  // --- channels: iOS has none ----------------------------------------------------------------------------------------

  /** iOS has no channels: the person's settings are the app's as a whole. */
  def declare(channels: List[PushChannel]): Unit = ()

  /** The app's notifications in Settings, there being no page for a channel. */
  def channelSettings(id: String, done: Boolean => Unit): Unit =
    if (supported()) uiNoticeSettings(done) else done(false)

  // --- showing one ---------------------------------------------------------------------------------------------------

  /** `message` shown as a push the server had sent (`Push.show`), and `done` once iOS has it, its picture fetched. */
  def show(message: PushMessage, done: () => Unit): Unit = shown(message, quiet = false, done)

  // `mute`: a banner with no sound, where the push's own alert has sounded already
  private def shown(message: PushMessage, quiet: Boolean, done: () => Unit, mute: Boolean = false): Unit =
    if (!supported()) done()
    else if (!AppleNotices.wanted(message.onlyFor)) {
      dropped()
      done()
    }
    // iOS heads a group itself, and would show a summary as one more of it
    else if (message.summary) {
      Platform.log("push: a group's summary not shown: iOS stacks a group by itself")
      done()
    }
    else {
      val look = AppleNotice.look(message, quiet, Words("push.sentPicture"), Words("push.newNotification"))
      uiNoticeShow(AppleNotice.flat(if (mute) look + ("mute" -> "true") else look),
        AppleNotice.flat(AppleNotice.kept(message)), done)
    }

  // (neither its words nor the marks)
  private def dropped(): Unit = Platform.log("push: one for someone not signed in here dropped")

  // --- what comes ----------------------------------------------------------------------------------------------------

  private def came(kind: String, ticket: Int, action: String, text: String, said: Map[String, String]): Unit = {
    val sent = AppleNotice.sent(said)
    if (!AppleNotices.wanted(sent.getOrElse(PushMessage.onlyForKey, ""))) {
      dropped()
      uiNoticeDone(ticket, false)
    }
    else if (kind == "press") {
      val message = PushMessage.of(sent)
      // (one the extension covered, for somebody not signed in here, keeps none of its keys: the press has opened the app)
      if (sent.isEmpty) ()
      // one that starts the app starts it at its path, as elsewhere; one pressed while its screens run is heard
      else if (ScreenManager.running.nonEmpty) Push.tapped(message)
      else message.path.foreach(p => Platform.openAt(p))
      uiNoticeDone(ticket, false)
    }
    else if (kind == "act") chosen(ticket, PushAction(action, PushMessage.of(sent), if (text.isEmpty) None else Some(text),
      said.contains(AppleNotice.launchedKey)))
    else if (kind == "front") {
      if (PushMessage.isData(sent)) data(ticket, sent, front = true, alert = false) else {
        Push.received @= PushMessage.of(sent)
        uiNoticeDone(ticket, false)
      }
    }
    else if (kind == "push") arrived(ticket, sent, AppleNotice.shownBySystem(said))
    else uiNoticeDone(ticket, false)
  }

  /** A push handed to the app itself. `alert`: iOS shows it already, so only a data push has anything more to be done. */
  private def arrived(ticket: Int, sent: Map[String, String], alert: Boolean): Unit = {
    val front = uiNoticeFront()
    if (PushMessage.isData(sent)) {
      if (front) data(ticket, sent, front, alert) else AppleNotices.ready(() => data(ticket, sent, front, alert))
    }
    else if (alert) uiNoticeDone(ticket, false)
    else if (front) {
      Push.received @= PushMessage.of(sent)
      uiNoticeDone(ticket, false)
    }
    else shown(PushMessage.of(sent), quiet = false, () => uiNoticeDone(ticket, false))
  }

  /** A data push: `Push.data` while the app is in front, else the app's `BackgroundApp.onPushNotice` (`onPush` by
    * default). What it answers is shown (`DataPushNotice.shown`). Where the push's alert stands meanwhile (`alert`) it is
    * the stand-in already: the app's words take its place, no notice takes it away, and otherwise it stands. */
  private def data(ticket: Int, sent: Map[String, String], front: Boolean, alert: Boolean): Unit =
    AppleNotices.begun(ticket, "push data", Push.dataArrived(sent, front).map { answer =>
      val end = () => uiNoticeDone(ticket, false)
      val worded = answer match {
        case DataPushNotice.NoticeOf(m) => DataPushNotice.worded(m)
        case _ => false
      }
      val nothing = answer match {
        case DataPushNotice.NoNotice => true
        case _ => false
      }
      if (front) end()
      else if (alert && !worded) {
        if (nothing) sent.get("tag").foreach(t => close(t))
        end()
      }
      // (a title iOS is not given it leaves to the app's name)
      else DataPushNotice.shown(sent, Some(answer), "", Words("push.newNotification")) match {
        case Some(m) => shown(m, quiet = false, end, mute = alert)
        case None => end()
      }
    })

  /** `data` handled as if it had been pushed to the app in the background with no alert (`Push.deliver`). */
  def deliver(data: Map[String, String]): Unit = if (supported()) {
    val closing = data.getOrElse("close", "")
    if (closing.nonEmpty) close(closing)
    if (AppleNotices.wanted(data.getOrElse(PushMessage.onlyForKey, "")) &&
      (closing.isEmpty || data.size > 1)) arrived(0, data, alert = false)
  }

  // --- its buttons ---------------------------------------------------------------------------------------------------

  /** A button chosen. One that opens the app is `Push.acted`'s, then the app goes to its path. One that runs in the
    * background is the app's `BackgroundApp`'s wherever the app is not in front, as iOS lets the app run only until its
    * handler has answered, and `Push.acted`'s while it is, or where the app has no `BackgroundApp`. */
  private def chosen(ticket: Int, action: PushAction): Unit = {
    val button = action.button
    val copies = button.flatMap(_.copyText)
    val background = action.background
    copies.foreach(t => uiNoticeCopy(t))
    if (button.exists(_.input) && copies.isEmpty) AppleNotices.ready(() => replied(ticket, action))
    else if (copies.nonEmpty && !background) uiNoticeDone(ticket, !button.exists(_.copyDismisses))
    else if (background && !uiNoticeFront()) AppleNotices.ready { () =>
      if (Background.app.isEmpty) told(ticket, action)
      else {
        Platform.log("background: push action " + action.id)
        AppleNotices.held(ticket, "push action " + action.id, Background.pushAction(action))
      }
    }
    else if (background || button.isEmpty) {
      Push.chose(action, go = false)
      uiNoticeDone(ticket, false)
    }
    else {
      val running = ScreenManager.running.nonEmpty
      if (!running) action.path.foreach(p => Platform.openAt(p))
      Push.chose(action, go = running)
      uiNoticeDone(ticket, false)
    }
  }

  // an app with no BackgroundApp hears it by Push.acted, in the background, and is given ten seconds for what that began,
  // which nothing says the end of
  private def told(ticket: Int, action: PushAction): Unit = {
    Push.chose(action, go = false)
    Platform.after(10.0, () => uiNoticeDone(ticket, false))
  }

  /** A reply, the `BackgroundApp`'s with the app open as well as closed. iOS takes the notification away as the words are
    * sent, so there is no spinner to end and nothing to put back but what the app asks: its message, quietly, or, with a
    * sound, one that says the reply was not sent. */
  private def replied(ticket: Int, action: PushAction): Unit =
    if (Background.app.isEmpty) told(ticket, action)
    else {
      Platform.log("background: push reply " + action.id)
      AppleNotices.begun(ticket, "push reply " + action.id, Background.pushReply(action).map { outcome =>
        val end = () => uiNoticeDone(ticket, false)
        outcome match {
          case ReplyOutcome.ReplyUpdated(updated) =>
            // for whom the push replied to was, where that named someone
            val message = if (action.message.onlyFor.isEmpty) updated else updated.copy(onlyFor = action.message.onlyFor)
            shown(message, quiet = true, end)
          case ReplyOutcome.ReplyFailed(note) =>
            val words = ReplyOutcome.failedText(note, Words("push.notSent"), action.text.getOrElse(""))
            shown(action.message.copy(title = action.message.shownTitle, body = words, format = PushFormat.Plain,
              picture = None, renotify = true, silent = false), quiet = false, end)
          case _ => end()
        }
      })
    }
}

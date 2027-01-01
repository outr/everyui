package everyui.app

import everyui.background.Background
import everyui.push.{Notice, NoticeAction, NoticeImportance, NoticeTap, Push, PushAnswer, PushButton, PushConversation,
  PushMessage}
import everyui.render.Platform
import everyui.theme.Theme
import everyui.ui

/** Notifications on an iPhone or an iPad, at `/notices` (PhoneNoticesScreen), and `/notices/opened`
  * (PhoneNoticesOpenedScreen), where a press on one lands, with the app closed too: a message with a reply and an
  * approval whose Approve asks for the unlock, each shown five seconds later with the app open (iOS stops its timers
  * soon after it is left), to be acted on from Notification Centre or the locked screen; a notice of the app's own with
  * a button; the close by tag, and the count on the icon. What is done of one with the app away is PhoneBackground's,
  * and logged ("notices: ..."). `Subscribe` logs the device's token, for a push from Apple's push console or, on a
  * simulator, `xcrun simctl push`. */
object PhoneNoticesDemo extends everyui.app.screen.ScreenManager {
  lazy val main: PhoneNoticesScreen = new PhoneNoticesScreen
  lazy val opened: PhoneNoticesOpenedScreen = new PhoneNoticesOpenedScreen

  private def pushed(message: PushMessage): Unit = Platform.after(5.0, () => Push.show(message).start())

  def message(): Unit = pushed(PushMessage("Ann", "Lunch on Friday?", Some("/notices/opened"), Some("chat:team"),
    actions = Vector(PushButton("reply", "Reply", input = true, hint = "Reply to Ann"),
      PushButton("read", "Mark read", background = true)),
    conversation = Some(PushConversation("team", "Team chat", senderName = "Ann", isGroup = true))))

  def approval(): Unit = pushed(PushMessage("Run a command?", "ls -la ~/projects", Some("/notices/opened"),
    Some("approval-7"), actions = Vector(PushButton("approve", "Approve", background = true, requiresUnlock = true),
      PushButton("deny", "Deny", background = true)), data = Map("request" -> "7"), group = Some("approvals")))

  def notice(): Unit = Platform.showNotice(Notice("A notice of the app's own", "Pause it, or open the app", tag = "own",
    onlyWhenHidden = false, importance = NoticeImportance.High, tap = Some(NoticeTap.OpenApp("/notices/opened")),
    actions = Vector(NoticeAction("Pause", NoticeTap.RunAction("pause", Map("n" -> "2"))))), () => ())

  def closed(): Unit = List("chat:team", "approval-7", "own").foreach(t => Push.close(t))

  def subscribe(): Unit = Push.subscribe("").map {
    case PushAnswer.Subscribed(token) => Platform.log("notices: token " + token.service + " " + token.value)
    case other => Platform.log("notices: no token: " + other.toString)
  }.start()

  def run(): Unit = {
    ui.backgroundColor := Theme.background()
    // at once: a button pressed with the app closed starts it, and waits for these
    Background.register(PhoneBackground)
    Push.received.attach(m => Platform.log("notices: received in front: " + m.title))
    Push.opened.attach(m => Platform.log("notices: pressed: " + m.title))
    Push.acted.attach(a => Platform.log("notices: acted in front: " + a.id))
    Push.tokens.attach(t => Platform.log("notices: a new token " + t.service + " " + t.value))
    run(main, opened)
  }
}

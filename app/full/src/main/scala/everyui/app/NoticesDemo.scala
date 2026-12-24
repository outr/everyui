package everyui.app

import everyui.Color
import everyui.async.Task
import everyui.background.Background
import everyui.font.MaterialIcon
import everyui.push.{Notice, NoticeAction, NoticeImportance, NoticeSet, NoticeTap, NoticeView, NoticeVisibility,
  Ongoing, OngoingNotice, Push, PushChannel, PushConversation, PushMessage}
import everyui.render.Platform
import everyui.theme.Theme
import everyui.ui
import everyui.widget.{WidgetAlign, WidgetColour, WidgetGround, WidgetNode, WidgetPicture, WidgetTap, WidgetText}

/** The app's own notices with an importance and buttons (`Notice.importance`, `Notice.actions`), at `/notices`
  * (NoticesScreen), and `/notices/opened` (NoticesOpenedScreen), where a notice's Open lands. `demo=notices` opens it,
  * and so does a launch at either path; with `post=1` the four notices are shown at once (a check's: the permission
  * given beforehand), else by the screen's button. ExampleBackground hears a notice's Pause (`onNoticeAction`).
  * `post=view` (or the screen's other button) shows one gathered notice drawn by the app (`Notice.view`), a row for each
  * of five sections with up to three lines and a press of its own, in fewer lines where the phone has less room, an ongoing notice beside it, and four questions in a group of their own
  * (`Notice.group`), of which three may stand (`Notice.set`): ExampleBackground is told of the first. `post=open`
  * shows one whose rows open in place (OpenNotice). `post=signin` and `post=signout` show who a push
  * is for (`Push.onlyFor`, `Push.signedOut`). */
object NoticesDemo extends everyui.app.screen.ScreenManager {
  lazy val main: NoticesScreen = new NoticesScreen
  lazy val opened: NoticesOpenedScreen = new NoticesOpenedScreen

  /** The four: one of each importance, the High one with an Open and a Pause. */
  def post(): Unit = {
    List(
      Notice("Default notice", "As loud as the device's notifications", tag = "n-default", onlyWhenHidden = false),
      Notice("Quiet notice", "No sound", tag = "n-low", onlyWhenHidden = false, importance = NoticeImportance.Low),
      Notice("Silent notice", "Folded away", tag = "n-min", onlyWhenHidden = false, importance = NoticeImportance.Min),
      Notice("Urgent notice", "Stays until answered", tag = "n-high", onlyWhenHidden = false,
        importance = NoticeImportance.High, actions = Vector(
          NoticeAction("Open", NoticeTap.OpenApp("/notices/opened")),
          NoticeAction("Pause", NoticeTap.RunAction("pause", Map("n" -> "2")))))
    ).foreach(n => Platform.showNotice(n, () => Platform.log("notices: " + n.tag + " clicked")))
    Platform.log("notices: posted")
  }

  private val sections = Vector(
    ("Needs you", 2, Vector("Ann: Which day suits the visit?", "Ben: Run the database change?"), MaterialIcon.Help,
      "E08600", "needs"),
    ("People", 4, Vector("Priya: Are we still on for Friday?", "Theo: Sent you the photos"), MaterialIcon.Forum,
      "3B82F6", "people"),
    ("Email", 12, Vector("Tile Barn: Your order of three glazed samples is on its way", "Ana: Kitchen measurements",
      "Rowan and 9 more"), MaterialIcon.Mail, "0EA5E9", "email"),
    ("Jobs", 3, Vector("Garden app finished"), MaterialIcon.Terminal, "A855F7", "jobs"),
    ("Computer and today", 2, Vector("studio is offline"), MaterialIcon.Computer, "64748B", "computer"))

  /** The sections' rows, each its icon on a circle of its colour beside its name and count, and under them the first
    * `most` lines of what is new in it, each cut short at the end. */
  private def rows(most: Int): WidgetNode = WidgetNode.Column(
    sections.map((name, count, lines, icon, colour, at) => WidgetNode.Row(Vector(
      WidgetNode.Picture(WidgetPicture.Disc(icon, Color.fromHex(colour)), 28.0),
      WidgetNode.Column(heading(name, count) +: lines.take(most).map(l =>
        WidgetNode.Text(l, colour = WidgetColour.Muted)), gap = 0.0)),
      gap = 12.0, tap = Some(WidgetTap.Open("/notices/opened?from=" + at)), align = WidgetAlign.Top)),
    gap = if (most > 1) 4.0 else 0.0)

  private def heading(name: String, count: Int): WidgetNode = WidgetNode.Row(Vector(
    WidgetNode.Text(name, WidgetText.Title),
    WidgetNode.Row(Vector(WidgetNode.Text(count.toString, WidgetText.Caption)),
      ground = Some(WidgetGround(WidgetColour.Raised, radius = 8.0, padding = 0.0, sides = Some(7.0)))),
    WidgetNode.Spacer))

  /** The gathered notice, and the questions and the ongoing one beside it. */
  def gathered(): Unit = {
    val total = sections.map(_._2).sum
    val names = sections.map(s => s._1 + " " + s._2.toString).mkString(" \u00b7 ")
    Platform.showNotice(Notice(total.toString + " new", names, tag = "n-gathered", onlyWhenHidden = false,
      noticeIcon = Some(MaterialIcon.Layers), noticeColor = Some(Color.fromHex("7C5CFF")),
      tap = Some(NoticeTap.OpenApp("/notices")),
      channel = Some(PushChannel("example.gathered", "What is new", "example", "Example", NoticeImportance.Low)),
      visibility = Some(NoticeVisibility.PrivateNotice(Some("Example"), Some(total.toString + " new"))),
      view = Some(NoticeView(
        WidgetNode.Column(Vector(WidgetNode.Text(total.toString + " new", WidgetText.Title),
          WidgetNode.Text(names, colour = WidgetColour.Muted)), gap = 0.0),
        rows(3), smaller = Vector(rows(2), rows(1)))),
      tellsDismissal = true), () => ())
    (1 to 4).foreach(n => Platform.showNotice(Notice("Question " + n.toString, "Run it?", tag = "question:" + n.toString,
      onlyWhenHidden = false, tap = Some(NoticeTap.OpenApp("/notices/opened")), set = Some(NoticeSet("questions", 3)),
      timeoutAfter = Some(600.0), group = Some("example.questions")), () => ()))
    // an ongoing one beside the gathered, both quiet: Android 16 would fold them together but for the gathered one's
    // own group and its head
    Ongoing.show(OngoingNotice("n-busy", "Something goes on", "Swipe the gathered one, a question, all of them",
      ExampleBackground.channel, tap = Some(NoticeTap.OpenApp("/notices"))))
    Platform.log("notices: gathered posted")
  }

  // a message to whoever `mark` is, in a conversation of its own, posted as a push would be
  private def message(name: String, mark: String): Task[Unit] =
    Push.show(PushMessage(name, "For " + mark, Some("/notices/opened"), Some("for-" + name), onlyFor = mark,
      conversation = Some(PushConversation("example-" + name, name, senderName = name))))

  /** Two people's messages with the first signed in here: hers shown, and the other's not (`Push.onlyFor`). */
  def signIn(): Unit = Push.onlyFor("ann").flatMap { kept =>
    message("Ann", "ann").flatMap(_ => message("Ben", "ben")).map(_ => Platform.log("notices: signed in, kept " + kept))
  }.start()

  /** Signed out (`Push.signedOut`), then a message of hers that was still on its way: not shown. */
  def signOut(): Unit = Push.signedOut().flatMap { done =>
    message("Ann", "ann").map(_ => Platform.log("notices: signed out " + done))
  }.start()

  def run(): Unit = {
    ui.backgroundColor := Theme.background()
    // as the app starts: its BackgroundApp heard (a web page opened for a notice's action runs it now)
    Background.register(ExampleBackground)
    run(main, opened)
    if (Platform.launchArg("post") == "1") Platform.after(1.0, () => post())
    else if (Platform.launchArg("post") == "view") Platform.after(1.0, () => gathered())
    else if (Platform.launchArg("post") == "open") Platform.after(1.0, () => OpenNotice.show())
    else if (Platform.launchArg("post") == "tall") Platform.after(1.0, () => OpenNotice.tall())
    else if (Platform.launchArg("post") == "signin") Platform.after(1.0, () => signIn())
    else if (Platform.launchArg("post") == "signout") Platform.after(1.0, () => signOut())
  }
}

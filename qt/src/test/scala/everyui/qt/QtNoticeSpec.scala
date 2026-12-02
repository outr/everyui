package everyui.qt

import everyui.{Permission, Window}
import everyui.app.screen.{ScreenManager, ScrollScreen}
import everyui.async.Task
import everyui.background.{Background, BackgroundApp}
import everyui.net.URLPath
import everyui.push.{Notice, NoticeAction, NoticeImportance, NoticeTap, Push}
import everyui.render.Platform
import everyui.tray.{DesktopNotices, FakeNotificationPortal, FakeNotifications, QuietBus}
import org.scalatest.BeforeAndAfterAll
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.File

/** The app's own notifications on the Qt backend (`Platform.showNotice`, `everyui.tray.DesktopNotices`), against a
  * notification server of the spec's own (`FakeNotifications`) and the portal's (`FakeNotificationPortal`, as a Flatpak
  * app reaches it) on a bus of the spec's own that starts nothing (`QuietBus`), given to the notices by its path: the
  * permission refused with no server and granted with one, followed as it comes and goes; a notice shown with its
  * title, body, urgency, picture and the app's desktop entry; a tag replacing the one before (two at once as well) and
  * closed by `Push.close`; a click bringing the window that asked to the front, with the server's activation token,
  * and running its `onClick` there; a window closed since bringing another forward and running nothing; buttons as
  * the spec's actions, one opening a path in its window, one running the app's `BackgroundApp.onNoticeAction`; and the
  * same through the portal. Nothing reaches the person's session bus. On both editions. */
class QtNoticeSpec extends AnyWordSpec with Matchers with OnQtThread with BeforeAndAfterAll {
  QtLayerSpec.started

  private val bus = new QuietBus
  private var server: Option[FakeNotifications] = None
  private var portal: Option[FakeNotificationPortal] = None
  private var tokens = List.empty[String]
  private var raised = List.empty[Window]
  // the first window's own raise, put back as the spec ends
  private val firstRaiser: () => Unit = OnQtThread.run(Window.all.head.raiser)

  private val dir = new File("/data/storage/everyui-scratch/tray/notice-spec-" + System.nanoTime())
  dir.mkdirs()

  override def beforeAll(): Unit = OnQtThread.run {
    DesktopNotices.busPath = Some(bus.path)
    DesktopNotices.sandboxed = Some(false)
    Platform.notices.reset()
    val activate = Platform.notices.activate
    Platform.notices.activate = t => {
      tokens = tokens :+ t
      activate(t)
    }
  }

  override def afterAll(): Unit = OnQtThread.run {
    server.foreach(_.stop())
    portal.foreach(_.stop())
    val closing = Window.all.filterNot(_.number == 1)
    val roots = closing.map(w => QtWindow.of(w).root)
    closing.foreach(_.close())
    until(10.0)(roots.forall { r =>
      val at = new Array[Int](5)
      Abi.eui_window_geometry(r, at)
      at.forall(_ == 0)
    })
    pump(200.0)
    QtDesktop.content = () => ()
    Window.all.head.raiser = firstRaiser
    // the notices on no bus again, as every other spec has them
    DesktopNotices.busPath = Some("/nonexistent/everyui-spec-bus")
    DesktopNotices.sandboxed = None
    Platform.notices.reset()
    bus.stop()
    Option(dir.listFiles()).toList.flatten.foreach(_.delete())
    dir.delete()
  }

  private def pump(ms: Double = 60.0): Unit = Abi.eui_test_pump(ms)

  private def until(seconds: Double)(f: => Boolean): Boolean = {
    val end = System.nanoTime() + (seconds * 1e9).toLong
    while (!f && System.nanoTime() < end) pump(20.0)
    f
  }

  private def fake: FakeNotifications = server.get
  private def last: everyui.tray.FakeNotify = fake.notified.last

  // a window's screens, as an app's `run` makes them for each window: a page at /home and one at /other
  private class Page(val manager: ScreenManager, id: String) extends ScrollScreen {
    override def title: String = id
    override def path: URLPath = URLPath("/" + id)
    private val first = new everyui.component.Button(id)
    override def defaultFocus(): everyui.component.Component = first
    override def createUI(): Task[Unit] = Task {
      body.children += first
    }
  }
  private var managers = Map.empty[Window, (ScreenManager, Page, Page)]

  // a window of the app's beside the first, its raise recorded (as the system brings it to the front)
  private def window(): Window = {
    QtDesktop.content = () => {
      val m = new ScreenManager {}
      val home = new Page(m, "home")
      val other = new Page(m, "other")
      managers = managers + (Window.current -> (m, home, other))
      m.run(home, other)
    }
    val w = QtDesktop.opened("/home")
    until(10.0)(managers.get(w).exists(m => m._1.active().exists(_ eq m._2)))
    record(w)
    w
  }

  private def record(w: Window): Unit = w.raiser = () => raised = raised :+ w

  "Notices with no notification server on the bus" should {
    "be refused, and stay refused when asked for, showing nothing" in OnQtThread.run {
      Platform.notificationPermission() shouldBe Permission.Refused
      Platform.askNotificationPermission()
      Platform.notificationPermission() shouldBe Permission.Refused
      var clicked = false
      Platform.showNotice(Notice("Nothing", onlyWhenHidden = false), () => clicked = true)
      pump(200.0)
      clicked shouldBe false
    }
  }

  "Notices with a notification server" should {
    "be granted as the server comes onto the bus" in OnQtThread.run {
      server = Some(new FakeNotifications(bus))
      until(5.0)(Platform.notificationPermission() == Permission.Granted) shouldBe true
    }

    "show a notice with its title, body, urgency and the app's names" in OnQtThread.run {
      Platform.showNotice(Notice("3 new messages", "From Ada", tag = "inbox", onlyWhenHidden = false,
        importance = NoticeImportance.High), () => ())
      until(5.0)(fake.notified.size == 1) shouldBe true
      last.app shouldBe Host.app
      last.summary shouldBe "3 new messages"
      last.body shouldBe "From Ada"
      last.replaces shouldBe 0
      last.actions shouldBe Vector("default", "")
      last.hints("urgency") shouldBe 2.toByte
      last.timeout shouldBe -1
    }

    "replace the notice with the same tag, and stand one of another tag beside it" in OnQtThread.run {
      val first = last.id
      Platform.showNotice(Notice("4 new messages", "From Ada and Bo", tag = "inbox", onlyWhenHidden = false), () => ())
      until(5.0)(fake.notified.size == 2) shouldBe true
      last.replaces shouldBe first
      last.id shouldBe first
      last.hints("urgency") shouldBe 1.toByte
      Platform.showNotice(Notice("Build done", tag = "build", onlyWhenHidden = false,
        importance = NoticeImportance.Low), () => ())
      until(5.0)(fake.notified.size == 3) shouldBe true
      last.replaces shouldBe 0
      last.id should not be first
      last.hints("urgency") shouldBe 0.toByte
    }

    "replace by tag when two are shown at once, before the first is answered" in OnQtThread.run {
      val before = fake.notified.size
      Platform.showNotice(Notice("Call from Ann", tag = "call", onlyWhenHidden = false), () => ())
      Platform.showNotice(Notice("Missed call from Ann", tag = "call", onlyWhenHidden = false), () => ())
      until(5.0)(fake.notified.size == before + 2) shouldBe true
      pump(200.0)
      fake.notified.size shouldBe before + 2
      val (a, b) = (fake.notified(before), fake.notified(before + 1))
      a.replaces shouldBe 0
      b.replaces shouldBe a.id
      b.summary shouldBe "Missed call from Ann"
    }

    "close the notice with a tag" in OnQtThread.run {
      val inbox = fake.notified.filter(_.summary.contains("messages")).last.id
      Push.close("inbox")
      until(5.0)(fake.closed.contains(inbox)) shouldBe true
      // and, gone, a notice with the tag again stands on its own
      Platform.showNotice(Notice("1 new message", tag = "inbox", onlyWhenHidden = false), () => ())
      until(5.0)(fake.notified.last.summary == "1 new message") shouldBe true
      last.replaces shouldBe 0
      Push.close("no such tag")
      pump(200.0)
      fake.closed shouldBe Vector(inbox)
    }

    "show its picture: a file, an icon of the theme, a data: address" in OnQtThread.run {
      val png = new File(dir, "ada.png")
      java.nio.file.Files.write(png.toPath, Array[Byte](1, 2, 3))
      Platform.showNotice(Notice("Ada", icon = png.getAbsolutePath, onlyWhenHidden = false), () => ())
      until(5.0)(last.summary == "Ada") shouldBe true
      last.hints("image-path") shouldBe "file://" + png.getAbsolutePath
      last.icon shouldBe ""
      Platform.showNotice(Notice("Mail", icon = "mail-unread", onlyWhenHidden = false), () => ())
      until(5.0)(last.summary == "Mail") shouldBe true
      last.icon shouldBe "mail-unread"
      last.hints.contains("image-path") shouldBe false
      Platform.showNotice(Notice("Dot", icon = "data:image/png;base64,AQID", onlyWhenHidden = false), () => ())
      until(5.0)(last.summary == "Dot") shouldBe true
      val path = last.hints("image-path").toString.stripPrefix("file://")
      java.nio.file.Files.readAllBytes(new File(path).toPath).toList shouldBe List[Byte](1, 2, 3)
    }

    "show one that waits for the app to be hidden once its window is away, and not before" in OnQtThread.run {
      val before = fake.notified.size
      val w = Window.current
      // (its away and focus heard from now on)
      val (front, away) = (w.focused(), w.away())
      if (front && !away) {
        Platform.showNotice(Notice("Hidden only"), () => ())
        pump(300.0)
        fake.notified.size shouldBe before
      }
      w.within(Platform.away())
      try {
        until(2.0)(w.away()) shouldBe true
        Platform.showNotice(Notice("Hidden only"), () => ())
        until(5.0)(fake.notified.lastOption.exists(_.summary == "Hidden only")) shouldBe true
      } finally w.within(Platform.resumed())
    }

    "bring the window that asked to the front with the server's token, and run its click there" in OnQtThread.run {
      val first = Window.all.head
      record(first)
      val two = window()
      val three = window()
      raised = Nil
      tokens = Nil
      var clickedIn: Option[Window] = None
      two.within(Platform.showNotice(Notice("For two", tag = "two", onlyWhenHidden = false),
        () => clickedIn = Some(Window.current)))
      until(5.0)(last.summary == "For two") shouldBe true
      fake.click(last.id, "token-two")
      until(5.0)(clickedIn.nonEmpty) shouldBe true
      clickedIn shouldBe Some(two)
      raised shouldBe List(two)
      tokens shouldBe List("token-two")
      // clicked and closed by the server, it is forgotten: a click on it again runs nothing
      clickedIn = None
      fake.click(fake.notified.last.id)
      pump(300.0)
      clickedIn shouldBe None
      three.isOpen shouldBe true
    }

    "bring another window forward and run nothing where the window that asked has closed" in OnQtThread.run {
      val three = Window.all.last
      var clicked = false
      three.within(Platform.showNotice(Notice("For three", tag = "three", onlyWhenHidden = false), () => clicked = true))
      until(5.0)(last.summary == "For three") shouldBe true
      val id = last.id
      three.close()
      until(5.0)(!three.isOpen) shouldBe true
      raised = Nil
      fake.click(id)
      until(5.0)(raised.nonEmpty) shouldBe true
      pump(200.0)
      clicked shouldBe false
      raised.size shouldBe 1
      raised.head.isOpen shouldBe true
    }

    "show buttons as the spec's actions: one opening a path in the window that asked, one run by the BackgroundApp" in
      OnQtThread.run {
        var ran = List.empty[(String, String, Map[String, String])]
        val app = new BackgroundApp {
          override def onNoticeAction(notice: String, action: String, args: Map[String, String]): Task[Unit] = Task {
            ran = ran :+ ((notice, action, args))
          }
        }
        Background.start(app)
        try {
          val two = Window.all(1)
          var clicked = false
          two.within(Platform.showNotice(Notice("Approve?", "The agent wants to run a command", tag = "approval:7",
            onlyWhenHidden = false, actions = Vector(NoticeAction("Open", NoticeTap.OpenApp("/other")),
              NoticeAction("Approve", NoticeTap.RunAction("approve", Map("id" -> "7"))),
              NoticeAction("Deny", NoticeTap.RunAction("deny")), NoticeAction("Fourth", NoticeTap.RunAction("never")))),
            () => clicked = true))
          until(5.0)(last.summary == "Approve?") shouldBe true
          last.actions shouldBe Vector("default", "", "a0", "Open", "a1", "Approve", "a2", "Deny")
          val id = last.id
          raised = Nil
          fake.choose(id, "a1")
          until(5.0)(ran.nonEmpty) shouldBe true
          ran shouldBe List(("approval:7", "approve", Map("id" -> "7")))
          raised shouldBe Nil
          tokens = Nil
          fake.choose(id, "a0", "token-open")
          until(5.0)(raised.nonEmpty) shouldBe true
          raised shouldBe List(two)
          tokens shouldBe List("token-open")
          val (m, _, other) = managers(two)
          until(5.0)(m.active().exists(_ eq other)) shouldBe true
          clicked shouldBe false
          fake.dismiss(id)
          pump(200.0)
          ran = Nil
          fake.choose(id, "a1")
          pump(300.0)
          ran shouldBe Nil
        } finally Background.forget()
      }

    "be refused once the server leaves the bus, and show nothing" in OnQtThread.run {
      val gone = fake
      val before = gone.notified.size
      gone.stop()
      server = None
      until(5.0)(Platform.notificationPermission() == Permission.Refused) shouldBe true
      Platform.showNotice(Notice("Gone", onlyWhenHidden = false), () => ())
      pump(300.0)
      gone.notified.size shouldBe before
    }
  }

  "Notices inside Flatpak" should {
    "go through the desktop portal: shown, replaced and closed by tag, clicked and chosen" in OnQtThread.run {
      DesktopNotices.sandboxed = Some(true)
      Platform.notices.reset()
      Platform.notificationPermission() shouldBe Permission.Refused
      val p = new FakeNotificationPortal(bus)
      portal = Some(p)
      until(5.0)(Platform.notificationPermission() == Permission.Granted) shouldBe true
      val two = Window.all(1)
      raised = Nil
      tokens = Nil
      var clickedIn: Option[Window] = None
      var ran = List.empty[String]
      val app = new BackgroundApp {
        override def onNoticeAction(notice: String, action: String, args: Map[String, String]): Task[Unit] =
          Task { ran = ran :+ (notice + " " + action) }
      }
      Background.start(app)
      try {
        two.within(Platform.showNotice(Notice("Reply from Bo", "See you at 6", tag = "chat:bo", onlyWhenHidden = false,
          importance = NoticeImportance.Urgent, actions = Vector(NoticeAction("Mark read", NoticeTap.RunAction("read")))),
          () => clickedIn = Some(Window.current)))
        until(5.0)(p.added.size == 1) shouldBe true
        val (id, fields) = p.added.head
        id shouldBe "tag:chat:bo"
        fields("title") shouldBe "Reply from Bo"
        fields("body") shouldBe "See you at 6"
        fields("priority") shouldBe "urgent"
        fields("default-action") shouldBe "default"
        fields("buttons").asInstanceOf[Vector[?]].map(_.asInstanceOf[Vector[(String, everyui.tray.DBusVariant)]].toMap
          .map((k, v) => k -> v.value)) shouldBe Vector(Map("label" -> "Mark read", "action" -> "a0"))
        two.within(Platform.showNotice(Notice("Two replies from Bo", tag = "chat:bo", onlyWhenHidden = false),
          () => clickedIn = Some(Window.current)))
        until(5.0)(p.added.size == 2) shouldBe true
        p.added(1)._1 shouldBe "tag:chat:bo"
        p.added(1)._2("priority") shouldBe "normal"
        p.invoke("tag:chat:bo", "default", "portal-token")
        until(5.0)(clickedIn.nonEmpty) shouldBe true
        clickedIn shouldBe Some(two)
        raised shouldBe List(two)
        tokens shouldBe List("portal-token")
        Platform.showNotice(Notice("Untagged", onlyWhenHidden = false, actions = Vector(NoticeAction("Read",
          NoticeTap.RunAction("read")))), () => ())
        until(5.0)(p.added.size == 3) shouldBe true
        p.invoke(p.added(2)._1, "a0")
        until(5.0)(ran.nonEmpty) shouldBe true
        ran shouldBe List(" read")
        Push.close("chat:bo")
        until(5.0)(p.removed.nonEmpty) shouldBe true
        p.removed shouldBe Vector("tag:chat:bo")
      } finally Background.forget()
    }
  }
}

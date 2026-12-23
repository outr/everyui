package everyui.push

import everyui.{FxSpec, Permission}
import everyui.render.Platform
import everyui.tray.{DesktopNotices, FakeNotifications, QuietBus}

/** The unread count's badge text, and the JavaFX desktop's notifications on Linux, through the desktop's notification
  * server (`everyui.tray.DesktopNotices`, the Qt backend's too: QtNoticeSpec has the rest), against a server of the
  * spec's own on a bus of the spec's own that starts nothing (`QuietBus`, given by its path): refused with no server,
  * granted with one, a notice shown and replaced by its tag, a click running its `onClick`, and closed by its tag; and a
  * badge set and cleared without a Dock to put it on. Nothing reaches the person's session bus. */
class NoticeSpec extends FxSpec {
  private lazy val bus = new QuietBus

  override def beforeAll(): Unit = {
    super.beforeAll()
    DesktopNotices.busPath = Some(bus.path)
    DesktopNotices.sandboxed = Some(false)
    fx(Platform.notices.reset())
  }

  override def afterAll(): Unit = {
    DesktopNotices.busPath = Some("/nonexistent/everyui-desktop-spec-bus")
    DesktopNotices.sandboxed = None
    fx(Platform.notices.reset())
    bus.stop()
    super.afterAll()
  }

  // until `f`, the FX thread turning meanwhile
  private def until(seconds: Double)(f: => Boolean): Boolean = {
    val end = System.nanoTime() + (seconds * 1e9).toLong
    while (!fx(f) && System.nanoTime() < end) Thread.sleep(20L)
    fx(f)
  }

  "Badge.text" should {
    "say nothing for none, the number up to 9 and 9+ over it" in {
      List(-3, 0, 1, 9, 10, 250).map(Badge.text) shouldBe List("", "", "1", "9", "9+", "9+")
    }
  }

  "Notices on the desktop" should {
    "be refused with no notification server, and stay refused when asked for" in {
      fx(Platform.notificationPermission()) shouldBe Permission.Refused
      fx(Platform.askNotificationPermission())
      fx(Platform.notificationPermission()) shouldBe Permission.Refused
    }

    "be granted with a server, show a notice, replace it by its tag, run its click and close it" in {
      val server = new FakeNotifications(bus)
      try {
        until(5.0)(Platform.notificationPermission() == Permission.Granted) shouldBe true
        var clicked = 0
        fx(Platform.showNotice(Notice("3 new messages", "From Ada", tag = "inbox", onlyWhenHidden = false), () => clicked += 1))
        until(5.0)(server.notified.size == 1) shouldBe true
        server.notified.head.summary shouldBe "3 new messages"
        server.notified.head.body shouldBe "From Ada"
        fx(Platform.showNotice(Notice("4 new messages", tag = "inbox", onlyWhenHidden = false), () => clicked += 1))
        until(5.0)(server.notified.size == 2) shouldBe true
        server.notified(1).replaces shouldBe server.notified.head.id
        server.click(server.notified(1).id)
        until(5.0)(clicked == 1) shouldBe true
        fx(Platform.showNotice(Notice("1 new message", tag = "inbox", onlyWhenHidden = false), () => ()))
        until(5.0)(server.notified.size == 3) shouldBe true
        fx(Push.close("inbox"))
        until(5.0)(server.closed.nonEmpty) shouldBe true
        server.closed shouldBe Vector(server.notified(2).id)
      } finally server.stop()
    }

    "close every one showing, with a tag or none, and one on its way" in {
      val server = new FakeNotifications(bus)
      try {
        until(5.0)(Platform.notificationPermission() == Permission.Granted) shouldBe true
        fx(Platform.showNotice(Notice("Ada", tag = "ada", onlyWhenHidden = false), () => ()))
        fx(Platform.showNotice(Notice("No tag", onlyWhenHidden = false), () => ()))
        until(5.0)(server.notified.size == 2) shouldBe true
        // the third asked for and all closed in one turn, before the server can have answered with its number
        fx {
          Platform.showNotice(Notice("Late", onlyWhenHidden = false), () => ())
          Push.closeAll()
        }
        until(5.0)(server.closed.size == 3) shouldBe true
        server.closed.toSet shouldBe server.notified.map(_.id).toSet
        // and one shown after it stands
        fx(Platform.showNotice(Notice("Next", tag = "ada", onlyWhenHidden = false), () => ()))
        until(5.0)(server.notified.size == 4) shouldBe true
        server.closed should not contain server.notified(3).id
        // but goes as the person signs out
        fx(Push.signedOut().start())
        until(5.0)(server.closed.contains(server.notified(3).id)) shouldBe true
      } finally server.stop()
    }

    "take a badge and clear it" in {
      fx(Platform.setBadge(12))
      fx(Platform.setBadge(0))
    }
  }
}

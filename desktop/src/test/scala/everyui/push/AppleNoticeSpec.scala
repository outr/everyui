package everyui.push

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** How a push and a notice are shown on an iPhone or an iPad (`AppleNotice`), as the Swift runtime is told it: a payload
  * read as the push its server sent every platform, a message under its sender, what is quiet and what is not, the
  * buttons, what a locked screen says, and what a press on one of the app's own does once the app has been closed. */
class AppleNoticeSpec extends AnyWordSpec with Matchers {
  private val approve = PushButton("approve", "Approve", background = true, requiresUnlock = true)
  private val deny = PushButton("deny", "Deny", background = true)
  private val approval = PushMessage("Run a command?", "ls -la", Some("/approvals/7"), Some("approval-7"),
    actions = Vector(approve, deny), data = Map("request" -> "7"), group = Some("approvals"))
  private val message = PushMessage("Ann", "Lunch?", Some("/c/team"), Some("chat:team"),
    conversation = Some(PushConversation("team", "Team chat", senderName = "Ann", isGroup = true,
      senderPicture = Some("https://x.io/ann.png"))))

  private def look(m: PushMessage, quiet: Boolean = false): Map[String, String] =
    AppleNotice.look(m, quiet, "Sent a picture", "New notification")

  "A payload" should {
    "be read as the push the server sent, its alert's words and thread filling in what it does not say" in {
      val said = Map("aps.alert" -> "true", "aps.title" -> "Run a command?", "aps.body" -> "ls -la",
        "aps.thread" -> "approvals", "path" -> "/approvals/7", "tag" -> "approval-7", "request" -> "7",
        "actions" -> PushButton.json(Vector(approve, deny)), "gcm.message_id" -> "1", "google.c.a.e" -> "1")
      AppleNotice.shownBySystem(said) shouldBe true
      PushMessage.of(AppleNotice.sent(said)) shouldBe approval
    }
    "keep the push's own words over the alert's, which may be a stand-in" in {
      val said = Map("aps.alert" -> "true", "aps.title" -> "Voidcraft", "aps.body" -> "New message", "title" -> "Ann",
        "body" -> "Lunch?")
      val sent = AppleNotice.sent(said)
      (sent("title"), sent("body")) shouldBe (("Ann", "Lunch?"))
    }
    "be a data push where it has no alert and no words, or says so" in {
      val silent = Map("sync" -> "mail")
      AppleNotice.shownBySystem(silent) shouldBe false
      PushMessage.isData(AppleNotice.sent(silent)) shouldBe true
      PushMessage.isData(AppleNotice.sent(Map("aps.alert" -> "true", "aps.title" -> "Voidcraft", "dataOnly" -> "true",
        "sealed" -> "q1w2"))) shouldBe true
    }
    "not take a conversation's thread for a group" in {
      val said = Map("aps.alert" -> "true", "aps.title" -> "Ann", "aps.thread" -> "team", "noticeConversation" -> "team")
      AppleNotice.sent(said).get("group") shouldBe None
    }
  }

  "A list of keys and values" should {
    "be read as it was written, a last name with no value left out" in {
      val fields = Map("a" -> "1", "b" -> "", "c" -> "x\ny")
      AppleNotice.pairs(AppleNotice.flat(fields)) shouldBe fields
      AppleNotice.pairs(List("a", "1", "b")) shouldBe Map("a" -> "1")
      AppleNotice.pairs(Nil) shouldBe Map.empty
    }
  }

  "A push shown" should {
    "have its words, its group as its thread and its buttons" in {
      val shown = look(approval)
      (shown("title"), shown("body"), shown("thread")) shouldBe (("Run a command?", "ls -la", "approvals"))
      PushButton.parse(shown("buttons")) shouldBe Vector(approve, deny)
      shown.contains("subtitle") shouldBe false
      shown.contains("quiet") shouldBe false
    }
    "change quietly in place of the one with its tag, unless it says renotify" in {
      look(approval).get("once") shouldBe Some("true")
      look(approval.copy(renotify = true)).get("once") shouldBe None
      look(approval.copy(tag = None)).get("once") shouldBe None
      // each message of a conversation sounds
      look(message).get("once") shouldBe None
    }
    "be a conversation's under its sender, the conversation's name beneath, in the conversation's thread" in {
      val shown = look(message)
      (shown("title"), shown("subtitle"), shown("thread")) shouldBe (("Ann", "Team chat", "team"))
      shown("picture") shouldBe "https://x.io/ann.png"
      look(message.copy(conversation = Some(PushConversation("ann", "Ann", senderName = "Ann")))).get("subtitle") shouldBe None
      look(message.copy(group = Some("people")))("thread") shouldBe "people"
    }
    "show the picture inside it before a face, and say what it is where it has no words" in {
      val shown = look(message.copy(body = "", picture = Some(NoticeImage("https://x.io/p.jpg"))))
      (shown("picture"), shown("body")) shouldBe (("https://x.io/p.jpg", "Sent a picture"))
      look(approval.copy(noticePicture = Some("file:///etc/passwd"))).get("picture") shouldBe None
    }
    "be quiet where it is silent, asked to be, or its channel is, and urgent where that is" in {
      look(approval.copy(silent = true)).get("quiet") shouldBe Some("true")
      look(approval, quiet = true).get("quiet") shouldBe Some("true")
      val of = (i: NoticeImportance) => look(approval.copy(channel = Some(PushChannel("c", "C", importance = i))))
      of(NoticeImportance.Low).get("quiet") shouldBe Some("true")
      of(NoticeImportance.Default).get("urgent") shouldBe None
      of(NoticeImportance.High).get("urgent") shouldBe Some("true")
    }
    "say on a locked screen that hides its words what its server says there" in {
      look(approval).get("hidden") shouldBe None
      look(approval.copy(visibility = Some(NoticeVisibility.PrivateNotice(Some("Voidcraft"), Some("1 request")))))
        .get("hidden") shouldBe Some("Voidcraft: 1 request")
      look(approval.copy(visibility = Some(NoticeVisibility.PrivateNotice()))).get("hidden") shouldBe Some("New notification")
      look(approval.copy(visibility = Some(NoticeVisibility.SecretNotice))).get("hidden") shouldBe Some("New notification")
    }
    "be plain words where it is Markdown" in {
      look(approval.copy(body = "**ls** `-la`", format = PushFormat.Markdown))("body") shouldBe "ls -la"
    }
    "come back from a press as it was" in {
      val kept = AppleNotice.kept(message)
      kept(AppleNotice.ownKey) shouldBe "push"
      PushMessage.of(AppleNotice.sent(kept)) shouldBe message
    }
  }

  "A notice of the app's own" should {
    val notice = Notice("Build", "Failed", tag = "build", importance = NoticeImportance.High,
      tap = Some(NoticeTap.OpenApp("/runs/42")), actions = Vector(
        NoticeAction("Open", NoticeTap.OpenApp("/runs")),
        NoticeAction("Again", NoticeTap.RunAction("again", Map("n" -> "42")), stays = true, requiresUnlock = true),
        NoticeAction("Say", NoticeTap.RunAction("say"), input = true, hint = "Why?")))

    "have its actions as buttons, by their place" in {
      PushButton.parse(AppleNotice.look(notice, "New notification")("buttons")) shouldBe Vector(
        PushButton("0", "Open"),
        PushButton("1", "Again", background = true, requiresUnlock = true),
        PushButton("2", "Say", background = true, input = true, hint = "Why?"))
    }
    "keep what a press on it and on each button does, its path and whom it is for" in {
      val kept = AppleNotice.kept(notice, "n1", "s-1")
      kept("path") shouldBe "/runs/42"
      kept(PushMessage.onlyForKey) shouldBe "s-1"
      AppleNotice.tap(kept) shouldBe Some(NoticeTap.OpenApp("/runs/42"))
      AppleNotice.tap(kept, "1") shouldBe Some(NoticeTap.RunAction("again", Map("n" -> "42")))
      AppleNotice.tap(kept, "2") shouldBe Some(NoticeTap.RunAction("say"))
      AppleNotice.tap(kept, "3") shouldBe None
      (AppleNotice.stays(kept, "0"), AppleNotice.stays(kept, "1")) shouldBe ((false, true))
    }
    "do what its click does where it has no tap of its own" in {
      val kept = AppleNotice.kept(notice.copy(tap = None), "n1", "")
      AppleNotice.tap(kept) shouldBe None
      kept(AppleNotice.clickKey) shouldBe "n1"
      kept.contains("path") shouldBe false
      kept.contains(PushMessage.onlyForKey) shouldBe false
    }
    "tell of its being cleared only where it has a tag to tell it by" in {
      AppleNotice.look(notice.copy(tellsDismissal = true), "").get("dismissal") shouldBe Some("true")
      AppleNotice.look(notice.copy(tellsDismissal = true, tag = ""), "").get("dismissal") shouldBe None
    }
  }

  "A tap" should {
    "be read as it was written, whatever is in its words" in {
      List(NoticeTap.OpenApp("/a?b=\"c\""), NoticeTap.OpenApp(""), NoticeTap.RunAction("go", Map("x" -> "1", "y" -> "a, [b]")))
        .foreach(t => AppleNotice.read(AppleNotice.written(t)) shouldBe Some(t))
    }
    "be none where the text is something else" in {
      List("", "x", "[]", "[\"open\"]", "[\"fly\",\"/a\"]", "{\"open\":\"/a\"}").foreach(t => AppleNotice.read(t) shouldBe None)
    }
  }
}

package everyui.push

import everyui.async.Task
import everyui.background.{Background, BackgroundApp}
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** A data push shown in the app's own words (`BackgroundApp.onPushNotice`, `DataPushNotice`, 0.1.98): the app's notice
  * completed by the push's tag, path and group; the push's stand-in, its own words else the app's name and "New
  * notification", where the app asks for it, answers with nothing to show, or (where the push asks for one) does not
  * answer in time; nothing for `NoNotice`, nor for no answer from a push that asks for no stand-in, as before; the
  * stand-in key kept out of the app's data; `onPushNotice` reached where `onPush` was, `onPush` by default; a reply
  * not sent marked as such; and a picture given whole as a `data:` URL. */
class DataPushNoticeSpec extends AnyWordSpec with Matchers {
  private val sent = Map("dataOnly" -> "true", "title" -> "Voidcraft", "body" -> "New message", "tag" -> "c:42",
    "path" -> "/c/42", "conversationId" -> "42", "sealed" -> "q1w2", "noticeStandIn" -> "true")
  private val reply = PushButton("reply", "Reply", input = true, hint = "Reply to Ann")
  private val read = PushButton("read", "Mark read", background = true)
  private val words = PushMessage("Ann", "Lunch on Friday?", None, actions = Vector(reply, read),
    data = Map("conversationId" -> "42"),
    conversation = Some(PushConversation("42", senderName = "Ann", senderPicture = Some("data:image/png;base64,iVBO"))))

  "The app's notice" should {
    "be shown completed by the push's tag, path and group where it names none" in {
      val shown = DataPushNotice.shown(sent, Some(DataPushNotice.NoticeOf(words)), "Voidcraft", "New notification")
      shown.map(m => (m.title, m.body, m.tag, m.path, m.actions.map(_.id))) shouldBe
        Some(("Ann", "Lunch on Friday?", Some("c:42"), Some("/c/42"), Vector("reply", "read")))
      shown.flatMap(_.conversation).map(_.id) shouldBe Some("42")
      shown.map(_.data) shouldBe Some(Map("conversationId" -> "42"))
    }
    "keep its own tag, path and group" in {
      val own = words.copy(tag = Some("chat:42"), path = Some("/chats/42"), group = Some("team"))
      val kept = DataPushNotice.completed(sent + ("group" -> "g"), own)
      (kept.tag, kept.path, kept.group) shouldBe ((Some("chat:42"), Some("/chats/42"), Some("team")))
      DataPushNotice.completed(sent + ("group" -> "g"), words).group shouldBe Some("g")
    }
    "be kept to Reply and Mark read as a push's buttons, written back as it was" in {
      val m = DataPushNotice.completed(sent, words)
      PushMessage.of(m.fields).actions shouldBe Vector(reply, read)
      PushMessage.of(m.fields).conversation shouldBe m.conversation
    }
  }

  "The stand-in" should {
    "be the push's own words, its tag, path and data, where the app asks for it" in {
      val shown = DataPushNotice.shown(sent, Some(DataPushNotice.StandInNotice), "App", "New notification")
      shown.map(m => (m.title, m.body, m.tag, m.path)) shouldBe Some(("Voidcraft", "New message", Some("c:42"), Some("/c/42")))
      shown.map(_.data) shouldBe Some(Map("conversationId" -> "42", "sealed" -> "q1w2"))
    }
    "be shown where the app's notice has nothing to show" in {
      DataPushNotice.shown(sent, Some(DataPushNotice.NoticeOf(PushMessage("", "", None))), "App", "New")
        .map(_.title) shouldBe Some("Voidcraft")
    }
    "be shown where the app did not answer in time, if the push asks for one" in {
      DataPushNotice.shown(sent, None, "App", "New").map(_.body) shouldBe Some("New message")
      DataPushNotice.shown(sent - "noticeStandIn", None, "App", "New") shouldBe None
      DataPushNotice.shown(sent + ("noticeStandIn" -> "false"), None, "App", "New") shouldBe None
    }
    "be the app's name and the words given where the push has none of its own" in {
      val bare = Map("noticeStandIn" -> "true", "tag" -> "c:7", "sealed" -> "x")
      DataPushNotice.shown(bare, None, "Voidcraft", "New notification").map(m => (m.title, m.body, m.tag)) shouldBe
        Some(("Voidcraft", "New notification", Some("c:7")))
      DataPushNotice.standIn(Map("title" -> "Only a title"), "App", "New").body shouldBe ""
      DataPushNotice.standIn(Map("body" -> "Only a body"), "App", "New").title shouldBe "App"
    }
    "keep the push's buttons, so a reply typed into it still reaches the app" in {
      val withButtons = sent + ("actions" -> PushButton.json(Vector(reply, read)))
      DataPushNotice.standIn(withButtons, "App", "New").actions shouldBe Vector(reply, read)
    }
  }

  "Nothing" should {
    "be shown for NoNotice, whatever the push asks" in {
      DataPushNotice.shown(sent, Some(DataPushNotice.NoNotice), "App", "New") shouldBe None
    }
  }

  "The stand-in key" should {
    "be kept out of the app's data and of a push's" in {
      PushMessage.dataOf(sent).contains("noticeStandIn") shouldBe false
      PushMessage.of(sent).data.contains("noticeStandIn") shouldBe false
      DataPushNotice.wantsStandIn(Map("noticeStandIn" -> " true ")) shouldBe true
    }
  }

  "A data push arriving with the app not in front" should {
    def answered(app: BackgroundApp): (DataPushNotice, Vector[Map[String, String]]) = {
      var data = Vector.empty[Map[String, String]]
      val listener = Push.data.attach(d => data :+= d)
      Background.forget()
      Background.start(app)
      var answer: Option[DataPushNotice] = None
      try Push.dataArrived(sent, front = false).map(a => answer = Some(a)).start()
      finally {
        Push.data.reactions -= listener
        Background.forget()
      }
      (answer.getOrElse(fail("no answer")), data)
    }

    "reach onPushNotice with the push's keys as onPush has them, and answer its notice" in {
      var heard = Vector.empty[Map[String, String]]
      val app = new BackgroundApp {
        override def onPushNotice(data: Map[String, String]): Task[DataPushNotice] = Task {
          heard :+= data
          DataPushNotice.NoticeOf(words)
        }
      }
      answered(app) shouldBe ((DataPushNotice.NoticeOf(words), Vector.empty))
      heard shouldBe Vector(Map("title" -> "Voidcraft", "body" -> "New message", "tag" -> "c:42", "path" -> "/c/42",
        "conversationId" -> "42", "sealed" -> "q1w2"))
    }
    "run onPush by default, and show nothing, as before" in {
      var pushed = 0
      val app = new BackgroundApp {
        override def onPush(data: Map[String, String]): Task[Unit] = Task(pushed += 1)
      }
      answered(app) shouldBe ((DataPushNotice.NoNotice, Vector.empty))
      pushed shouldBe 1
    }
  }

  "A reply not sent" should {
    "be shown with the note before its words, the device's words where the app gives none" in {
      ReplyOutcome.failedText("", "Not sent", "See you then") shouldBe "Not sent: See you then"
      ReplyOutcome.failedText("Could not seal it", "Not sent", "See you then") shouldBe "Could not seal it: See you then"
      ReplyOutcome.ReplyFailed() shouldBe ReplyOutcome.ReplyFailed("")
    }
  }

  "A picture given whole" should {
    "be a data: URL of a picture in base64, not too long, and shown where a fetched one is" in {
      List("data:image/png;base64,iVBO", "DATA:image/jpeg;base64,/9j/", " data:image/webp;base64,UklG ",
        "data:image/gif;base64,R0lG").map(PushMessage.inlinePicture) shouldBe List.fill(4)(true)
      List("data:text/html;base64,PGI+", "data:image/png,raw", "data:image/svg+xml;base64,PHN2", "https://x.io/a.png",
        "data:image/png;base64," + "A" * PushMessage.inlineMost).map(PushMessage.inlinePicture) shouldBe List.fill(5)(false)
      PushMessage.fetchable("data:image/png;base64,iVBO") shouldBe false
      PushMessage.pictured("data:image/png;base64,iVBO") shouldBe true
      words.conversation.flatMap(_.shownSender) shouldBe Some("data:image/png;base64,iVBO")
      words.conversation.flatMap(_.fetchedSender) shouldBe None
      LargeIcon.person(Some("data:image/png;base64,iVBO"), None, None, "Ann").headOption shouldBe
        Some(LargeIcon.Picture("data:image/png;base64,iVBO"))
    }
  }
}

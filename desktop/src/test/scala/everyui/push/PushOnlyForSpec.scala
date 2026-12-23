package everyui.push

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** Who a push is for (`PushMessage.onlyFor`, 0.1.107): the rule that lets one through, its key read and written back,
  * and carried by what the app makes of a data push, so its notice is compared again as it is shown. */
class PushOnlyForSpec extends AnyWordSpec with Matchers {
  "A push" should {
    "be for whoever is there where it names no one, and else only for exactly the mark kept" in {
      PushMessage.isFor("", "") shouldBe true
      PushMessage.isFor("", "s-1") shouldBe true
      PushMessage.isFor("s-1", "s-1") shouldBe true
      List("", "s-2", "S-1", " s-1", "s-1 ", "s-", "s-11").foreach(kept => PushMessage.isFor("s-1", kept) shouldBe false)
      // a mark of spaces is a mark
      PushMessage.isFor(" ", "") shouldBe false
    }
    "name it under a key of its own, as it was sent, which is not its data" in {
      val sent = Map("title" -> "Ann", "body" -> "Lunch?", "onlyFor" -> " s-1", "room" -> "7")
      val m = PushMessage.of(sent)
      m.onlyFor shouldBe " s-1"
      m.data shouldBe Map("room" -> "7")
      m.fields shouldBe sent
      val none = PushMessage.of(Map("title" -> "Ann"))
      none.onlyFor shouldBe ""
      none.fields.keySet should not contain "onlyFor"
    }
    "name it beside what else says whether and how long it shows" in {
      val sent = Map("title" -> "Ann", "onlyFor" -> "s-1", "onlyIfShowing" -> "true", "noticeSet" -> "asks",
        "noticeSetMost" -> "3", "noticeTimeoutAfter" -> "3600", "room" -> "7")
      val m = PushMessage.of(sent)
      (m.onlyFor, m.onlyIfShowing, m.set, m.timeoutAfter) shouldBe ("s-1", true, Some(NoticeSet("asks", 3)), Some(3600.0))
      m.data shouldBe Map("room" -> "7")
      PushMessage.of(m.fields) shouldBe m
    }
    "be no data push for naming it, and hand it to the app where it is one" in {
      PushMessage.isData(Map("title" -> "Ann", "onlyFor" -> "s-1")) shouldBe false
      PushMessage.dataOf(Map("sync" -> "mail", "onlyFor" -> "s-1")) shouldBe Map("sync" -> "mail", "onlyFor" -> "s-1")
    }
  }

  "The notice of a data push" should {
    "be for whom the push was: the app's words, whatever they name, and the stand-in" in {
      val sent = Map("dataOnly" -> "true", "title" -> "Voidcraft", "body" -> "New message", "onlyFor" -> "s-1")
      def shown(answer: DataPushNotice): Option[String] =
        DataPushNotice.shown(sent, Some(answer), "App", "New").map(_.onlyFor)
      shown(DataPushNotice.NoticeOf(PushMessage("Ann", "Lunch?", None))) shouldBe Some("s-1")
      shown(DataPushNotice.NoticeOf(PushMessage("Ann", "Lunch?", None, onlyFor = "s-2"))) shouldBe Some("s-1")
      shown(DataPushNotice.StandInNotice) shouldBe Some("s-1")
      DataPushNotice.completed(Map.empty, PushMessage("Ann", "Lunch?", None, onlyFor = "s-2")).onlyFor shouldBe "s-2"
    }
  }
}

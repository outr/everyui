package everyui.push

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** What a push says of the notifications that stand already: an update alone ("onlyIfShowing"), a set with its most
  * ("noticeSet", "noticeSetMost") and a time ("noticeTimeoutAfter"), read from its keys, whatever a server sends, and
  * written back. */
class PushStandingSpec extends AnyWordSpec with Matchers {
  private def of(more: (String, String)*): PushMessage = PushMessage.of(Map("title" -> "Hi") ++ more)

  "A push" should {
    "say none of it where it names none, as before" in {
      val m = of("room" -> "7")
      (m.onlyIfShowing, m.set, m.timeoutAfter) shouldBe ((false, None, None))
      m.fields shouldBe Map("title" -> "Hi", "room" -> "7")
    }
    "be read from its keys, which are not its data" in {
      val m = of("onlyIfShowing" -> "true", "noticeSet" -> "questions", "noticeSetMost" -> "3",
        "noticeTimeoutAfter" -> "3600", "room" -> "7")
      m.onlyIfShowing shouldBe true
      m.set shouldBe Some(NoticeSet("questions", 3))
      m.timeoutAfter shouldBe Some(3600.0)
      m.data shouldBe Map("room" -> "7")
    }
    "be written back as it was sent" in {
      val sent = Map("title" -> "Hi", "onlyIfShowing" -> "true", "noticeSet" -> "questions", "noticeSetMost" -> "3",
        "noticeTimeoutAfter" -> "3600")
      PushMessage.of(sent).fields shouldBe sent
      val m = PushMessage("Hi", "", None, set = Some(NoticeSet("a", 2)), timeoutAfter = Some(0.5), onlyIfShowing = true)
      PushMessage.of(m.fields) shouldBe m
    }
    "take no set that is not one" in {
      of("noticeSet" -> "questions").set shouldBe None
      of("noticeSetMost" -> "3").set shouldBe None
      List("0", "-1", "two", "2.5", "99999999999", "").foreach { most =>
        of("noticeSet" -> "questions", "noticeSetMost" -> most).set shouldBe None
      }
      of("noticeSet" -> "questions", "noticeSetMost" -> "5000").set shouldBe Some(NoticeSet("questions", NoticeSet.limit))
    }
    "take no time that is not one" in {
      List("0", "-5", "NaN", "soon", "").foreach(t => of("noticeTimeoutAfter" -> t).timeoutAfter shouldBe None)
      of("noticeTimeoutAfter" -> "Infinity").timeoutAfter shouldBe Some(NoticeTime.longest)
      of("noticeTimeoutAfter" -> "1e300").timeoutAfter shouldBe Some(NoticeTime.longest)
      of("onlyIfShowing" -> "yes").onlyIfShowing shouldBe false
    }
  }

  "A set's most and a time" should {
    "be held to what Android can be asked" in {
      NoticeSet("a", 0).held shouldBe 1
      NoticeSet("a", 500).held shouldBe NoticeSet.limit
      NoticeTime.millis(0.0001) shouldBe Some(1L)
      NoticeTime.millis(60.0) shouldBe Some(60000L)
      NoticeTime.millis(-1.0) shouldBe None
      NoticeTime.fields(Double.NaN) shouldBe Map.empty
    }
  }
}

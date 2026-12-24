package everyui.push

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** What a notice's button says of itself (`NoticeAction`): which take words, which open the app to be unlocked and on
  * which Android, and what a reply is where nothing can be typed. */
class NoticeActionSpec extends AnyWordSpec with Matchers {
  private val run = NoticeTap.RunAction("reply", Map("id" -> "7"))
  private val open = NoticeTap.OpenApp("/mail/7")

  "A notice's button" should {
    "take no words, take the notice away and ask for no unlock unless it says so" in {
      val plain = NoticeAction("Read", run)
      plain.takesText shouldBe false
      plain.stays shouldBe false
      plain.opensToUnlock(30) shouldBe false
    }
    "take words only for an action, as one that opens the app has none to hand them to" in {
      NoticeAction("Reply", run, input = true).takesText shouldBe true
      NoticeAction("Open", open, input = true).takesText shouldBe false
    }
    "open the app to be unlocked before Android 12, as a push's does, where it would have run closed" in {
      val locked = NoticeAction("Approve", run, requiresUnlock = true)
      locked.opensToUnlock(30) shouldBe true
      locked.opensToUnlock(PushButton.unlockSdk) shouldBe false
      NoticeAction("Open", open, requiresUnlock = true).opensToUnlock(30) shouldBe false
    }
  }

  "A reply where nothing can be typed" should {
    "open the app where the notice does, and any other button do what it says" in {
      val actions = Vector(NoticeAction("Reply", run, input = true), NoticeAction("Read", run), NoticeAction("Open", open))
      Notice("Ann", tap = Some(NoticeTap.OpenApp("/ann")), actions = actions).plainActions.map(_.tap) shouldBe
        Vector(NoticeTap.OpenApp("/ann"), run, open)
    }
    "open the app alone where the notice opens nowhere" in {
      val reply = NoticeAction("Reply", run, input = true)
      reply.plain(None) shouldBe NoticeTap.OpenApp("")
      reply.plain(Some(NoticeTap.RunAction("other"))) shouldBe NoticeTap.OpenApp("")
    }
  }
}

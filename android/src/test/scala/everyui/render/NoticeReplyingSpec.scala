package everyui.render

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** Replies on their way to the app (`NoticeReplying`): one whose notification nothing was done with still spins once it
  * is answered, and one the app posted again or took away does not. */
class NoticeReplyingSpec extends AnyWordSpec with Matchers {
  private val at = ("tag:mail", 0)
  private val other = ("tag:other", 0)

  "A reply" should {
    "still spin once answered where its notification was left as it was" in {
      val replying = new NoticeReplying
      val n = replying.begin(at)
      replying.changed(other)
      replying.spins(at) shouldBe true
      replying.all shouldBe Set(at)
      replying.end(n) shouldBe true
      replying.spins(at) shouldBe false
      replying.all shouldBe Set.empty
    }
    "not where it was posted again or taken away meanwhile, and be kept from folding until it is answered" in {
      val replying = new NoticeReplying
      val n = replying.begin(at)
      replying.changed(at)
      replying.spins(at) shouldBe false
      replying.all shouldBe Set(at)
      replying.end(n) shouldBe false
    }
    "count apart from another typed into the same notification after it was posted again" in {
      val replying = new NoticeReplying
      val first = replying.begin(at)
      replying.changed(at)
      val second = replying.begin(at)
      replying.end(first) shouldBe false
      replying.all shouldBe Set(at)
      replying.end(second) shouldBe true
    }
    "be ended once, and take no word of a change from before it" in {
      val replying = new NoticeReplying
      replying.changed(at)
      val n = replying.begin(at)
      replying.end(n) shouldBe true
      replying.end(n) shouldBe false
    }
  }
}

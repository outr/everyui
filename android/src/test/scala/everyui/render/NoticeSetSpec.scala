package everyui.render

import everyui.push.NoticeSet
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** The plain rules of what stands in the shade (`NoticeSetRules`), apart from Android's classes: what Android shows with
  * what this process has just posted and taken away; which of a set go as one more is posted; and a swipe told from a
  * time run out. */
class NoticeSetSpec extends AnyWordSpec with Matchers {
  import NoticeSetRules.*

  private val now = 1000000L
  private val set = NoticeSet("questions", 3)
  private def one(tag: String, posted: Long, of: String = "questions"): NoticeStanding =
    NoticeStanding("tag:" + tag, 0, posted, of, tag)
  private def at(tag: String): (String, Int) = ("tag:" + tag, 0)
  private def folded(standing: List[NoticeStanding], posting: String, most: NoticeSet = set,
                     replying: Set[(String, Int)] = Set.empty): List[String] =
    leaving(standing, most, at(posting), replying).map(_.told)

  "What stands" should {
    "be what Android shows, whatever process posted it" in {
      standing(List(one("a", 10L), one("b", 20L)), Nil, Map.empty, now).map(_.told).toSet shouldBe Set("a", "b")
    }
    "count what was posted just now, once, as it was last posted" in {
      val fresh = one("a", now - 5L)
      standing(Nil, List(fresh), Map.empty, now) shouldBe List(fresh)
      standing(List(one("a", 10L)), List(fresh), Map.empty, now) shouldBe List(fresh)
    }
    "leave out what was taken away just now, though Android still shows it" in {
      standing(List(one("a", 10L)), Nil, Map(at("a") -> (now - 5L)), now) shouldBe Nil
      // posted again since
      standing(List(one("a", now - 1L)), Nil, Map(at("a") -> (now - 5L)), now).map(_.told) shouldBe List("a")
    }
    "take Android's word once both have had time to be done" in {
      standing(Nil, List(one("a", now - settles)), Map.empty, now) shouldBe Nil
      standing(List(one("a", 10L)), Nil, Map(at("a") -> (now - settles)), now).map(_.told) shouldBe List("a")
    }
  }

  "A set" should {
    "let the oldest go as one more is posted" in {
      folded(List(one("c", 30L), one("a", 10L), one("b", 20L)), "d") shouldBe List("a")
      folded(List(one("a", 10L), one("b", 20L)), "c") shouldBe Nil
    }
    "keep all as one of it is posted again" in {
      folded(List(one("a", 10L), one("b", 20L), one("c", 30L)), "a") shouldBe Nil
    }
    "count its own alone" in {
      folded(List(one("a", 10L, "mail"), one("b", 20L), one("c", 30L), one("e", 5L, "")), "d") shouldBe Nil
    }
    "come down to its most where more stand, the oldest first" in {
      folded(List(one("a", 10L), one("b", 20L), one("c", 30L)), "d", NoticeSet("questions", 1)) shouldBe List("a", "b", "c")
      folded(List(one("a", 10L)), "d", NoticeSet("questions", 0)) shouldBe List("a")
    }
    "never let one go whose reply is on its way: the next oldest does, or none" in {
      val all = List(one("a", 10L), one("b", 20L), one("c", 30L))
      folded(all, "d", replying = Set(at("a"))) shouldBe List("b")
      folded(all, "d", replying = Set(at("a"), at("b"), at("c"))) shouldBe Nil
    }
  }

  "Taking all away" should {
    "leave what says that something runs" in {
      stays(0, null) shouldBe false
      stays(0x10, "msg") shouldBe false
      stays(0x02, null) shouldBe true
      stays(0x40, "service") shouldBe true
      stays(0, "transport") shouldBe true
    }
  }

  "A notice's going" should {
    "be a swipe until its time runs out, and always where it has none" in {
      swiped(0L, now) shouldBe true
      swiped(now + 1L, now) shouldBe true
      swiped(now, now) shouldBe false
      swiped(now - 50L, now) shouldBe false
    }
  }
}

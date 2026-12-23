package everyui.render

import everyui.Color
import everyui.font.MaterialIcon
import everyui.push.{NoticeImportance, NoticeVisibility}
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** The plain rules of the heads of groups (`NoticeGroupRules`), apart from Android's classes: one head a group, a
  * server's summary before EveryUI's own and in its place, posted again only where it would look or stand otherwise,
  * and gone with the last of its group, however that went. */
class NoticeGroupSpec extends AnyWordSpec with Matchers {
  import NoticeGroupRules.*

  private val look = NoticeHead(own = true, channel = "questions", level = 3, look = "help||")
  private def child(tag: String, group: String): NoticeStanding = NoticeStanding(tag, 0, 10L, group = group)
  private def own(group: String, head: NoticeHead = look): NoticeStanding =
    NoticeStanding(headTag(group), headId, 10L, group = group, head = Some(head))
  private def server(tag: String, group: String): NoticeStanding =
    NoticeStanding(tag, 0, 20L, group = group, head = Some(NoticeHead(own = false, named = tag)))

  "A group" should {
    "have a head with its first, one alone too" in {
      needed(Nil, "q", look) shouldBe Some(look)
      // another group's is not its own, nor is one of its own without a head
      needed(List(own("mail"), child("a", "mail"), child("b", "q")), "q", look) shouldBe Some(look)
    }
    "have it posted once, not again with each of them" in {
      needed(List(own("q"), child("a", "q")), "q", look) shouldBe None
    }
    "have it as the latest looks, on the loudest of their channels" in {
      val standing = List(own("q"), child("a", "q"))
      val other = look.copy(look = "forum||")
      needed(standing, "q", other) shouldBe Some(other)
      val loud = look.copy(channel = "calls", level = 4)
      needed(standing, "q", loud) shouldBe Some(loud)
      needed(List(own("q", loud), child("a", "q")), "q", look) shouldBe None
      needed(List(own("q", loud), child("a", "q")), "q", other) shouldBe
        Some(other.copy(channel = "calls", level = 4))
    }
    "have a server's summary alone where there is one" in {
      needed(List(server("q", "q"), child("a", "q")), "q", look) shouldBe None
      needed(List(own("q"), server("sum", "q")), "q", look.copy(look = "forum||")) shouldBe None
      headOf(List(own("q"), server("sum", "q")), "q").map(_.tag) shouldBe Some("sum")
    }
    "be none for a notice by itself" in {
      needed(Nil, "", look) shouldBe None
      ended(List(child("a", ""), child("b", ""))) shouldBe Nil
    }
  }

  "A server's summary" should {
    "take the place of EveryUI's own head, and keep it" in {
      val asked = ("sum", 0)
      summaryAt(Nil, "q", "sum", asked) shouldBe asked
      summaryAt(List(own("mail"), child("a", "q")), "q", "sum", asked) shouldBe asked
      val slot = own("q").at
      summaryAt(List(own("q"), child("a", "q")), "q", "sum", asked) shouldBe slot
      val placed = NoticeStanding(slot._1, slot._2, 30L, group = "q", head = Some(NoticeHead(false, "sum")))
      summaryAt(List(placed, child("a", "q")), "q", "sum", asked) shouldBe slot
    }
    "be found by its tag wherever it stands, for a close" in {
      val placed = NoticeStanding(headTag("q"), headId, 30L, group = "q", head = Some(NoticeHead(false, "sum")))
      summaries(List(placed, own("mail"), child("sum", "q")), "sum") shouldBe List(placed)
      summaries(List(own("q")), "") shouldBe Nil
      summaries(List(own("q")), headTag("q")) shouldBe Nil
    }
    "stand though its group has none left: it says something itself" in {
      ended(List(server("sum", "q"))) shouldBe Nil
    }
  }

  "EveryUI's own head" should {
    "go with the last of its group, and not before" in {
      ended(List(own("q"), child("a", "q"), child("b", "q"))) shouldBe Nil
      ended(List(own("q"), child("b", "q"))) shouldBe Nil
      ended(List(own("q"))) shouldBe List(own("q"))
      ended(List(own("q"), own("mail"), child("a", "mail"))) shouldBe List(own("q"))
    }
    "go where the last was taken away just now, though Android still shows it" in {
      val now = 1000000L
      val standing = NoticeSetRules.standing(List(own("q"), child("a", "q")), Nil, Map(("a", 0) -> (now - 5L)), now)
      ended(standing) shouldBe List(own("q"))
    }
    "stay for one posted just now, which Android does not show yet" in {
      val now = 1000000L
      val fresh = child("a", "q").copy(posted = now - 5L)
      ended(NoticeSetRules.standing(List(own("q")), List(fresh), Map.empty, now)) shouldBe Nil
    }
    "stay while Android shows the last for a reply being typed" in {
      ended(List(own("q"), child("a", "q").copy(over = true))) shouldBe Nil
    }
  }

  "A look" should {
    "be told from another by its icon, its colour and what a locked screen shows" in {
      val one = NoticeGroupLook("q", NoticeImportance.Default, Some(MaterialIcon.Mail), Some(Color.fromHex("0ea5e9")),
        None)
      one.words shouldBe one.copy(channel = "other").words
      val others = List(one.copy(icon = None), one.copy(color = None),
        one.copy(visibility = Some(NoticeVisibility.SecretNotice)),
        one.copy(visibility = Some(NoticeVisibility.PrivateNotice(Some("Example")))))
      (one :: others).map(_.words).distinct.size shouldBe 5
    }
  }
}

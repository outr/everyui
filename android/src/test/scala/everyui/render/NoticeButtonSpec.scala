package everyui.render

import everyui.push.NoticeTap
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** What tells one press on a notice from another (`NoticeButtonRules`): what it does, so that a notice drawn again in
  * place shares an intent with the one before only where the press is the same. */
class NoticeButtonSpec extends AnyWordSpec with Matchers {
  import NoticeButtonRules.*

  "A press" should {
    "be the same from one drawing to the next, however its args are ordered" in {
      said(NoticeTap.RunAction("item", Map("a" -> "1", "b" -> "2")), "s1") shouldBe
        said(NoticeTap.RunAction("item", Map("b" -> "2", "a" -> "1")), "s1")
    }
    "be another where it does another thing, or is for another person" in {
      val all = List(said(NoticeTap.RunAction("item", Map("a" -> "1")), ""), said(NoticeTap.RunAction("item", Map("a" -> "2")), ""),
        said(NoticeTap.RunAction("item"), ""), said(NoticeTap.RunAction("item", Map("a" -> "1")), "s1"),
        said(NoticeTap.OpenApp("item"), ""), said(NoticeTap.RunAction("ite", Map("ma" -> "1")), ""),
        said(NoticeTap.RunAction("item", Map("a1" -> "")), ""))
      all.distinct.size shouldBe all.size
    }
    "be another where it is typed into, opens the app to be unlocked, or leaves the notice standing" in {
      val tap = NoticeTap.RunAction("reply")
      val all = for (how <- List("reply", "unlock /a", "unlock /b", "press"); stays <- List(true, false))
        yield said(tap, how, stays, "")
      all.distinct.size shouldBe all.size
    }
  }

  "A button's identifier" should {
    "be no other's, of any notice" in {
      val all = for (key <- List("tag:a", "tag:a:1", "n1"); n <- 0 to 3; does <- List("x", "1:x"))
        yield identifier(key, n, does)
      all.distinct.size shouldBe all.size
    }
  }
}

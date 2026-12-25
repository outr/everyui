package everyui.launcher

import everyui.push.PushConversation
import everyui.widget.WidgetPicture
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** How the launcher's one list is shared between the app's shortcuts and the conversations' (`ShortcutBudget`). */
class ShortcutBudgetSpec extends AnyWordSpec with Matchers {
  private def app(ids: String*): Vector[String] = ids.toVector.map(ShortcutBudget.named)
  private def talks(ids: String*): Vector[String] = ids.toVector.map(PushConversation.shortcutId)
  // in order, each at its rank
  private def list(ids: Vector[String]): Vector[(String, Int)] = ids.zipWithIndex
  private def shortcut(id: String, label: String = "Ada"): LauncherShortcut =
    LauncherShortcut(id, label, picture = WidgetPicture.Asset("ada.png"), path = "/chat/new/" + id)

  "An id" should {
    "be the app's own where it is one of its shortcuts'" in {
      ShortcutBudget.own(ShortcutBudget.named("ada")) shouldBe Some("ada")
      ShortcutBudget.own(PushConversation.shortcutId("ada")) shouldBe None
      ShortcutBudget.own("ada") shouldBe None
    }
  }

  "The shortcuts that can be shown" should {
    "have an id and a label, and be the first of their id, in order" in {
      ShortcutBudget.usable(Vector(shortcut("b"), shortcut(""), shortcut("a"), shortcut("c", " "), shortcut("b", "Bo")))
        .shouldBe(Vector(shortcut("b"), shortcut("a")))
    }
  }

  "The places" should {
    "be the launcher's, less the manifest's and any that are neither's" in {
      ShortcutBudget.free(15, 0, Vector.empty) shouldBe 15
      ShortcutBudget.free(15, 2, list(app("a") ++ talks("x") :+ "other")) shouldBe 12
      ShortcutBudget.free(4, 6, Vector.empty) shouldBe 0
    }
    "be the app's, with a few left for conversations where Android has them" in {
      ShortcutBudget.app(15, conversations = true) shouldBe 10
      ShortcutBudget.app(30, conversations = true) shouldBe 25
      ShortcutBudget.app(5, conversations = true) shouldBe 4
      ShortcutBudget.app(2, conversations = true) shouldBe 1
      ShortcutBudget.app(1, conversations = true) shouldBe 1
      ShortcutBudget.app(0, conversations = true) shouldBe 0
      ShortcutBudget.app(5, conversations = false) shouldBe 5
    }
    "be the conversations' where the app has none, and never the app's" in {
      ShortcutBudget.conversations(15, list(talks("x", "y"))) shouldBe 15
      ShortcutBudget.conversations(15, list(app("a", "b") ++ talks("x"))) shouldBe 13
    }
    "leave a conversation one whatever the app shows, from two on" in {
      (2 to 40).foreach { free =>
        val shown = ShortcutBudget.app(free, conversations = true)
        withClue(free.toString)(ShortcutBudget.conversations(free, list(app((1 to shown).map(_.toString)*))) should be >= 1)
      }
    }
  }

  "A change of the list" should {
    "show what is asked, in order, and take away the app's others alone" in {
      ShortcutBudget.plan(app("c", "a"), list(app("a", "b") ++ talks("x") :+ "other"), 14, conversations = true) shouldBe
        ShortcutPlan(app("c", "a"), app("b"), Vector.empty)
    }
    "show no more than fit" in {
      ShortcutBudget.plan(app("a", "b", "c", "d", "e"), Vector.empty, 5, conversations = true).shown shouldBe
        app("a", "b", "c", "d")
    }
    "take the conversations heard from longest ago, down to the places left for them" in {
      val have = list(talks("x", "y", "z", "w"))
      ShortcutBudget.plan(app("a", "b"), have, 5, conversations = true).evicted shouldBe talks("w")
      ShortcutBudget.plan(app("a", "b", "c", "d"), have, 5, conversations = true).evicted shouldBe talks("y", "z", "w")
    }
    "empty the app's own and nothing else" in {
      ShortcutBudget.plan(Vector.empty, list(app("a") ++ talks("x")), 15, conversations = true) shouldBe
        ShortcutPlan(Vector.empty, app("a"), Vector.empty)
    }
  }

  "The conversations" should {
    "go behind the app's shortcuts, each in its order, where they came out mixed" in {
      val mixed = list(Vector(app("a").head, talks("x").head, app("b").head, talks("y").head))
      ShortcutBudget.behind(mixed) shouldBe talks("x", "y").zip(Vector(4, 5))
    }
    "stay where they are behind already, or with none of the app's" in {
      ShortcutBudget.behind(list(app("a", "b") ++ talks("x", "y"))) shouldBe Vector.empty
      ShortcutBudget.behind(list(talks("x", "y"))) shouldBe Vector.empty
      ShortcutBudget.behind(list(app("a"))) shouldBe Vector.empty
    }
  }
}

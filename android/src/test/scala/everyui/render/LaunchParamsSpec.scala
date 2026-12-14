package everyui.render

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** What an intent says to the app (`LaunchParams`), the same for the launch it started with and for one that reaches it
  * running: its extras that are text, numbers or Booleans, as text, and its data; where a plain launch goes; and which
  * activities made anew in a running process are told of their intent, Voidcraft's warm launch with an extra having
  * reached the app's activity and nothing reading it. */
class LaunchParamsSpec extends AnyWordSpec with Matchers {
  "An intent's parameters" should {
    "be its text, numbers and Booleans as text" in {
      LaunchParams.of(Map("open" -> "/settings", "count" -> 3, "big" -> 5000000000L, "on" -> true, "ratio" -> 0.5,
        "letter" -> 'x', "styled" -> new java.lang.StringBuilder("words")), None) shouldBe
        Map("open" -> "/settings", "count" -> "3", "big" -> "5000000000", "on" -> "true", "ratio" -> "0.5",
          "letter" -> "x", "styled" -> "words")
    }
    "leave out what is no text, number or Boolean" in {
      LaunchParams.of(Map("open" -> "/a", "bundle" -> new Object, "names" -> Array("a.jpg")), None) shouldBe
        Map("open" -> "/a")
    }
    "carry its data as 'data', unless an extra is named so" in {
      LaunchParams.of(Map("open" -> "/a"), Some("voidcraft://chat/42")) shouldBe
        Map("open" -> "/a", "data" -> "voidcraft://chat/42")
      LaunchParams.of(Map("data" -> "mine"), Some("voidcraft://chat/42")) shouldBe Map("data" -> "mine")
      LaunchParams.of(Map.empty, Some("")) shouldBe Map.empty
    }
    "be none for the launcher's icon again" in {
      LaunchParams.of(Map.empty, None) shouldBe Map.empty
    }
  }

  "A launch of the running app" should {
    "go to its path as a cold launch starts there" in {
      LaunchParams.path(Map("path" -> "/chats/42", "open" -> "x")) shouldBe Some("/chats/42")
      LaunchParams.path(Map("path" -> "")) shouldBe None
      LaunchParams.path(Map("open" -> "/chats/42")) shouldBe None
    }
    "leave the path to a tap of EveryUI's own or of Firebase's, which goes there itself" in {
      LaunchParams.path(Map("path" -> "/a", "everyui.push" -> "true")) shouldBe None
      LaunchParams.path(Map("path" -> "/a", "everyui.widget" -> "true")) shouldBe None
      LaunchParams.path(Map("path" -> "/a", "everyui.notice" -> "tag:x")) shouldBe None
      LaunchParams.path(Map("path" -> "/a", "google.message_id" -> "0:1")) shouldBe None
    }
  }

  "An activity made anew in the running process" should {
    "be told of its intent where it was launched" in {
      LaunchParams.fresh(restored = false, flags = 0x10000000) shouldBe true
    }
    "not where it is made again from its saved state, or brought back from the recent apps" in {
      LaunchParams.fresh(restored = true, flags = 0) shouldBe false
      LaunchParams.fresh(restored = false, flags = 0x10000000 | LaunchParams.fromHistory) shouldBe false
      LaunchParams.fromHistory shouldBe 0x00100000
    }
  }
}

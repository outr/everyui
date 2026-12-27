package everyui.render

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** What an intent says to the app (`LaunchParams`), the same for the launch it started with and for one that reaches it
  * running: its extras that are text, numbers or Booleans, as text, and its data; where a plain launch goes; and which
  * activities made anew in a running process are told of their intent, Voidcraft's warm launch with an extra having
  * reached the app's activity and nothing reading it. */
class LaunchParamsSpec extends AnyWordSpec with Matchers {
  "What EveryUI says to itself in an intent" should {
    "be read only where this installation sealed it" in {
      val names = Set("path", "open", "everyui.seal", "everyui.push", "everyui.push.action")
      LaunchParams.dropped(names, trusted = true) shouldBe Set("everyui.seal")
      LaunchParams.dropped(names, trusted = false) shouldBe Set("everyui.seal", "everyui.push", "everyui.push.action")
      LaunchParams.dropped(Set("path", "open"), trusted = false) shouldBe Set.empty
    }
  }

  "The words that count" should {
    "be the app's to say, but for EveryUI's own and the path of its own tap" in {
      val said = Map("path" -> "/a", "debug" -> "all", "open" -> "x")
      LaunchParams.counted(said, _ => true) shouldBe said
      LaunchParams.counted(said, n => n == "path" || n == "data") shouldBe Map("path" -> "/a")
      LaunchParams.counted(said, _ => false) shouldBe Map.empty
      LaunchParams.counted(said + ("everyui.widget" -> "true"), _ => false) shouldBe
        Map("path" -> "/a", "everyui.widget" -> "true")
    }
  }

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

  "An activity being made" should {
    "wait for its new intents where the process ended and its state was kept" in {
      LaunchParams.waits(restored = true, running = false) shouldBe true
    }
    "not on a first launch, nor where the app is running already (turned, or taken away to make room)" in {
      LaunchParams.waits(restored = false, running = false) shouldBe false
      LaunchParams.waits(restored = true, running = true) shouldBe false
      LaunchParams.waits(restored = false, running = true) shouldBe false
    }
  }

  "A launch" should {
    "place the app by a path, whoever's tap it is" in {
      LaunchParams.places(Map("path" -> "/quick"), None) shouldBe true
      LaunchParams.places(Map("path" -> "/quick", "everyui.widget" -> "true"), None) shouldBe true
      LaunchParams.places(Map("path" -> "/a", "google.message_id" -> "0:1"), None) shouldBe true
    }
    "place it by a link the app opens" in {
      LaunchParams.places(Map("data" -> "voidcraft://chat/42"), Some("voidcraft://chat/42")) shouldBe true
    }
    "not place it with neither: the launcher's icon, a widget with no path, an extra of the app's" in {
      LaunchParams.places(Map.empty, None) shouldBe false
      LaunchParams.places(Map("everyui.widget" -> "true", "path" -> ""), None) shouldBe false
      LaunchParams.places(Map("open" -> "/a"), None) shouldBe false
      LaunchParams.places(Map("data" -> "mine"), None) shouldBe false
      LaunchParams.places(Map("everyui.push" -> "true"), Some("x:1")) shouldBe false
    }
  }

  "A process started again for an activity Android kept" should {
    "go on from where it was where it is returned to, or launched to nowhere in particular" in {
      LaunchParams.startsAt(Nil) shouldBe -1
      LaunchParams.startsAt(List(false)) shouldBe -1
    }
    "start afresh at the launch that says where, the last of several" in {
      LaunchParams.startsAt(List(true)) shouldBe 0
      LaunchParams.startsAt(List(true, true)) shouldBe 1
      LaunchParams.startsAt(List(false, true, false)) shouldBe 1
    }
  }
}

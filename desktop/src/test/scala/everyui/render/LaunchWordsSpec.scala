package everyui.render

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** Which of a launch's words count (`Platform.launchWords`): for `launchArg`, for what EveryUI reads itself, and for a
  * launch told to the running app. */
class LaunchWordsSpec extends AnyWordSpec with Matchers {
  private def launched[A](args: (String, String)*)(f: => A): A = {
    val (had, froze) = (Host.args, Host.freeze)
    Host.args = args.toMap
    try f
    finally {
      Host.args = had
      Host.freeze = froze
      Platform.launchWords = _ => true
    }
  }

  "A launch's words" should {
    "all count until the app says otherwise" in launched("debug" -> "perf", "path" -> "/a") {
      Host.freeze = 2.0
      Platform.launchArg("debug") shouldBe "perf"
      Platform.launchArg("path") shouldBe "/a"
      Platform.freezeSeconds() shouldBe 2.0
    }
    "be answered only where the app says they count" in launched("debug" -> "perf", "path" -> "/a") {
      Host.freeze = 2.0
      Platform.launchWords = name => name == "path"
      Platform.launchArg("debug") shouldBe ""
      Platform.launchArg("path") shouldBe "/a"
      Platform.freezeSeconds() shouldBe -1.0
    }
    "be told to the running app so too, and a launch that says nothing else not at all" in launched() {
      var heard = List.empty[Map[String, String]]
      val stop = Platform.onLaunch(p => heard = heard :+ p)
      Platform.launchWords = name => name == "path"
      Platform.launched(Map("path" -> "/b", "debug" -> "all"))
      Platform.launched(Map("debug" -> "all"))
      stop()
      heard shouldBe List(Map("path" -> "/b"))
    }
    "all be answered by a build made to be tried, where the app says so, and by no other" in launched("debug" -> "perf") {
      Platform.launchWords = name => Platform.debugBuild || name == "path"
      Platform.launchArg("debug") shouldBe ""
      System.setProperty("everyui.debugBuild", "true")
      try Platform.launchArg("debug") shouldBe "perf"
      finally System.clearProperty("everyui.debugBuild")
    }
  }
}

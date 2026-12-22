package everyui.render

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** An embed's file not among the program's resources (Voidcraft's JVM app, 2026-12-22: its Terminal and Monaco pages
  * unpacked from sources jars, which carry none of them, and Chromium's own ERR_FILE_NOT_FOUND in their place): what
  * carries each of EveryUI's own, by where it is under the resources, and the page a guest shows in place of its own. */
class QtWebGuestsMissingSpec extends AnyWordSpec with Matchers {
  "QtWebGuests.carrier" should {
    "name the artifacts that carry Monaco's, the terminal's and the call page's files, on both editions" in {
      QtWebGuests.carrier("/everyui-monaco/0.57.0/host.html") shouldBe
        "everyui-monaco-qt (Scala Native) or everyui-monaco-qt-jvm (JVM)"
      QtWebGuests.carrier("everyui-terminal/6.0.0/xterm.js") shouldBe
        "everyui-terminal-qt (Scala Native) or everyui-terminal-qt-jvm (JVM)"
      QtWebGuests.carrier("/everyui-qt-web/call/page.html") shouldBe
        "everyui-qt-web (Scala Native) or everyui-qt-jvm-web (JVM)"
    }
    "say so in general for an app's own site" in {
      QtWebGuests.carrier("/myapp/index.html") shouldBe "the artifact that carries the embed's files"
    }
  }

  "QtWebGuests.missingPage" should {
    "be a page naming the file and what carries it, with nothing of the name taken as markup" in {
      val page = new String(QtWebGuests.missingPage("/everyui-terminal/6.0.0/host.html"), "UTF-8")
      page should startWith("<!DOCTYPE html>")
      page should include("<code>everyui-terminal/6.0.0/host.html</code>")
      page should include("everyui-terminal-qt-jvm (JVM)")
      val odd = new String(QtWebGuests.missingPage("/site/<b>&.html"), "UTF-8")
      odd should include("site/&lt;b&gt;&amp;.html")
      odd should not include "<b>"
    }
  }
}

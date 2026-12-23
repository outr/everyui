package everyui.sbt

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** The web app's worker and the keys a push says of the notifications that stand already ("onlyIfShowing", "noticeSet",
  * "noticeSetMost", "noticeTimeoutAfter"), which are Android's: the push's own, so none is handed to a window as the
  * app's data. */
class WebAppStandingSpec extends AnyWordSpec with Matchers {
  "The worker" should {
    "take the keys as the push's own, before it reads any" in {
      val worker = WebApp.worker("abc123")
      val named = worker.indexOf("KEYS.push('onlyIfShowing', 'noticeSet', 'noticeSetMost', 'noticeTimeoutAfter');")
      named should be > worker.indexOf("const KEYS = [")
      named should be < worker.indexOf("const read = m =>")
    }
  }
}

package everyui.render

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** What a notice's handler may still post (`NoticeHandlers`): nothing by its notice's name once who it began for has
  * signed out, for as long as it is on. */
class NoticeHandlersSpec extends AnyWordSpec with Matchers {
  "A notice" should {
    "be posted while no handler of it is on, or its person is here" in {
      val handlers = new NoticeHandlers
      handlers.allows("mail") shouldBe true
      handlers.begin("mail", () => true)
      handlers.allows("mail") shouldBe true
    }
    "not be posted by a handler whose person left, until that has ended" in {
      val gate = new NoticeGate
      val handlers = new NoticeHandlers
      val before = gate.departures
      val n = handlers.begin("mail", () => gate.departures == before)
      // all closed is not a sign-out: a handler that closes them may show one after
      gate.close(())
      handlers.allows("mail") shouldBe true
      gate.leave(())
      handlers.allows("mail") shouldBe false
      handlers.allows("other") shouldBe true
      handlers.end(n)
      handlers.allows("mail") shouldBe true
    }
  }
}

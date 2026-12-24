package everyui.qt

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** What the layer tells of a WebView's page reaches what listens for it on its node (`Host.handle`): a security key's
  * request (which until 0.1.111 no handler was given, so its dialog never came), its address, and a navigation asked of,
  * whose answer goes back to the layer. */
class HostWebEventsSpec extends AnyWordSpec with Matchers with OnQtThread {
  QtLayerSpec.started
  // (no node of this number is ever made)
  private val node = Long.MaxValue - 7L

  "The program's side of a WebView's events" should {
    "be told a security key's request, with its state and its words" in OnQtThread.run {
      var heard = List.empty[(Int, String)]
      Host.onNodeEvent(node, Ids.WebAuth, (state, _, text) => heard = heard :+ (state.toInt -> text))
      Host.handle(node, Ids.WebAuth, 3.0, 0.0, "example.com")
      Host.forget(node)
      heard shouldBe List(3 -> "example.com")
    }
    "be told where a page has gone" in OnQtThread.run {
      var heard = List.empty[(Double, String)]
      Host.onNodeEvent(node, Ids.WebAddress, (own, _, text) => heard = heard :+ (own -> text))
      Host.handle(node, Ids.WebAddress, 0.0, 0.0, "https://example.com/two")
      Host.forget(node)
      heard shouldBe List(0.0 -> "https://example.com/two")
    }
    "answer a navigation asked of, and take none once its node is let go" in OnQtThread.run {
      Host.onNodeAsked(node, Ids.WebAsk, _.endsWith("/done"))
      Host.handle(node, Ids.WebAsk, 0.0, 0.0, "https://example.com/done") shouldBe 1
      Host.handle(node, Ids.WebAsk, 0.0, 0.0, "https://example.com/two") shouldBe 0
      Host.forget(node)
      Host.handle(node, Ids.WebAsk, 0.0, 0.0, "https://example.com/done") shouldBe 0
    }
  }
}

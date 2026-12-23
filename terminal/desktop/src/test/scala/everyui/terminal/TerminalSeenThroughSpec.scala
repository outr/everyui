package everyui.terminal

import everyui.component.{Embed, WebView}

/** What the JavaFX desktop says of a translucent ground (`Terminal.seenThrough`, `Embed.seenThrough`,
  * `WebView.seenThrough`): a terminal's shows what is behind it, as its web view's page fill is clear
  * (TerminalGroundSpec shows it); a WebView's cannot, as no engine shows a WebView's page here, and it says why. */
class TerminalSeenThroughSpec extends TerminalFxSpec {
  "A terminal on the JavaFX desktop" should {
    "be seen through, with no reason it is not, as every embed is" in {
      fx((Terminal.seenThrough, Terminal.whyNotSeenThrough)) shouldBe ((true, None))
      fx(Terminal.whyNotPaintedGround) shouldBe None
      fx((Embed.seenThrough, Embed.whyNotSeenThrough)) shouldBe ((true, None))
    }
  }

  "A WebView on the JavaFX desktop" should {
    "not be seen through, and say why" in {
      val (seen, why) = fx((WebView.seenThrough, WebView.whyNotSeenThrough))
      seen shouldBe false
      why.exists(_.nonEmpty) shouldBe true
    }
  }
}

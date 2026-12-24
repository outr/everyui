package everyui.render

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** What a page's address is said to be (PageAddress): the engine's, but the app's own pages as the app gave them. */
class PageAddressSpec extends AnyWordSpec with Matchers {
  private val site = "https://example.com/start"
  private val held = "https://everyui-sandbox.invalid/source/3"
  private val asset = "file:///android_asset/help/index.html"

  "PageAddress" should {
    "say a site's address as the engine has it, wherever it went" in {
      PageAddress.said("https://example.com/start/", site, site) should be(Some("https://example.com/start/"))
      PageAddress.said("https://other.example/done?code=1#x", site, site) should be(Some("https://other.example/done?code=1#x"))
    }
    "say a page of the app's own as the app gave it, never the address it was served at" in {
      PageAddress.said(held, held, "everyui-file:7") should be(Some("everyui-file:7"))
      PageAddress.said(held + "#part", held, "everyui-file:7") should be(Some("everyui-file:7"))
      PageAddress.said(asset, asset, "/help/index.html") should be(Some("/help/index.html"))
      PageAddress.said("data:text/html,x", "data:text/html,x", "data:text/html,x") should be(Some("data:text/html,x"))
    }
    "say an asset a page of the app's own went to as the app would give it, and nothing of another of its addresses" in {
      PageAddress.said("file:///android_asset/help/two.html", asset, "/help/index.html") should be(Some("/help/two.html"))
      PageAddress.said("https://everyui-sandbox.invalid/source/2", held, "everyui-file:7") should be(None)
    }
    "say nothing for no address, or for the blank page a view was made ready with" in {
      PageAddress.said(null, site, site) should be(None)
      PageAddress.said("", site, site) should be(None)
      PageAddress.said("about:blank", site, site) should be(None)
      PageAddress.said("about:blank", "about:blank", "about:blank") should be(Some("about:blank"))
    }
  }
}

package everyui.render

/** What a page's address is said to be (`everyui.component.WebView.address`): the engine's own, but for a page of the
  * app's own, which the engine was handed at an address it need not know of (an asset's `file:///android_asset/…`, a
  * `Files.source`'s under WebSandbox.Host), said as the app gave it. */
object PageAddress {
  /** `url`, which the engine says its page is at now, as the app is told it: `source`, what the app gave the view, where
    * it is what was loaded for it (`loaded`) at an address of EveryUI's or the device's own, or a `data:` address (a page
    * may not take the view to one, so it is the app's); None for nothing to say: no address, and the blank page a view
    * was made ready with (WebWarm). Its fragment left out of the comparison. */
  def said(url: String, loaded: String, source: String): Option[String] = {
    def bare(s: String): String = s.takeWhile(_ != '#')
    if (url == null || url.isEmpty) None
    else if (url == "about:blank" && source != url) None
    else if (url.regionMatches(true, 0, "data:", 0, 5)) Some(source)
    else if (inner(url) && bare(url) == bare(loaded)) Some(source)
    // (one of ours that is not the page asked for: a page of the app's own that went to another beside it)
    else if (url.startsWith(assets)) Some("/" + url.substring(assets.length))
    else if (inner(url)) None
    else Some(url)
  }

  private val assets = "file:///android_asset/"
  private def inner(url: String): Boolean =
    url.startsWith(assets) || url.startsWith("https://" + host + "/") || url.startsWith("http://" + host + "/")
  private val host = "everyui-sandbox.invalid"
}

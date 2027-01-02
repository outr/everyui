package everyui.render

import android.graphics.Bitmap
import android.webkit.{WebResourceRequest, WebResourceResponse, WebView, WebViewClient}

/** A WebView's page as the engine shows it (`everyui.component.WebView.painted`, `loaded`), told to its WebSandbox: a
  * load begun, its first frame committed to be drawn (`onPageCommitVisible`, API 23, this build's least), and its load
  * finished, whether it loaded or not. Its links stay in the view, as a client of any kind keeps them (WebSandbox). A
  * `Files.source` shown is answered here at its own address under WebSandbox.Host, a stream of its file
  * (`WebSandbox.answer`); everything else is fetched as the engine fetches it. A sandboxed page's client is
  * SandboxClient, which is one of these.
  *
  * Where its page has gone is told as each navigation of its top document commits (`doUpdateVisitedHistory`, which what
  * its script puts there without loading comes to as well: `WebView.address`), and the app asked of each it is about to
  * make (`WebView.stopAt`): a link's, a script's, a form's by GET, a redirect's hops and an address of an app's own scheme
  * by `shouldOverrideUrlLoading`, on the main thread before anything is sent; a form's by POST, which Android does not
  * ask that of, as the engine comes to fetch it (`shouldInterceptRequest`, on a thread of the engine's, which waits for
  * the main thread's answer: PageQuestion), one taken answered with a 204, for which the engine leaves the page as it
  * was. A redirect that keeps a POST a POST (307, 308) is told by neither. */
class PageClient(sandbox: WebSandbox) extends WebViewClient {
  override def onPageStarted(view: WebView, url: String, favicon: Bitmap): Unit = {
    PagePixels.of(view).started()
    sandbox.started()
  }

  override def onPageCommitVisible(view: WebView, url: String): Unit = {
    PagePixels.of(view).came(guest = false)
    sandbox.committed()
  }

  // (asked again: a page's script may have put its viewport there since)
  override def onPageFinished(view: WebView, url: String): Unit = {
    PagePixels.of(view).came(guest = false)
    sandbox.finished()
  }

  override def doUpdateVisitedHistory(view: WebView, url: String, reload: Boolean): Unit = {
    super.doUpdateVisitedHistory(view, url, reload)
    sandbox.at(url)
  }

  override def shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
    request.isForMainFrame && sandbox.asks && sandbox.takes(request.getUrl.toString)

  override def shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse =
    if (request.getUrl.getHost == WebSandbox.Host) sandbox.answer(request)
    else if (request.isForMainFrame && request.getMethod != "GET" && sandbox.asks) {
      val url = request.getUrl.toString
      val main = new android.os.Handler(android.os.Looper.getMainLooper)
      if (new PageQuestion(f => { main.post(() => f()); () }, PageClient.Wait).answered(() => sandbox.takes(url)))
        new WebResourceResponse("text/plain", "UTF-8", 204, "No Content", new java.util.HashMap[String, String](),
          new java.io.ByteArrayInputStream(Array.emptyByteArray))
      else null
    }
    else null
}

object PageClient {
  /** The seconds a thread of the engine's waits for the main thread to answer of a navigation; then it is stopped. */
  val Wait: Double = 10.0
}

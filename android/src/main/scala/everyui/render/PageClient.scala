package everyui.render

import android.graphics.Bitmap
import android.webkit.{WebResourceRequest, WebResourceResponse, WebView, WebViewClient}

/** A WebView's page as the engine shows it (`everyui.component.WebView.painted`, `loaded`), told to its WebSandbox: a
  * load begun, its first frame committed to be drawn (`onPageCommitVisible`, API 23, this build's least), and its load
  * finished, whether it loaded or not. Its links stay in the view, as a client of any kind keeps them (WebSandbox). A
  * `Files.source` shown is answered here at its own address under WebSandbox.Host, a stream of its file
  * (`WebSandbox.answer`); everything else is fetched as the engine fetches it. A sandboxed page's client is
  * SandboxClient, which is one of these. */
class PageClient(sandbox: WebSandbox) extends WebViewClient {
  override def onPageStarted(view: WebView, url: String, favicon: Bitmap): Unit = sandbox.started()

  override def onPageCommitVisible(view: WebView, url: String): Unit = sandbox.committed()

  override def onPageFinished(view: WebView, url: String): Unit = sandbox.finished()

  override def shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse =
    if (request.getUrl.getHost == WebSandbox.Host) sandbox.answer(request) else null
}

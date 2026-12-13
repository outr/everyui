package everyui.render

import android.webkit.{WebResourceRequest, WebResourceResponse, WebView}

/** What a sandboxed page may load (WebSandbox), framed: its framing document's address answered here, never fetched
  * (an asset of the app's or a `Files.source`'s bytes for the frame, nothing else); the view itself sent nowhere but
  * there, so a new window or a top navigation the page may make is shown in its frame (`reframe`), and only to a page
  * (`http:`, `https:`, `data:`, `blob:`, `about:`), never out to whatever the device would hand the rest to; and,
  * without `forms`, a page posted in place of the framing one (a form sent by POST) is answered with nothing. */
class SandboxClient(forms: Boolean, sandbox: WebSandbox) extends PageClient(sandbox) {
  override def shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = {
    val url = request.getUrl
    if (url.getHost == WebSandbox.Host) false
    else {
      if (SandboxClient.pages.contains(Option(url.getScheme).getOrElse("").toLowerCase)) sandbox.reframe(url.toString)
      true
    }
  }

  override def shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse = {
    val url = request.getUrl
    if (url.getHost == WebSandbox.Host) {
      val path = Option(url.getPath).getOrElse("").stripPrefix("/")
      sandbox.served(path) match {
        case Some((in, mime)) => new WebResourceResponse(mime, "UTF-8", in)
        case None => new WebResourceResponse("text/plain", "UTF-8", 404, "Not Found",
          new java.util.HashMap[String, String](), new java.io.ByteArrayInputStream(Array.emptyByteArray))
      }
    }
    else if (forms || !request.isForMainFrame || request.getMethod != "POST") null
    else new WebResourceResponse("text/plain", "UTF-8", 403, "Forbidden", new java.util.HashMap[String, String](),
      new java.io.ByteArrayInputStream(Array.emptyByteArray))
  }

  // the framing document loaded (and the page in its frame with it): told, and the theme's colour scheme put on it,
  // where the theme changed as it came
  override def onPageFinished(view: WebView, url: String): Unit = {
    super.onPageFinished(view, url)
    sandbox.declareScheme()
  }
}

object SandboxClient {
  /** The schemes a sandboxed page's links may go to. */
  val pages: Set[String] = Set("http", "https", "data", "blob", "about")
}

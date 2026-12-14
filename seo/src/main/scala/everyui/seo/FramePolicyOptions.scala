package everyui.seo

/** What a frame host's page (everyui-frame/frame.html, `WebView.frameHost`) is allowed, for `BundlePolicy.frame`: the
  * outer bound of every WebView's own HTML shown through it, which that HTML's own `<meta>` policy narrows (its
  * nonce'd scripts, the pictures it lets load), as a browser holds a document to both.
  *
  *  - `sandbox`: the flags of the policy's `sandbox` directive, which keeps the frame in an origin of its own (opaque)
  *    even where it is loaded outside a sandboxed iframe; the iframe's own `sandbox` (`WebView.sandbox`) narrows them
  *    again. Never `allow-same-origin`, which would give the HTML the app's origin, nor a top navigation;
  *  - `imgSources`, `mediaSources`, `fontSources`, `styleSources`: where its pictures, sounds and videos, fonts and
  *    styles may come from (`data:` and `blob:` made in the frame, any https address, and inline styles by default);
  *  - `connectSources`: where its scripts may fetch from (nowhere by default);
  *  - `ancestors`: who may frame it (`frame-ancestors`, the app's own origin by default; the page's origin where the
  *    host is another);
  *  - `extra`: further directives, as they are written (`"form-action" -> "https://example.com"`).
  *
  * Its scripts are `'unsafe-inline'` and nothing else, fixed: the frame host's own script is inline, and the HTML it
  * writes is the app's, whose own policy says which of its inline scripts run (by nonce or hash), as a policy with a
  * hash would make a browser ignore `'unsafe-inline'`. Never `'unsafe-eval'`. */
case class FramePolicyOptions(sandbox: Seq[String] = Seq("allow-scripts", "allow-popups",
                                "allow-popups-to-escape-sandbox", "allow-downloads"),
                              imgSources: Seq[String] = Seq("data:", "blob:", "https:"),
                              mediaSources: Seq[String] = Seq("data:", "blob:", "https:"),
                              fontSources: Seq[String] = Seq("data:", "https:"),
                              styleSources: Seq[String] = Seq("'unsafe-inline'", "https:"),
                              connectSources: Seq[String] = Nil,
                              ancestors: Seq[String] = Seq("'self'"),
                              extra: Seq[(String, String)] = Nil) {
  require(sandbox.contains("allow-scripts"), "a frame host's sandbox allows scripts: its own page is one")
  require(!sandbox.exists(f => f == "allow-same-origin" || f.startsWith("allow-top-navigation")),
    "a frame host's sandbox never gives the frame the app's origin (allow-same-origin) or its top window")
  require(!(imgSources ++ mediaSources ++ fontSources ++ styleSources ++ connectSources ++ ancestors ++ extra.map(_._2))
    .exists(_.toLowerCase.contains("'unsafe-eval'")), "a frame's policy never allows 'unsafe-eval'")
  require(!extra.exists { case (d, _) => Set("script-src", "sandbox", "default-src").contains(d.trim.toLowerCase) },
    "a frame's script-src, sandbox and default-src are the frame host's own")
}

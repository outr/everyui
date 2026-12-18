package everyui.seo

/** What a server adds to the policies `BundlePolicy` writes for a bundle, each source as CSP writes one (`'self'`,
  * `https://cdn.example.com`, `blob:`):
  *
  *  - `isolated`: the page cross-origin isolated (`Cross-Origin-Opener-Policy: same-origin`,
  *    `Cross-Origin-Embedder-Policy: require-corp`), for `SharedArrayBuffer` and `Atomics.wait` between the page and
  *    its workers. Off by default: it cuts the page off from any window it opens and from any other origin's picture
  *    or script that does not say it may be embedded (`Cross-Origin-Resource-Policy`, or CORS);
  *  - `scriptSources`: more places the page's scripts may come from;
  *  - `workerSources`: more places its workers may come from (`blob:` for Monaco's, which an encrypted view should
  *    rather do without);
  *  - `styleSources`: where its styles may come from (EveryUI's page has its faces' rules inline, and the runtime makes
  *    style elements as it runs, so `'unsafe-inline'` by default; styles run no code);
  *  - `workerConnectSources`: where a worker may fetch from, its .wasm among them (`'self'` by default);
  *  - `extra`: further directives of the page's, as they are written (`"img-src" -> "'self' data: https:"`,
  *    `"frame-ancestors" -> "'none'"`), after the bundle's own;
  *  - `frame`: what the frame host's page, which a WebView's own HTML is shown through, is allowed
  *    (`FramePolicyOptions`, `BundlePolicy.frame`). (0.1.93)
  *  - `strict`: the page held to the strict policy (`StrictPolicyOptions`, `BundlePolicy.strictPage`) in place of the
  *    policy the fields above write, or, where it is `reportOnly`, reported beside that one, which still holds. None
  *    by default, and the page's policy is as it was. (0.1.97)
  *
  * `'unsafe-eval'` is refused in any of them: nothing of EveryUI's evaluates code from text. */
case class BundlePolicyOptions(isolated: Boolean = false, scriptSources: Seq[String] = Nil,
                               workerSources: Seq[String] = Nil,
                               styleSources: Seq[String] = Seq("'self'", "'unsafe-inline'"),
                               workerConnectSources: Seq[String] = Seq("'self'"),
                               extra: Seq[(String, String)] = Nil,
                               frame: FramePolicyOptions = FramePolicyOptions(),
                               strict: Option[StrictPolicyOptions] = None) {
  require(!(scriptSources ++ workerSources ++ styleSources ++ workerConnectSources ++ extra.map(_._2))
    .exists(_.toLowerCase.contains("'unsafe-eval'")), "a bundle's policy never allows 'unsafe-eval'")
}

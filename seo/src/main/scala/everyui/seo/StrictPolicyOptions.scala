package everyui.seo

/** The page's strict policy (`BundlePolicy.strictPage`), for a page whose every script, worker and WebAssembly module
  * is a file the bundle's manifest lists by its SHA-256, so a verifier (a browser extension holding the page to a
  * published manifest) can check what runs: nothing inline, nothing evaluated from text, nothing from a `blob:` or
  * `data:` address, and every string handed to a sink that makes code or markup (`innerHTML`, a script's `src`, `new
  * Worker`) passed through a Trusted Types policy of EveryUI's. Set as `BundlePolicyOptions.strict`; each source as CSP
  * writes one:
  *
  *  - `reportOnly`: sent as `Content-Security-Policy-Report-Only` beside the page's policy of today, which still holds,
  *    so an app can log what strict would refuse (`everyui.security.PolicyViolations`) before it holds; false by
  *    default, when strict is the page's `Content-Security-Policy` in place of today's;
  *  - `scriptSources`: more places the page's scripts may come from (an origin), never `'unsafe-inline'`,
  *    `'unsafe-eval'`, `'unsafe-hashes'`, `blob:` or `data:`;
  *  - `workerSources`: more places its workers may come from, held to the same;
  *  - `styleSources`: where its styles may come from, `'self'` by default: the runtime writes its rules into
  *    constructed style sheets where the page is strict (`<meta name="everyui-policy" content="strict">`, sbt-everyui's
  *    `WebStrict`), which no `style-src` governs. `'unsafe-inline'` here lets a guest that writes `<style>` elements of
  *    its own run (the terminal's xterm.js), and runs no code: scripts stay strict;
  *  - `connectSources`: where the page may fetch from and open sockets to besides its own origin and its own `blob:`
  *    and `data:` addresses (which reach no server: a WebView's HTML is read from them): the app's API and socket
  *    origins, a call's LiveKit server (`wss:` and `https:`), the streams a video plays;
  *  - `frameAncestors`: who may frame the page, none by default (`'none'`);
  *  - `formActions`: where a form may go, the page's own origin by default;
  *  - `trustedTypes`: the names of the app's own Trusted Types policies, besides EveryUI's (`everyui`, `default`);
  *  - `reportTo`: an address the browser posts each violation to, as both `report-uri` and a `report-to` group
  *    (`reportGroup`) named in a `Reporting-Endpoints` header;
  *  - `extra`: further directives, as they are written, after the policy's own. (0.1.97) */
case class StrictPolicyOptions(reportOnly: Boolean = false,
                               scriptSources: Seq[String] = Nil,
                               workerSources: Seq[String] = Nil,
                               styleSources: Seq[String] = Seq("'self'"),
                               connectSources: Seq[String] = Nil,
                               frameAncestors: Seq[String] = Seq("'none'"),
                               formActions: Seq[String] = Seq("'self'"),
                               trustedTypes: Seq[String] = Nil,
                               reportTo: Option[String] = None,
                               reportGroup: String = "everyui-csp",
                               extra: Seq[(String, String)] = Nil) {
  require(!(scriptSources ++ workerSources).exists { s =>
    val l = s.trim.toLowerCase
    l.startsWith("'unsafe-") || l == "blob:" || l == "data:" || l == "*" || l.startsWith("'nonce-")
  }, "a strict policy's scripts and workers come from files: no 'unsafe-inline', 'unsafe-eval', blob:, data: or *")
  require(!(styleSources ++ connectSources ++ frameAncestors ++ formActions ++ extra.map(_._2))
    .exists(_.toLowerCase.contains("'unsafe-eval'")), "a bundle's policy never allows 'unsafe-eval'")
  require(!extra.exists { case (d, _) =>
    Set("script-src", "script-src-elem", "script-src-attr", "worker-src", "default-src", "require-trusted-types-for",
      "trusted-types").contains(d.trim.toLowerCase)
  }, "a strict policy's scripts, workers and Trusted Types are its own")
  require(!trustedTypes.exists(n => n.trim.isEmpty || n.contains(' ') || n.startsWith("'")),
    "a Trusted Types policy is named by a word")
  require(reportGroup.nonEmpty && reportGroup.forall(c => c.isLetterOrDigit || c == '-' || c == '_'),
    "a report group is named by letters, digits, - and _")
}

object StrictPolicyOptions {
  /** The Trusted Types policies EveryUI makes in a strict page: `everyui`, its own, used at each sink of its code, and
    * `default`, which the browser hands any string that reaches a script sink without one (a library's `new Worker`
    * of its own file): both allow a script's address only from the page's own origin, and the default makes no markup
    * or script at all. */
  val policies: Seq[String] = Seq("everyui", "default")
}

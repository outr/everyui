package everyui.security

/** Whether the app's page is held to the strict Content-Security-Policy (everyui-seo's `BundlePolicy.strictPage`): on
  * the web, where its page says so (`<meta name="everyui-policy" content="strict">`, which sbt-everyui's `WebStrict`
  * writes), and the runtime then writes its styles into constructed style sheets, hands every sink of its own a Trusted
  * Type of its policy `everyui`, and starts no worker or worklet from a `blob:`. Never on the other platforms, which
  * hold no page to a policy. What cannot run under it says why where the app asks (`WebView.whyNotUnderStrict`,
  * `Monaco.whyNotUnderStrict`, `Terminal.whyNotUnderStrict`). (0.1.97) */
object StrictPolicy {
  @volatile private var strict: Boolean = false

  /** Whether the page is strict. */
  def on: Boolean = strict

  /** Set by the web's backend as the page starts. */
  private[everyui] def set(on: Boolean): Unit = strict = on
}

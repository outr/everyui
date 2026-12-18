package everyui.security

import everyui.error.Errors
import reactify.*

/** The page's Content-Security-Policy breaches, heard as they happen: on the web, each `securitypolicyviolation` the
  * document hears, of the policy that holds and of a report-only one alike (`BundlePolicy.strictPage`, sent as
  * `Content-Security-Policy-Report-Only` to learn what strict would refuse before it holds). Nothing is heard on the
  * other platforms, whose pages hold no policy of the app's.
  *
  * Each is handed to `onViolation`; and the first of each kind (its directive and what it refused) is told to the log
  * (`scribe.warn`, so an app's `scribe.forward` sends it on) and to `Errors` (`Problem` where `Content-Security-Policy`),
  * unless `report` is false: where the page is strict (`StrictPolicy.on`), or the breach is of a report-only policy,
  * which a page holds only where its app sends one. A breach of an enforced policy on a page that is not strict (an
  * app's own policy of before refusing something, as the busy ring's `blob:` worker is under `worker-src 'self'`) is
  * handed to `onViolation` alone, so an app that has asked for nothing is told nothing new. An app rolling a strict policy out sends them to its own log:
  *
  * {{{
  *   PolicyViolations.onViolation.attach(v => clientLog.warn("csp", v.words))
  *   PolicyViolations.report = false   // its own log only
  * }}}
  * (0.1.97) */
object PolicyViolations {
  /** Every breach heard, as it is heard. */
  val onViolation: Channel[PolicyViolation] = Channel[PolicyViolation]

  /** Whether the first breach of each kind is told to the log and to `Errors`: true by default. */
  @volatile var report: Boolean = true

  @volatile private var kinds: List[String] = Nil
  @volatile private var heard: Int = 0

  /** How many breaches have been heard. */
  def count: Int = heard

  /** A breach the platform heard, handed on. */
  private[everyui] def hear(v: PolicyViolation): Unit = {
    heard += 1
    try onViolation @= v catch { case _: Throwable => () }
    val kind = v.directive + " " + v.blocked
    if (report && (StrictPolicy.on || v.disposition == "report") && !kinds.contains(kind)) {
      kinds = kind :: kinds
      everyui.scribe.warn("Content-Security-Policy: " + v.words)
      Errors.report("Content-Security-Policy", v.words)
    }
  }
}

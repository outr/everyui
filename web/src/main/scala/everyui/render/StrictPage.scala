package everyui.render

import everyui.security.{PolicyViolation, PolicyViolations, StrictPolicy}
import org.scalajs.dom

import scala.scalajs.js

/** The page under the strict Content-Security-Policy (everyui-seo's `BundlePolicy.strictPage`), which its build says
  * it is held to:
  *
  * {{{
  *   <meta name="everyui-policy" content="strict">
  * }}}
  *
  * (sbt-everyui's `WebStrict` writes it). Where it is `on` the runtime writes its own rules into constructed style
  * sheets (`PageSheet`) and its own styles through the CSSOM, never as `<style>` elements or `style` attributes; hands
  * each sink of its own a Trusted Type (`TrustedTypes`); and starts no worker or worklet from a `blob:` address. Off,
  * everything is as it was.
  *
  * Whether strict or not, the page's breaches of its policies, enforced or report-only, are heard as the document hears
  * them (`securitypolicyviolation`) and handed to `everyui.security.PolicyViolations`, which tells the log of them only
  * where the app asked for strict (`PolicyViolations.report`). (0.1.97) */
object StrictPage {
  /** Whether the page is strict, as its meta says; a page that cannot carry the meta sets it before the app makes its
    * first component. */
  var on: Boolean = {
    val meta = dom.document.querySelector("meta[name=everyui-policy]")
    meta != null && Option(meta.getAttribute("content")).exists(_.split(' ').contains("strict"))
  }

  private var started = false

  /** As the page's root is made: the shared flag set, the page's `default` Trusted Types policy made where it is
    * strict, and its breaches heard. */
  def start(): Unit = if (!started) {
    started = true
    StrictPolicy.set(on)
    TrustedTypes.start()
    dom.document.addEventListener("securitypolicyviolation", (e: dom.Event) => PolicyViolations.hear(violation(e)))
  }

  private def violation(e: dom.Event): PolicyViolation = {
    val d = e.asInstanceOf[js.Dynamic]
    def text(v: js.Dynamic): String = if (js.isUndefined(v) || v == null) "" else String.valueOf(v)
    def number(v: js.Dynamic): Int = if (js.typeOf(v) == "number") v.asInstanceOf[Double].toInt else 0
    val directive = text(d.effectiveDirective)
    PolicyViolation(if (directive.nonEmpty) directive else text(d.violatedDirective), text(d.blockedURI),
      text(d.sourceFile), number(d.lineNumber), number(d.columnNumber), text(d.sample),
      if (text(d.disposition).nonEmpty) text(d.disposition) else "enforce")
  }
}

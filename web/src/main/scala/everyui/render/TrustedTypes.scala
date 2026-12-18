package everyui.render

import org.scalajs.dom

import scala.scalajs.js

/** The page's Trusted Types where it is strict (`StrictPage`), whose policy (`require-trusted-types-for 'script'`)
  * refuses a plain string at every sink that makes markup or code: `innerHTML`, a script's `src` and text, `new
  * Worker`. EveryUI's own sinks (and the capture worklet's module) are handed what its policy `everyui` makes
  * (`html`, `scriptUrl`, `dataBlock`), and the page's `default` policy, made here where the page has none yet
  * (sbt-everyui's `WebStrict` makes it first, in `everyui-strict/trusted-types.js`), takes the strings a library
  * hands its own sinks: a script's address only of the page's own origin, never markup or script.
  *
  * The `everyui` policy is held here and never put where another script reaches it. It makes markup only of what
  * EveryUI writes itself (the tint's SVG filter: numbers alone), a script's address only of the page's own origin
  * (http or https: no `blob:`, no `data:`), and script text only of a JSON data block (`application/ld+json`), which
  * runs nothing. Where the page is not strict, or the browser has no Trusted Types, each answers the string it is
  * given, so a sink is handed what it always was. (0.1.97) */
object TrustedTypes {
  /** The names of the policies EveryUI makes, as the strict policy's `trusted-types` names them. */
  val own: String = "everyui"
  val default: String = "default"

  private def factory: js.Dynamic = dom.window.asInstanceOf[js.Dynamic].trustedTypes

  /** Whether the browser has Trusted Types. */
  def supported: Boolean = {
    val f = factory
    !js.isUndefined(f) && f != null && js.typeOf(f.createPolicy) == "function"
  }

  private val same: js.Function1[String, String] = (s: String) => s

  private lazy val policy: js.Dynamic =
    if (!StrictPage.on || !supported) null
    else try factory.createPolicy(own, js.Dynamic.literal(createHTML = same, createScriptURL = same, createScript = same))
    catch {
      case t: Throwable =>
        Platform.log("[policy] the Trusted Types policy " + own + " could not be made: " + t.getMessage)
        null
    }

  /** The page's `default` policy made, where it is strict and has none. */
  def start(): Unit = if (StrictPage.on && supported && (js.isUndefined(factory.defaultPolicy) || factory.defaultPolicy == null)) {
    val url: js.Function1[String, js.Any] = (s: String) => if (ownOrigin(s)) s else {
      Platform.log("[policy] refused a script from " + s + ": not of the page's own origin")
      null
    }
    try factory.createPolicy(default, js.Dynamic.literal(createScriptURL = url))
    catch { case t: Throwable => Platform.log("[policy] the default Trusted Types policy could not be made: " + t.getMessage) }
    ()
  }

  /** `markup`, EveryUI's own, for an `innerHTML`. */
  def html(markup: String): js.Any = if (policy == null) markup else policy.createHTML(markup)

  /** `url` for a script's `src`, a worker or a worklet: where the page is strict, only an address of its own origin;
    * another throws, as the browser would. */
  def scriptUrl(url: String): js.Any =
    if (policy == null) url
    else if (!ownOrigin(url)) throw new IllegalArgumentException("a script from " + url + " is not of the page's own origin")
    else policy.createScriptURL(url)

  /** `json` for the text of a JSON data block (`<script type="application/ld+json">`), which runs nothing. */
  def dataBlock(json: String): js.Any = if (policy == null) json else policy.createScript(json)

  /** The origins besides the page's own a script may come from where it is strict (`https://cdn.example.com`), as
    * the strict policy's `scriptSources` names them: set before the first script is loaded. The `default` policy
    * `WebStrict` writes knows only the page's own. */
  var scriptOrigins: List[String] = Nil

  /** Whether `url`, against the page's base, is an address of the page's own origin (http or https), or of one of
    * `scriptOrigins`. */
  def ownOrigin(url: String): Boolean =
    try {
      val u = new dom.URL(url, dom.document.baseURI)
      (u.protocol == "https:" || u.protocol == "http:") &&
        (u.origin == dom.window.location.origin || scriptOrigins.contains(u.origin))
    } catch { case _: Throwable => false }
}

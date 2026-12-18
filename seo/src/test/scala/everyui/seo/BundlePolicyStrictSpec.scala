package everyui.seo

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** The page's strict policy (`BundlePolicy.strictPage`, `StrictPolicyOptions`) and the headers it is sent in, enforced
  * or reported beside the policy of before, which is left as it was. */
class BundlePolicyStrictSpec extends AnyWordSpec with Matchers {
  private def file(path: String, role: String, worker: Option[String] = None): BundleFile =
    BundleFile(path, 1, "00", "sha256-AA==", "text/javascript; charset=utf-8", role, worker, immutable = false)

  // a typical bundle: the page, main.js, a worker "crypto" with a .wasm, no inline script
  private val manifest = BundleManifest(1, "v1", "f", "index.html", Nil,
    Seq(BundleWorker("crypto", "everyui-workers/crypto/worker.js", wasm = true)),
    Seq(file("index.html", BundleFile.Page), file("main.1.js", BundleFile.Script),
      file("everyui-workers/crypto/worker.js", BundleFile.Worker, Some("crypto")),
      file("everyui-workers/crypto/m.wasm", BundleFile.Wasm, Some("crypto"))))
  private val today = "script-src 'self'; worker-src 'self'; style-src 'self' 'unsafe-inline'; object-src 'none'; base-uri 'self'"
  private val strict = "script-src 'self'; worker-src 'self'; style-src 'self'; connect-src 'self' blob: data:; " +
    "object-src 'none'; base-uri 'self'; form-action 'self'; frame-ancestors 'none'; " +
    "require-trusted-types-for 'script'; trusted-types everyui default"

  private def directives(policy: String): Map[String, String] = policy.split(";").map(_.trim).filter(_.nonEmpty).map { d =>
    val at = d.indexOf(' ')
    if (at < 0) d -> "" else d.substring(0, at) -> d.substring(at + 1)
  }.toMap

  "The strict policy" should {
    "take scripts and workers from the page's origin alone, styles from files, and require Trusted Types" in {
      BundlePolicy.strictPage(manifest) shouldBe strict
      val d = directives(BundlePolicy.strictPage(manifest))
      d("script-src") should not include "unsafe"
      d("worker-src") should not include "blob:"
      d("worker-src") should not include "data:"
      d("style-src") should not include "'unsafe-inline'"
      d("trusted-types").split(' ').toSeq shouldBe StrictPolicyOptions.policies
      d.keySet should not contain "report-uri"
      d.keySet should not contain "report-to"
    }
    "name the page's inline scripts by their hashes only where it has some, and WebAssembly only where it runs some" in {
      val inline = manifest.copy(inlineScripts = Seq("sha256-abc="))
      directives(BundlePolicy.strictPage(inline))("script-src") shouldBe "'self' 'sha256-abc='"
      val wasm = manifest.copy(files = manifest.files :+ file("wasm-1/main.wasm", BundleFile.Wasm))
      directives(BundlePolicy.strictPage(wasm))("script-src") shouldBe "'self' 'wasm-unsafe-eval'"
      directives(BundlePolicy.strictPage(manifest))("script-src") shouldBe "'self'"
    }
    "add the app's connections, its framers and its own Trusted Types policies" in {
      val options = StrictPolicyOptions(connectSources = Seq("wss://chat.example.com", "https://lk.example.com"),
        frameAncestors = Seq("https://app.example.com"), trustedTypes = Seq("voidcraft"))
      val d = directives(BundlePolicy.strictPage(manifest, options))
      d("connect-src") shouldBe "'self' blob: data: wss://chat.example.com https://lk.example.com"
      d("frame-ancestors") shouldBe "https://app.example.com"
      d("trusted-types") shouldBe "everyui default voidcraft"
    }
    "write a directive with no sources as 'none', never leave it out" in {
      val d = directives(BundlePolicy.strictPage(manifest, StrictPolicyOptions(frameAncestors = Nil, styleSources = Nil,
        formActions = Nil)))
      (d("frame-ancestors"), d("style-src"), d("form-action")) shouldBe (("'none'", "'none'", "'none'"))
    }
    "let extra replace a directive of its own name, but never the scripts', the workers' or Trusted Types'" in {
      val options = StrictPolicyOptions(extra = Seq("style-src" -> "'self' 'unsafe-inline'", "img-src" -> "'self' data:"))
      val policy = BundlePolicy.strictPage(manifest, options)
      directives(policy)("style-src") shouldBe "'self' 'unsafe-inline'"
      directives(policy)("img-src") shouldBe "'self' data:"
      policy.split("; ").count(_.startsWith("style-src")) shouldBe 1
      Seq("script-src", "worker-src", "default-src", "require-trusted-types-for", "trusted-types").foreach { d =>
        an[IllegalArgumentException] should be thrownBy StrictPolicyOptions(extra = Seq(d -> "'self'"))
      }
    }
    "refuse a script or a worker from anything but a file" in {
      Seq("'unsafe-inline'", "'unsafe-eval'", "'unsafe-hashes'", "blob:", "data:", "*", "'nonce-x'").foreach { bad =>
        an[IllegalArgumentException] should be thrownBy StrictPolicyOptions(scriptSources = Seq(bad))
        an[IllegalArgumentException] should be thrownBy StrictPolicyOptions(workerSources = Seq(bad))
      }
      an[IllegalArgumentException] should be thrownBy StrictPolicyOptions(connectSources = Seq("'unsafe-eval'"))
      an[IllegalArgumentException] should be thrownBy StrictPolicyOptions(trustedTypes = Seq("two words"))
      an[IllegalArgumentException] should be thrownBy StrictPolicyOptions(reportGroup = "a group")
    }
    "report to an address, as report-uri and as a report-to group the headers name" in {
      val options = StrictPolicyOptions(reportTo = Some("https://app.example.com/csp"))
      val d = directives(BundlePolicy.strictPage(manifest, options))
      d("report-uri") shouldBe "https://app.example.com/csp"
      d("report-to") shouldBe "everyui-csp"
      BundlePolicy.pagePolicies(manifest, BundlePolicyOptions(strict = Some(options))).toMap
        .get(BundlePolicy.ReportingEndpoints) shouldBe Some("everyui-csp=\"https://app.example.com/csp\"")
    }
  }

  "The page's headers" should {
    "be as they were where strict is not asked for" in {
      BundlePolicy.page(manifest) shouldBe today
      BundlePolicy.pagePolicies(manifest) shouldBe Seq(BundlePolicy.ContentSecurityPolicy -> today)
      val page = BundlePolicy.pageHeaders(manifest)
      page.map(_._1) shouldBe Seq("Content-Type", "X-Content-Type-Options", "Cache-Control", BundlePolicy.ContentSecurityPolicy)
      page.toMap.apply(BundlePolicy.ContentSecurityPolicy) shouldBe today
      page.toMap.keySet should not contain BundlePolicy.ContentSecurityPolicyReportOnly
      page.toMap.keySet should not contain BundlePolicy.ReportingEndpoints
    }
    "hold the page to strict in place of today's policy" in {
      val page = BundlePolicy.pageHeaders(manifest, BundlePolicyOptions(strict = Some(StrictPolicyOptions()))).toMap
      page(BundlePolicy.ContentSecurityPolicy) shouldBe strict
      page.keySet should not contain BundlePolicy.ContentSecurityPolicyReportOnly
      page("Cache-Control") shouldBe BundlePolicy.revalidate
    }
    "report strict beside today's policy, which still holds" in {
      val options = BundlePolicyOptions(strict = Some(StrictPolicyOptions(reportOnly = true)))
      val page = BundlePolicy.pageHeaders(manifest, options)
      page.toMap.apply(BundlePolicy.ContentSecurityPolicy) shouldBe today
      page.toMap.apply(BundlePolicy.ContentSecurityPolicyReportOnly) shouldBe strict
      page.count(_._1 == BundlePolicy.ContentSecurityPolicy) shouldBe 1
    }
    "leave the workers' policies and the frame host's as they were" in {
      val options = BundlePolicyOptions(strict = Some(StrictPolicyOptions()))
      BundlePolicy.headers(manifest, "everyui-workers/crypto/worker.js", options) shouldBe
        BundlePolicy.headers(manifest, "everyui-workers/crypto/worker.js")
      BundlePolicy.frameHeaders(options) shouldBe BundlePolicy.frameHeaders()
      BundlePolicy.headers(manifest, "main.1.js", options) shouldBe BundlePolicy.headers(manifest, "main.1.js")
    }
    "keep the isolation headers with strict" in {
      val page = BundlePolicy.pageHeaders(manifest, BundlePolicyOptions(isolated = true,
        strict = Some(StrictPolicyOptions()))).toMap
      page("Cross-Origin-Opener-Policy") shouldBe "same-origin"
      page(BundlePolicy.ContentSecurityPolicy) shouldBe strict
    }
  }
}

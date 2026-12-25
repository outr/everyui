package everyui.sbt

import fabric.*
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** The site's Android app as its web app manifest names it (WebAppManifest.domains), from the AppDomains that write the
  * app's asset statements. */
class WebRelatedAppsSpec extends AnyWordSpec with Matchers {
  private val domains = AppDomains(Seq("example.com"), androidPackage = "com.example.app", androidFingerprints = Seq("AB:CD"))

  "A manifest's related applications" should {
    "name the Android app after EveryUI's other members, and no more" in {
      val plain = WebAppManifest("Example").json
      WebAppManifest("Example", domains = Some(domains)).json shouldBe plain.stripSuffix("\n}\n") +
        """,
          |  "related_applications": [
          |    {"platform": "play", "id": "com.example.app"}
          |  ]
          |}
          |""".stripMargin
    }
    "leave the manifest byte for byte as it was without an Android app" in {
      WebAppManifest("Example", domains = Some(AppDomains(Seq("example.com"), appleAppIds = Seq("TEAM.com.example"))))
        .json shouldBe WebAppManifest("Example").json
    }
    "never ask the browser to prefer it to the web app" in {
      WebAppManifest("Example", domains = Some(domains)).json should not include "prefer_related_applications"
    }
    "give way to the app's own list in `overrides`, and refuse a second in `extra`" in {
      val own = arr(obj("platform" -> str("webapp"), "url" -> str("/manifest.webmanifest")))
      WebAppManifest("Example", domains = Some(domains), overrides = Map("related_applications" -> own)).written
        .toMap.apply("related_applications") shouldBe own
      WebAppManifest("Example", domains = Some(domains), extra = Map("related_applications" -> own)).problems shouldBe
        List("WebAppManifest.extra: \"related_applications\" is a member EveryUI writes: replace it deliberately in " +
          "`overrides`, or drop `domains`")
      WebAppManifest("Example", extra = Map("related_applications" -> own)).problems shouldBe Nil
    }
  }
}

package everyui.sbt

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** What sbt-everyui writes from `everyuiHealth` (HealthUse): nothing for an app that names none; for one that does,
  * Health Connect's read permission for each type it reads (medical, background and history as asked), Health
  * Connect's package among its queries, the privacy policy's activity with the rationale's intent filter, its alias
  * for Android 14's permission usage and the policy's address, and the client library's service, none of it twice; the
  * problems that fail the build; and the shrinker's rules. */
class HealthUseSpec extends AnyWordSpec with Matchers {
  private val plain =
    """<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="app.voidcraft">
      |  <uses-permission android:name="android.permission.INTERNET" />
      |  <application android:label="Voidcraft">
      |    <activity android:name="app.voidcraft.Main" />
      |  </application>
      |</manifest>
      |""".stripMargin
  private val policy = "https://voidcraft.app/privacy?from=health&v=2"
  private val use = HealthUse(Seq("Sleep", "HeartRate", "BloodGlucose"), medical = Seq("Conditions", "LabResults"),
    background = true, history = true)

  "An app that names no health data" should {
    "have nothing added" in {
      HealthUse.manifest(plain, None, "") shouldBe Right(plain)
    }
  }

  "An app that reads health data" should {
    val written = HealthUse.manifest(plain, Some(use), policy).toOption.get

    "declare the read permission of each type it names, and only those" in {
      Seq("READ_SLEEP", "READ_HEART_RATE", "READ_BLOOD_GLUCOSE", "READ_MEDICAL_DATA_CONDITIONS",
        "READ_MEDICAL_DATA_LABORATORY_RESULTS", "READ_HEALTH_DATA_IN_BACKGROUND", "READ_HEALTH_DATA_HISTORY").foreach { p =>
        written should include(s"""  <uses-permission android:name="android.permission.health.$p" />""")
      }
      written should not include "READ_STEPS"
      written should not include "READ_WEIGHT"
      written should not include "READ_MEDICAL_DATA_VACCINES"
      val bare = HealthUse.manifest(plain, Some(HealthUse(Seq("Steps"))), policy).toOption.get
      bare should include("android.permission.health.READ_STEPS")
      bare should not include "READ_HEALTH_DATA_IN_BACKGROUND"
      bare should not include "READ_HEALTH_DATA_HISTORY"
      bare should not include "READ_MEDICAL_DATA"
    }

    "put the permissions and Health Connect's package among its queries before the application" in {
      written should include("""  <queries><package android:name="com.google.android.apps.healthdata" /></queries>""")
      written.indexOf("<queries>") should be < written.indexOf("<application")
      written.indexOf("READ_SLEEP") should be < written.indexOf("<application")
    }

    "show the privacy policy from Health Connect's rationale and Android 14's permission usage" in {
      written should include("""<activity android:name="everyui.health.HealthPolicyActivity" android:exported="true"""")
      written should include("""<action android:name="androidx.health.ACTION_SHOW_PERMISSIONS_RATIONALE" />""")
      written should include("""<activity-alias android:name="everyui.health.HealthPermissionUsage" android:exported="true" android:targetActivity="everyui.health.HealthPolicyActivity"""")
      written should include("""android:permission="android.permission.START_VIEW_PERMISSION_USAGE"""")
      written should include("""<action android:name="android.intent.action.VIEW_PERMISSION_USAGE" />""")
      written should include("""<category android:name="android.intent.category.HEALTH_PERMISSIONS" />""")
      // the address, written as XML
      written should include(
        """<meta-data android:name="everyui.health.privacyPolicy" android:value="https://voidcraft.app/privacy?from=health&amp;v=2" />""")
    }

    "declare the client library's service, which its archive's manifest would have brought" in {
      written should include("""<service android:name="androidx.health.platform.client.impl.sdkservice.HealthDataSdkService" android:enabled="true" android:exported="true">""")
      written should include("""<action android:name="androidx.health.platform.client.ACTION_BIND_SDK_SERVICE" />""")
    }

    "put its entries at the end of the application, the app's own kept" in {
      written should include("""<activity android:name="app.voidcraft.Main" />""")
      written.indexOf("HealthPolicyActivity") should be > written.indexOf("app.voidcraft.Main")
      written should endWith("  </application>\n</manifest>\n")
      written should include("""<uses-permission android:name="android.permission.INTERNET" />""")
    }

    "add nothing twice to a manifest that has it already" in {
      HealthUse.manifest(written, Some(use), policy) shouldBe Right(written)
    }

    "refuse a manifest with no application" in {
      HealthUse.manifest("<manifest />", Some(use), policy).isLeft shouldBe true
    }
  }

  "The build" should {
    "fail on a type no one knows, nothing to read, no policy, or background with nothing to hear it" in {
      HealthUse.problems(use, policy, background = true) shouldBe empty
      HealthUse.problems(HealthUse(Seq("Sleeping")), policy, background = false).head should include("\"Sleeping\"")
      HealthUse.problems(HealthUse(Seq("Sleep"), medical = Seq("Xrays")), policy, background = false).head should
        include("\"Xrays\"")
      HealthUse.problems(HealthUse(Nil), policy, background = false).head should include("no type")
      HealthUse.problems(HealthUse(Seq("Sleep")), "", background = false).head should include("everyuiHealthPrivacyPolicy")
      HealthUse.problems(HealthUse(Seq("Sleep")), "privacy.html", background = false).head should include("not a web address")
      HealthUse.problems(HealthUse(Seq("Sleep"), background = true), policy, background = false).head should
        include("everyuiBackground")
      // medical records alone are something to read
      HealthUse.problems(HealthUse(Nil, medical = Seq("Vaccines")), policy, background = false) shouldBe empty
    }

    "keep the store EveryUI loads by name and what the manifest names" in {
      HealthUse.rules should include("-keep class everyui.health.HealthConnect$ { *; }")
      HealthUse.rules should include("-keep class everyui.health.HealthPolicyActivity { <init>(); }")
      HealthUse.rules should include("-keep class androidx.health.platform.client.impl.sdkservice.HealthDataSdkService")
    }

    "declare the permissions in a settled order" in {
      HealthUse.permissions(use) shouldBe Seq("android.permission.health.READ_SLEEP",
        "android.permission.health.READ_HEART_RATE", "android.permission.health.READ_BLOOD_GLUCOSE",
        "android.permission.health.READ_MEDICAL_DATA_CONDITIONS", "android.permission.health.READ_MEDICAL_DATA_LABORATORY_RESULTS",
        "android.permission.health.READ_HEALTH_DATA_IN_BACKGROUND", "android.permission.health.READ_HEALTH_DATA_HISTORY")
    }
  }
}

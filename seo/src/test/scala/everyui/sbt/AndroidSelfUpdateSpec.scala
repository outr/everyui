package everyui.sbt

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** What sbt-everyui writes for an Android app that updates itself (AndroidSelfUpdate): the permissions, the meta-data and
  * the receiver where the build turns it on, and none of it, by any of the plugin's writers, where it does not. */
class AndroidSelfUpdateSpec extends AnyWordSpec with Matchers {
  private val manifest =
    """<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.example">
      |  <uses-permission android:name="android.permission.INTERNET" />
      |  <application android:label="Example">
      |    <activity android:name="com.example.Main" />
      |  </application>
      |</manifest>
      |""".stripMargin
  private val permissions = AndroidSelfUpdate.permissions
    .map(p => s"""  <uses-permission android:name="$p" />\n""").mkString
  // whatever tells an app that may install others, or updates itself
  private val marks = Seq("REQUEST_INSTALL_PACKAGES", "UPDATE_PACKAGES_WITHOUT_USER_ACTION", "selfupdate", "SelfUpdate",
    "INSTALL_PACKAGES")

  "A build that does not turn it on" should {
    "have its manifest as it was, and no rule" in {
      AndroidSelfUpdate.manifest(manifest, on = false) shouldBe Right(manifest)
      AndroidSelfUpdate.rules(on = false) shouldBe ""
    }
    "have none of it from anything else the plugin writes" in {
      val background = AndroidBackground.manifest(manifest, "com.example.Background").toOption.get
      val located = LocationUse.manifest(background, LocationUse(background = true)).toOption.get
      val noticed = AndroidNotices.manifest(located).toOption.get
      val written = AndroidSelfUpdate.manifest(noticed, on = false).toOption.get
      marks.foreach(m => written should not include m)
      marks.foreach(m => AndroidBackground.rules("com.example.Background") should not include m)
    }
  }

  "A build that turns it on" should {
    "declare the permissions before the application, and the entries at its end" in {
      val written = AndroidSelfUpdate.manifest(manifest, on = true).toOption.get
      written should include("  <uses-permission android:name=\"android.permission.INTERNET\" />\n" + permissions +
        "  <application android:label=\"Example\">")
      written should include("""<meta-data android:name="everyui.selfupdate" android:value="true" />""")
      written should endWith("  </application>\n</manifest>\n")
      written.replace(AndroidSelfUpdate.entries, "").replace(permissions, "") shouldBe manifest
    }
    "keep the receiver to the app itself" in {
      AndroidSelfUpdate.entries should include(
        """<receiver android:name="everyui.render.SelfUpdateReceiver" android:exported="false" />""")
      AndroidSelfUpdate.rules(on = true) should include("-keep class everyui.render.SelfUpdateReceiver { *; }")
    }
    "declare a permission the app has already only once" in {
      val declared = manifest.replace("  <application",
        "  <uses-permission android:name=\"android.permission.REQUEST_INSTALL_PACKAGES\" />\n  <application")
      val written = AndroidSelfUpdate.manifest(declared, on = true).toOption.get
      written.split("REQUEST_INSTALL_PACKAGES").length shouldBe 2
      written.split("UPDATE_PACKAGES_WITHOUT_USER_ACTION").length shouldBe 2
    }
    "refuse a manifest with no application, or one that has it already" in {
      AndroidSelfUpdate.manifest("<manifest></manifest>", on = true).isLeft shouldBe true
      val written = AndroidSelfUpdate.manifest(manifest, on = true).toOption.get
      AndroidSelfUpdate.manifest(written, on = true).left.toOption.get should include("leave them to everyuiSelfUpdate")
    }
  }
}

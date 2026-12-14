package everyui.sbt

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** What sbt-everyui writes for the pictures inside an Android app's push notifications (AndroidNotices): EveryUI's
  * provider (its authority from the app's package, not exported, granting read) and its receiver, put at the end of the
  * application of a manifest that declares PushService, and nothing for one that does not or declares them itself. */
class AndroidNoticesSpec extends AnyWordSpec with Matchers {
  private val service =
    """    <service android:name="everyui.render.PushService" android:exported="false">
      |      <intent-filter><action android:name="com.google.firebase.MESSAGING_EVENT" /></intent-filter>
      |    </service>
      |""".stripMargin
  private def manifest(entries: String): String =
    s"""<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="app.voidcraft">
       |  <application android:label="Voidcraft">
       |    <activity android:name="app.voidcraft.Main" />
       |$entries  </application>
       |</manifest>
       |""".stripMargin

  "The notices' manifest entries" should {
    "go at the end of the application of an app with push" in {
      val written = AndroidNotices.manifest(manifest(service)).toOption.get
      written should include(
        """<provider android:name="everyui.render.NoticeFileProvider" android:authorities="app.voidcraft.everyui.notices"""")
      written should include("""android:exported="false" android:grantUriPermissions="true" />""")
      written should include("""<receiver android:name="everyui.render.NoticeFilesReceiver" android:exported="false" />""")
      written should endWith("  </application>\n</manifest>\n")
      written.indexOf("NoticeFileProvider") should be > written.indexOf("everyui.render.PushService")
      // the authority the backend hands its files out under
      AndroidNotices.authority("app.voidcraft") shouldBe "app.voidcraft.everyui.notices"
    }
    "leave a manifest without push as it is" in {
      val plain = manifest("")
      AndroidNotices.wanted(plain) shouldBe false
      AndroidNotices.manifest(plain) shouldBe Right(plain)
    }
    "leave one that declares them itself as it is" in {
      val own = manifest(service + "    <receiver android:name=\"everyui.render.NoticeFilesReceiver\" />\n")
      AndroidNotices.wanted(own) shouldBe false
      AndroidNotices.manifest(own) shouldBe Right(own)
    }
    "refuse an app with push whose manifest names no package" in {
      AndroidNotices.manifest(manifest(service).replace(" package=\"app.voidcraft\"", "")).isLeft shouldBe true
    }
  }
}

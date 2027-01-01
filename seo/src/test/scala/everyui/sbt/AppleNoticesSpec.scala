package everyui.sbt

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** The property lists of an app with push notifications on an iPhone or an iPad (AppleNotices): the background mode a push
  * wakes it by, once and beside others, the app group and the icon's count; and the notification service extension's, whose
  * bundle id is under the app's and whose versions are the app's. */
class AppleNoticesSpec extends AnyWordSpec with Matchers {
  private def plist(entries: String): String =
    "<plist version=\"1.0\">\n<dict>\n" + entries + "</dict>\n</plist>\n"
  private val app = plist("  <key>CFBundleIdentifier</key><string>com.example.app</string>\n" +
    "  <key>CFBundleShortVersionString</key><string>1.3.0</string>\n  <key>CFBundleVersion</key><string>42</string>\n" +
    "  <key>CFBundleDisplayName</key><string>Ann &amp; Co</string>\n")
  private val template = plist("  <key>CFBundleIdentifier</key><string>com.outr.everyui.notices</string>\n" +
    "  <key>CFBundleDisplayName</key><string>EveryUI</string>\n" +
    "  <key>CFBundleShortVersionString</key><string>1.0</string>\n  <key>CFBundleVersion</key><string>1</string>\n" +
    "  <key>NSExtension</key>\n  <dict>\n    <key>NSExtensionPrincipalClass</key><string>NoticeService</string>\n  </dict>\n")
  private val mode = "<string>remote-notification</string>"

  "The app's Info.plist" should {
    "let a push wake the app, said once" in {
      val written = AppleNotices.infoPlist(app, None, badge = true)
      written should include("<key>UIBackgroundModes</key><array>" + mode + "</array>")
      written should endWith("</array>\n</dict>\n</plist>\n")
      written should not include "EveryUIAppGroup"
      written should not include "EveryUINoIconBadge"
      AppleNotices.infoPlist(written, None, badge = true) shouldBe written
    }
    "keep the background modes it has" in {
      val audio = plist("  <key>UIBackgroundModes</key>\n  <array>\n    <string>audio</string>\n  </array>\n")
      val written = AppleNotices.infoPlist(audio, None, badge = true)
      written should include("<string>audio</string>")
      written.split(mode, -1).length shouldBe 2
      written.split("UIBackgroundModes", -1).length shouldBe 2
      AppleNotices.infoPlist(plist("  <key>UIBackgroundModes</key><array/>\n"), None, badge = true) should
        include("<key>UIBackgroundModes</key><array>" + mode + "</array>")
    }
    "name the app group, and say that the icon has no count" in {
      val written = AppleNotices.infoPlist(app, Some("group.com.example.app"), badge = false)
      written should include("<key>EveryUIAppGroup</key><string>group.com.example.app</string>")
      written should include("<key>EveryUINoIconBadge</key><true/>")
      AppleNotices.infoPlist(written, Some("group.com.example.app"), badge = false) shouldBe written
    }
  }

  "The extension's Info.plist" should {
    "have a bundle id under the app's, and its versions, name and group" in {
      val grouped = AppleNotices.infoPlist(app, Some("group.com.example.app"), badge = true)
      val written = AppleNotices.extensionPlist(template, grouped).toOption.get
      AppleNotices.value(written, "CFBundleIdentifier") shouldBe Some("com.example.app.notices")
      AppleNotices.value(written, "CFBundleShortVersionString") shouldBe Some("1.3.0")
      AppleNotices.value(written, "CFBundleVersion") shouldBe Some("42")
      AppleNotices.value(written, "CFBundleDisplayName") shouldBe Some("Ann &amp; Co")
      AppleNotices.value(written, "EveryUIAppGroup") shouldBe Some("group.com.example.app")
      written should include("<key>NSExtensionPrincipalClass</key><string>NoticeService</string>")
      written should not include "NSAppTransportSecurity"
    }
    "allow plain http where the app does" in {
      val open = app.replace("</dict>\n</plist>",
        "  <key>NSAppTransportSecurity</key><dict><key>NSAllowsArbitraryLoads</key><true/></dict>\n</dict>\n</plist>")
      AppleNotices.extensionPlist(template, open).toOption.get should include(
        "<key>NSAppTransportSecurity</key><dict><key>NSAllowsArbitraryLoads</key><true/></dict>")
    }
    "not be made for an app with no bundle id" in {
      AppleNotices.extensionPlist(template, plist("")).isLeft shouldBe true
    }
  }
}

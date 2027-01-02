package everyui.sbt

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** The Info.plist of an app that opens several windows on an iPad (AppleWindows): the scene manifest, an iPad's alone and
  * named by what the Swift runtime calls its own, and the type of what a window comes back by, each once; and what cannot
  * have several. */
class AppleWindowsSpec extends AnyWordSpec with Matchers {
  private def plist(entries: String): String =
    "<plist version=\"1.0\">\n<dict>\n" + entries + "</dict>\n</plist>\n"
  private val app = plist("  <key>CFBundleIdentifier</key><string>com.example.app</string>\n" +
    "  <key>NSAppTransportSecurity</key><dict><key>NSAllowsArbitraryLoads</key><true/></dict>\n")
  private def count(text: String, part: String): Int = text.split(java.util.regex.Pattern.quote(part), -1).length - 1

  // the sources, wherever the build runs the specs from
  private def source(path: String): String = {
    var dir = new java.io.File("").getAbsoluteFile
    while (dir != null && !new java.io.File(dir, path).isFile) dir = dir.getParentFile
    if (dir == null) cancel("no " + path + " above the directory the spec runs in")
    new String(java.nio.file.Files.readAllBytes(new java.io.File(dir, path).toPath), "UTF-8")
  }

  "The Info.plist of an app with several windows" should {
    "say so for an iPad alone" in {
      val written = AppleWindows.infoPlist(app).toOption.get
      written should include("<key>UIApplicationSceneManifest~ipad</key>")
      written should not include "<key>UIApplicationSceneManifest</key>"
      written should include("<key>UIApplicationSupportsMultipleScenes</key><true/>")
      written should endWith("</dict>\n</plist>\n")
      written should startWith(app.substring(0, app.lastIndexOf("</dict>")))
    }
    "be a property list still" in {
      val written = AppleWindows.infoPlist(app).toOption.get
      val parsed = javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder()
        .parse(new java.io.ByteArrayInputStream(written.getBytes("UTF-8")))
      // (each key of the outermost dict with its value after it)
      val dict = parsed.getDocumentElement.getElementsByTagName("dict").item(0)
      val nodes = dict.getChildNodes
      val names = (0 until nodes.getLength).map(nodes.item).filter(_.getNodeType == org.w3c.dom.Node.ELEMENT_NODE).map(_.getNodeName)
      names.size % 2 shouldBe 0
      names.zipWithIndex.filter(_._2 % 2 == 0).map(_._1).distinct shouldBe Seq("key")
    }
    "say it once" in {
      val written = AppleWindows.infoPlist(app).toOption.get
      AppleWindows.infoPlist(written) shouldBe Right(written)
    }
    "keep the activities it has" in {
      val own = "  <key>NSUserActivityTypes</key>\n  <array>\n    <string>com.example.view</string>\n  </array>\n"
      val written = AppleWindows.infoPlist(plist(own)).toOption.get
      written should include("<string>com.example.view</string>")
      count(written, "<key>NSUserActivityTypes</key>") shouldBe 1
      count(written, "<string>" + AppleWindows.activity + "</string>") shouldBe 1
      AppleWindows.infoPlist(plist("  <key>NSUserActivityTypes</key><array/>\n")).toOption.get should
        include("<key>NSUserActivityTypes</key><array><string>" + AppleWindows.activity + "</string></array>")
    }
    "refuse one with scenes of its own, or that asks for the whole screen" in {
      AppleWindows.infoPlist(plist("  <key>UIApplicationSceneManifest</key><dict/>\n")).isLeft shouldBe true
      AppleWindows.infoPlist(plist("  <key>UIRequiresFullScreen</key><true/>\n")).isLeft shouldBe true
      AppleWindows.infoPlist(plist("  <key>UIRequiresFullScreen</key><false/>\n")).isRight shouldBe true
    }
    "name what the Swift runtime has" in {
      val swift = source("swift/runtime/WindowsRuntime.swift")
      swift should include("@objc(EveryUIWindowScene)")
      swift should include("static let activity = \"" + AppleWindows.activity + "\"")
    }
  }
}

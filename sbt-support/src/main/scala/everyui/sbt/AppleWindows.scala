package everyui.sbt

/** What an app that opens several windows on an iPad says in its Info.plist (`AppleApp.windows` writes it): that its
  * windows are UIKit's scenes, of which iPadOS may show more than one, each run by EveryUI's `EveryUIWindowScene`
  * (swift/runtime/WindowsRuntime.swift). Plain text in and out, checked by AppleWindowsSpec. */
object AppleWindows {
  /** The key, an iPad's alone: an iPhone and an Apple TV, which read the same Info.plist, have no scene manifest in
    * theirs, and so the one window they had. */
  val key: String = "UIApplicationSceneManifest~ipad"

  /** The type of what a window comes back by (its path and its name), as the runtime names it (Panes.activity). */
  val activity: String = "com.outr.everyui.window"

  private val manifest =
    s"""  <key>$key</key>
       |  <dict>
       |    <key>UIApplicationSupportsMultipleScenes</key><true/>
       |    <key>UISceneConfigurations</key>
       |    <dict>
       |      <key>UIWindowSceneSessionRoleApplication</key>
       |      <array>
       |        <dict>
       |          <key>UISceneConfigurationName</key><string>EveryUI</string>
       |          <key>UISceneDelegateClassName</key><string>EveryUIWindowScene</string>
       |        </dict>
       |      </array>
       |    </dict>
       |  </dict>
       |""".stripMargin

  /** The app's Info.plist with the scene manifest and the activity's type in it, each once; or why it cannot have several
    * windows: it has a manifest of its own, or asks for the whole screen, where iPadOS shows an app one window. */
  def infoPlist(plist: String): Either[String, String] = {
    val whole = "<key>UIRequiresFullScreen</key>"
    val at = plist.indexOf(whole)
    if (plist.contains(s"<key>$key</key>") && plist.contains("EveryUIWindowScene")) Right(plist)
    else if (plist.contains("<key>UIApplicationSceneManifest"))
      Left("the Info.plist has a UIApplicationSceneManifest of its own")
    else if (at >= 0 && plist.substring(at + whole.length).trim.startsWith("<true/>"))
      Left("the Info.plist has UIRequiresFullScreen, with which iPadOS shows an app one window")
    else Right(typed(ended(plist, manifest)))
  }

  // the activity's type among those the app has
  private def typed(plist: String): String = {
    val types = "<key>NSUserActivityTypes</key>"
    val said = s"<string>$activity</string>"
    val at = plist.indexOf(types)
    if (at < 0) ended(plist, s"  $types<array>$said</array>\n")
    else {
      val from = at + types.length
      val rest = plist.substring(from)
      if (rest.trim.startsWith("<array/>")) plist.substring(0, from) + rest.replaceFirst("<array/>", s"<array>$said</array>")
      else {
        val end = plist.indexOf("</array>", at)
        if (end < 0 || plist.substring(at, end).contains(said)) plist
        else plist.substring(0, end) + said + plist.substring(end)
      }
    }
  }

  // `lines` at the end of the outermost dict
  private def ended(plist: String, lines: String): String = {
    val end = plist.lastIndexOf("</dict>")
    if (end < 0) plist else plist.substring(0, end) + lines + plist.substring(end)
  }
}

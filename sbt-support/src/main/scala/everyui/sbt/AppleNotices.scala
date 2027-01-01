package everyui.sbt

/** What an app with push notifications on an iPhone or an iPad says in its property lists (`AppleApp.notices` and
  * `AppleApp.noticeExtension` write them): the app's own, that a push may wake it in the background, and that of its
  * notification service extension, a program of its own in the app's bundle (EveryUI's `swift/extension`), whose names
  * and versions follow the app's, as the App Store asks. Plain text in and out, checked by AppleNoticesSpec. */
object AppleNotices {
  /** The bundle id of the extension of the app `app`: Apple asks for one under the app's own. */
  def extensionId(app: String): String = app + ".notices"

  /** The app's Info.plist with "remote-notification" among its UIBackgroundModes, beside any it has, with `group` as the
    * app group it shares with the extension (EveryUIAppGroup) where it is given, and, without `badge`, no count ever on
    * the app's icon (EveryUINoIconBadge). Each is written once. */
  def infoPlist(plist: String, group: Option[String], badge: Boolean): String = {
    val modes = "<key>UIBackgroundModes</key>"
    val at = plist.indexOf(modes)
    val woken =
      if (at < 0) ended(plist, s"  $modes<array><string>remote-notification</string></array>\n")
      else {
        val end = plist.indexOf("</array>", at)
        // (an empty list may be written as `<array/>`)
        val empty = plist.indexOf("<array/>", at)
        if (empty >= 0 && plist.substring(at + modes.length, empty).trim.isEmpty)
          plist.substring(0, empty) + "<array><string>remote-notification</string></array>" + plist.substring(empty + 8)
        else if (end < 0 || plist.substring(at, end).contains("<string>remote-notification</string>")) plist
        else plist.substring(0, end) + "<string>remote-notification</string>" + plist.substring(end)
      }
    val grouped = group.filter(_.nonEmpty).map(g => string(woken, "EveryUIAppGroup", g)).getOrElse(woken)
    if (badge || grouped.contains("<key>EveryUINoIconBadge</key>")) grouped
    else ended(grouped, "  <key>EveryUINoIconBadge</key><true/>\n")
  }

  /** The extension's Info.plist from EveryUI's template `extension`, for the app whose Info.plist is `app`: its bundle id
    * under the app's, its version and build the app's, the app's name for its own, the app's oldest iOS and its app group,
    * and plain http allowed where the app allows it, for a picture there. Why it cannot be, where the app's names no
    * bundle id. */
  def extensionPlist(extension: String, app: String): Either[String, String] = value(app, "CFBundleIdentifier") match {
    case None => Left("the app's Info.plist has no CFBundleIdentifier to name its notification service extension after")
    case Some(id) =>
      val kept = List("CFBundleShortVersionString", "CFBundleVersion", "MinimumOSVersion", "EveryUIAppGroup",
        "CFBundleDisplayName")
      val named = kept.foldLeft(string(extension, "CFBundleIdentifier", extensionId(id))) { (plist, key) =>
        value(app, key).map(v => string(plist, key, v)).getOrElse(plist)
      }
      val open = "<key>NSAllowsArbitraryLoads</key>"
      val loads = app.indexOf(open)
      val plain = loads >= 0 && app.substring(loads + open.length).trim.startsWith("<true/>")
      Right(if (plain && !named.contains(open))
        ended(named, s"  <key>NSAppTransportSecurity</key><dict>$open<true/></dict>\n") else named)
  }

  /** The text of the string `key` in `plist` as it is written there, its escapes with it; None where there is none. */
  def value(plist: String, key: String): Option[String] =
    ("<key>" + java.util.regex.Pattern.quote(key) + "</key>\\s*<string>([^<]*)</string>").r.findFirstMatchIn(plist)
      .map(_.group(1)).filter(_.nonEmpty)

  // the string `key` given `value` (already escaped), in place of the one it has or at the end
  private def string(plist: String, key: String, value: String): String = {
    val at = ("(<key>" + java.util.regex.Pattern.quote(key) + "</key>\\s*<string>)[^<]*(</string>)").r
    if (at.findFirstIn(plist).nonEmpty)
      at.replaceAllIn(plist, m => java.util.regex.Matcher.quoteReplacement(m.group(1) + value + m.group(2)))
    else ended(plist, s"  <key>$key</key><string>$value</string>\n")
  }

  // `line` at the end of the outermost dict
  private def ended(plist: String, line: String): String = {
    val end = plist.lastIndexOf("</dict>")
    if (end < 0) plist else plist.substring(0, end) + line + plist.substring(end)
  }
}

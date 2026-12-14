package everyui.sbt

/** What an Android app with push notifications needs for the pictures inside them (`everyui.push.NoticeImage`),
  * written from its build rather than by hand: EveryUI's provider, which hands a picture to Android's notification
  * shade at `content://<package>.everyui.notices/<name>` (read-only, not exported, read granted to the shade alone), and
  * its receiver, which hears a notification with pictures dismissed and deletes them. They go into a manifest that
  * declares `everyui.render.PushService` (an app with push), so the app adds nothing; the shrinker keeps both by
  * EveryUI's own rules (android/proguard-rules.pro).
  *
  * The plugin's manifest task puts them in (EveryUIPlugin); what is here is their text. */
object AndroidNotices {
  /** The push service an app with push declares, by which its manifest is known to want these. */
  val serviceClass: String = "everyui.render.PushService"
  val providerClass: String = "everyui.render.NoticeFileProvider"
  val receiverClass: String = "everyui.render.NoticeFilesReceiver"

  private def xml(s: String): String = s.flatMap {
    case '&' => "&amp;"
    case '<' => "&lt;"
    case '>' => "&gt;"
    case '"' => "&quot;"
    case '\'' => "&apos;"
    case c => c.toString
  }

  /** The authority of the provider in the app `pkg`, as the backend names it (NoticeFileRules.authority). */
  def authority(pkg: String): String = pkg + ".everyui.notices"

  /** Whether `manifest` wants the entries: it declares the push service, and neither of them itself. */
  def wanted(manifest: String): Boolean =
    manifest.contains("\"" + serviceClass + "\"") && !manifest.contains(providerClass) && !manifest.contains(receiverClass)

  /** The application's entries, the provider's authority from the app's package, `pkg`. */
  def entries(pkg: String): String =
    s"""    <!-- the pictures inside push notifications, written by sbt-everyui beside PushService -->
       |    <provider android:name="$providerClass" android:authorities="${xml(authority(pkg))}"
       |      android:exported="false" android:grantUriPermissions="true" />
       |    <receiver android:name="$receiverClass" android:exported="false" />
       |""".stripMargin

  /** `manifest` with the entries put at the end of its application where it wants them (`wanted`), else as it is. */
  def manifest(manifest: String): Either[String, String] =
    if (!wanted(manifest)) Right(manifest)
    else {
      val end = manifest.lastIndexOf("</application>")
      AndroidLibraries.packageOf(manifest) match {
        case _ if end < 0 => Left("the app's AndroidManifest.xml has no application to put the notices' entries in")
        case None => Left("the app's AndroidManifest.xml names no package, which the notices' provider is named by")
        case Some(pkg) =>
          // at the start of the line it is on, so it keeps its indent
          val line = manifest.lastIndexOf('\n', end) + 1
          val at = if (manifest.substring(line, end).trim.isEmpty) line else end
          Right(manifest.substring(0, at) + entries(pkg) + manifest.substring(at))
      }
    }
}

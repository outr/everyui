package everyui.sbt

/** What an Android app that updates itself needs (`everyui.update.SelfUpdate`), written from its build
  * (`everyuiSelfUpdate`) rather than by hand: the permissions to install apps, and to update them with no question where
  * Android allows it, the meta-data by which EveryUI knows the build has it, the receiver Android answers, and the
  * shrinker's rule for that. A build without it has none of these: a store refuses an app that may install others
  * without a reason, and updates its own.
  *
  * The plugin's tasks put these together (EveryUIPlugin); what is here is the text of each. */
object AndroidSelfUpdate {
  /** Where Android answers an install, EveryUI's own. */
  val receiverClass: String = "everyui.render.SelfUpdateReceiver"

  /** The meta-data EveryUI looks for (`SelfUpdateAccess`). */
  val meta: String = "everyui.selfupdate"

  /** To install apps, which the person lets each app do in the settings, and to update one with no question asked. */
  val permissions: Seq[String] = Seq("android.permission.REQUEST_INSTALL_PACKAGES",
    "android.permission.UPDATE_PACKAGES_WITHOUT_USER_ACTION")

  /** The application's entries. */
  val entries: String =
    s"""    <!-- an app that updates itself, written by sbt-everyui from everyuiSelfUpdate -->
       |    <meta-data android:name="$meta" android:value="true" />
       |    <receiver android:name="$receiverClass" android:exported="false" />
       |""".stripMargin

  /** `manifest` with the entries put at the end of its application and the permissions it does not declare already put
    * before the application, where `on`; as it is where not. It must have an application, and must not declare what is
    * written here itself. */
  def manifest(manifest: String, on: Boolean): Either[String, String] = {
    val start = manifest.indexOf("<application")
    val end = manifest.lastIndexOf("</application>")
    if (!on) Right(manifest)
    else if (start < 0 || end < 0)
      Left("the app's AndroidManifest.xml has no application to put an update's entries in")
    else if (manifest.contains("\"" + meta + "\"") || manifest.contains(receiverClass))
      Left("the app's AndroidManifest.xml declares its own updates itself: leave them to everyuiSelfUpdate")
    else {
      // at the start of the line each is on, so it keeps its indent
      def lineOf(at: Int): Int = {
        val line = manifest.lastIndexOf('\n', at) + 1
        if (manifest.substring(line, at).trim.isEmpty) line else at
      }
      val endAt = lineOf(end)
      val startAt = lineOf(start)
      val indent = manifest.substring(startAt, start).takeWhile(_ == ' ')
      val uses = permissions.filterNot(p => manifest.contains("\"" + p + "\""))
        .map(p => s"""$indent<uses-permission android:name="$p" />\n""").mkString
      Right(manifest.substring(0, startAt) + uses + manifest.substring(startAt, endAt) + entries +
        manifest.substring(endAt))
    }
  }

  /** The shrinker's rule for the receiver the manifest names, or nothing where not `on`. */
  def rules(on: Boolean): String =
    if (!on) ""
    else "# An app that updates itself, written by sbt-everyui from everyuiSelfUpdate: what the manifest names.\n" +
      s"-keep class $receiverClass { *; }\n"
}

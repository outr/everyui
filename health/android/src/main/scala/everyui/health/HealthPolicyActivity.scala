package everyui.health

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle

/** What Health Connect opens to show why the app reads health data (its permissions screen's privacy policy link,
  * `androidx.health.ACTION_SHOW_PERMISSIONS_RATIONALE`, and on Android 14 and later the permission usage
  * `VIEW_PERMISSION_USAGE` through its alias): the app's privacy policy, opened in the browser, after which it is
  * gone. sbt-everyui declares it, its alias and the policy's address (the application's meta-data
  * "everyui.health.privacyPolicy", from `everyuiHealthPrivacyPolicy`) from `everyuiHealth`. It shows nothing itself
  * (a translucent theme), so the person goes from Health Connect straight to the page. */
class HealthPolicyActivity extends Activity {
  override def onCreate(state: Bundle): Unit = {
    super.onCreate(state)
    HealthPolicyActivity.policy(this).foreach { url =>
      try startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)))
      catch { case t: Throwable => everyui.render.Platform.logError("health: nothing opens the privacy policy " + url, t) }
    }
    finish()
  }
}

object HealthPolicyActivity {
  /** The application's meta-data naming the privacy policy's address. */
  val meta: String = "everyui.health.privacyPolicy"

  def policy(activity: Activity): Option[String] =
    try {
      val info = activity.getPackageManager.getApplicationInfo(activity.getPackageName, PackageManager.GET_META_DATA)
      Option(info.metaData).flatMap(m => Option(m.getString(meta))).filter(_.nonEmpty)
    }
    catch { case _: Throwable => None }
}

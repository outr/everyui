package everyui.render

import android.app.PendingIntent
import android.content.{Context, Intent}
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import java.io.{InputStream, OutputStream}

/** What an app installing a newer build of itself asks of Android's PackageInstaller, for both ways it may: the one the
  * viewer watches ([[AppInstaller]]) and the one that keeps itself up to date (`SelfUpdateAccess`). */
private[render] object InstallSession {
  /** Whether the person lets the app install apps: Android 8's per-app "install unknown apps". Before it one switch
    * stood for every app, and the system's installer says so itself. */
  def allowed(context: Context): Boolean =
    Build.VERSION.SDK_INT < 26 || context.getPackageManager.canRequestPackageInstalls()

  /** The settings page where they do: this app's own, or before Android 8 the security settings. */
  def page(context: Context): Intent =
    if (Build.VERSION.SDK_INT >= 26)
      new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + context.getPackageName))
    else new Intent(Settings.ACTION_SECURITY_SETTINGS)

  /** A session that puts a whole new APK of this app in the place of the one installed. */
  def params(context: Context): PackageInstaller.SessionParams = {
    val params = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
    params.setAppPackageName(context.getPackageName)
    params
  }

  /** All of `in` written to `out`, `each` told of every piece as it is written. A copy by hand:
    * InputStream.transferTo is Android 13's. */
  def copy(in: InputStream, out: OutputStream)(each: (Array[Byte], Int) => Unit): Unit = {
    val buffer = new Array[Byte](64 * 1024)
    var n = in.read(buffer)
    while (n >= 0) {
      out.write(buffer, 0, n)
      each(buffer, n)
      n = in.read(buffer)
    }
  }

  /** Where Android answers session `id`: `intent` sent to a receiver of this app's. It writes its answer into the
    * intent, so it must be able to (from Android 14 it refuses one it cannot); it alone is handed it. */
  def answer(context: Context, intent: Intent, id: Int): PendingIntent = {
    val flags = PendingIntent.FLAG_UPDATE_CURRENT |
      (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
    PendingIntent.getBroadcast(context, id, intent, flags)
  }
}

package everyui.render

import android.content.Context
import android.content.pm.{PackageInfo, PackageManager, Signature}
import android.os.Build
import java.io.{File, FileInputStream}
import java.security.MessageDigest

/** An update's file in the app's own storage, which no other app can reach and no backup takes: named by its hash, a
  * part while it comes and an APK once it has been checked; and what Android reads of it, and of the app installed
  * (`UpdateFacts`). Off the main thread, as each reads the whole file. */
private[render] object UpdateFiles {
  private def folder(context: Context): File = new File(context.getNoBackupFilesDir, "everyui-update")

  /** The file as it comes. */
  def part(context: Context, sha256: String): File = new File(folder(context), sha256 + ".part")

  /** The file once checked. */
  def staged(context: Context, sha256: String): File = new File(folder(context), sha256 + ".apk")

  /** A place made for the file `sha256`, and any other's removed. */
  def ready(context: Context, sha256: String): Unit = {
    folder(context).mkdirs()
    remove(context, _.startsWith(sha256 + "."))
  }

  /** Every file of an update's removed. */
  def clear(context: Context): Unit = remove(context, _ => false)

  private def remove(context: Context, keep: String => Boolean): Unit =
    Option(folder(context).listFiles()).foreach(_.foreach(f => if (!keep(f.getName)) f.delete()))

  /** The SHA-256 of `file`, in hexadecimal. */
  def hash(file: File): String = {
    val digest = MessageDigest.getInstance("SHA-256")
    val in = new FileInputStream(file)
    try {
      val buffer = new Array[Byte](64 * 1024)
      var n = in.read(buffer)
      while (n >= 0) {
        digest.update(buffer, 0, n)
        n = in.read(buffer)
      }
    }
    finally in.close()
    SelfUpdateRules.hex(digest.digest())
  }

  // both, though the second is the first's older form: Android 9 and 10 look at a file's signatures only where the old
  // one is asked for (PackageManager.getPackageArchiveInfo), and tell who signed it before only by the new one
  private def flags: Int =
    if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES | PackageManager.GET_SIGNATURES
    else PackageManager.GET_SIGNATURES

  /** What Android reads of `file` as an app, its signature verified; None where it is none, or not signed soundly. */
  def facts(context: Context, file: File): Option[UpdateFacts] =
    Option(context.getPackageManager.getPackageArchiveInfo(file.getAbsolutePath, flags)).map(read)

  /** The app installed. */
  def installed(context: Context): UpdateFacts =
    read(context.getPackageManager.getPackageInfo(context.getPackageName, flags))

  /** The version installed, by its code and name, with nothing of its signature: quick enough for any thread. */
  def version(context: Context): (Long, String) = {
    val info = context.getPackageManager.getPackageInfo(context.getPackageName, 0)
    (code(info), Option(info.versionName).getOrElse(""))
  }

  private def code(info: PackageInfo): Long =
    if (Build.VERSION.SDK_INT >= 28) info.getLongVersionCode else info.versionCode.toLong

  private def read(info: PackageInfo): UpdateFacts = {
    val app = Option(info.applicationInfo)
    val least = if (Build.VERSION.SDK_INT >= 24) app.map(_.minSdkVersion).getOrElse(0) else 0
    UpdateFacts(Option(info.packageName).getOrElse(""), code(info), Option(info.versionName).getOrElse(""), least,
      app.map(_.targetSdkVersion).getOrElse(0), signers(info))
  }

  private def signers(info: PackageInfo): UpdateSigners =
    if (Build.VERSION.SDK_INT >= 28) Option(info.signingInfo) match {
      case None => UpdateSigners(Set.empty)
      case Some(signing) =>
        val now = prints(signing.getApkContentsSigners)
        // (there is no history of an app signed by several)
        val all = if (signing.hasMultipleSigners) Set.empty[String] else prints(signing.getSigningCertificateHistory)
        UpdateSigners(now, all -- now)
    }
    else UpdateSigners(prints(info.signatures))

  private def prints(signatures: Array[Signature]): Set[String] =
    Option(signatures).map(_.toList).getOrElse(Nil).filter(_ != null).map(s =>
      SelfUpdateRules.hex(MessageDigest.getInstance("SHA-256").digest(s.toByteArray))).toSet
}

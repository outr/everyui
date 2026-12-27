package everyui.render

import android.content.{Context, Intent}
import java.io.{File, FileInputStream, FileOutputStream}
import java.nio.charset.StandardCharsets.US_ASCII
import java.security.{MessageDigest, SecureRandom}

/** What tells an intent EveryUI made (a notification's tap or button, a widget's, a tile's, a conversation's shortcut)
  * from one another app made to look like it: the app's activity is open to every app, as a launcher needs it to be, and
  * a page's `intent:` link reaches it too. Each of EveryUI's own carries a random secret of this installation, kept in
  * the app's own files (and in no backup). An intent without it is a plain launch: the activity reads none of its
  * extras named "everyui." (`LaunchParams.dropped`), so no other app can say that a button was pressed or a reply typed.
  * (0.1.126) */
private[everyui] object LaunchSeal {
  private var kept = ""

  /** `intent`, to the app's activity, sealed as EveryUI's own. */
  def seal(context: Context, intent: Intent): Intent = intent.putExtra(LaunchParams.sealKey, secret(context))

  /** What the activity reads of `intent`: itself where it holds nothing of EveryUI's, else a copy without the seal, and
    * without the rest of EveryUI's where the seal is not this installation's. (A copy: Android hands the activity made
    * again after a rotation the one it was given, its seal with it.) One whose extras cannot be read has none. */
  def opened(context: Context, intent: Intent): Intent = if (intent == null) null else {
    import scala.jdk.CollectionConverters.*
    try {
      val names = Option(intent.getExtras).map(_.keySet.asScala.toSet).getOrElse(Set.empty[String])
      if (!names.exists(LaunchParams.ours)) intent
      else {
        val seal = Option(intent.getStringExtra(LaunchParams.sealKey)).getOrElse("")
        val trusted = MessageDigest.isEqual(seal.getBytes(US_ASCII), secret(context).getBytes(US_ASCII))
        if (!trusted) Platform.log("launch: another app's, or one from before an update: what it says as EveryUI's own not read")
        val read = new Intent(intent)
        LaunchParams.dropped(names, trusted).foreach(n => read.removeExtra(n))
        read
      }
    }
    catch { case t: Throwable =>
      Platform.log("launch: its extras cannot be read: " + t.getClass.getName)
      new Intent(intent).replaceExtras(null: android.os.Bundle)
    }
  }

  // made the first time anything is sealed or read; one that cannot be written lasts as long as the process
  private def secret(context: Context): String = synchronized {
    if (kept.isEmpty) {
      val file = new File(context.getNoBackupFilesDir, "everyui.seal")
      val had = read(file)
      if (had.length == length) kept = had
      else {
        val bytes = new Array[Byte](length / 2)
        new SecureRandom().nextBytes(bytes)
        kept = bytes.map(b => String.format("%02x", Integer.valueOf(b & 0xff))).mkString
        try {
          val written = new File(file.getParentFile, "everyui.seal.new")
          val out = new FileOutputStream(written)
          try {
            out.write(kept.getBytes(US_ASCII))
            out.getFD.sync()
          }
          finally out.close()
          if (!written.renameTo(file)) throw new java.io.IOException("not renamed")
        }
        catch { case e: java.io.IOException => Platform.logError("launch: the seal not kept", e) }
      }
    }
    kept
  }

  private val length = 64

  // what `file` holds, "" where it is not there or cannot be read
  private def read(file: File): String = if (!file.isFile) "" else try {
    val in = new FileInputStream(file)
    try {
      val bytes = new Array[Byte](length + 1)
      new String(bytes, 0, math.max(0, in.read(bytes)), US_ASCII)
    }
    finally in.close()
  }
  catch { case _: java.io.IOException => "" }
}

package everyui.render

import android.app.{Notification, NotificationManager, PendingIntent}
import android.content.{Context, Intent}
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import java.io.{File, FileOutputStream}
import java.util.concurrent.atomic.AtomicInteger

/** The files a notification's pictures are kept in, under the app's cache (`NoticeFileRules`): written as a picture is
  * fetched (`NoticeImages`), handed to Android's notification shade through EveryUI's provider (`NoticeFileProvider`,
  * which sbt-everyui declares beside `PushService`) with read granted to the shade, named on the notification, and
  * deleted once nothing shown names them: as the notification is dismissed (`NoticeFilesReceiver`, its delete intent),
  * tapped or closed, or posted again without them, and swept as each push comes (`sweep`). */
private[render] object NoticeFiles {
  private val dismissedAction = "everyui.notice.DISMISSED"
  private val tagExtra = "everyui.notice.tag"
  private val idExtra = "everyui.notice.id"
  private val made = new AtomicInteger()
  private val shade = "com.android.systemui"

  def directory(context: Context): File = new File(context.getCacheDir, NoticeFileRules.directory)

  /** Whether the app's manifest declares EveryUI's provider: without it the shade cannot read a file, and a
    * conversation's message is posted without its picture. */
  def provided(context: Context): Boolean = try {
    context.getPackageManager.resolveContentProvider(NoticeFileRules.authority(context.getPackageName), 0) != null
  }
  catch { case _: Throwable => false }

  /** `bitmap` written as a file of the type `mimeType` was turned into (a JPEG as a JPEG, anything else as a PNG,
    * which keeps its transparency): its name, None where it could not be written. */
  def write(context: Context, bitmap: Bitmap, mimeType: String): Option[String] = try {
    val dir = directory(context)
    dir.mkdirs()
    val name = NoticeFileRules.name(System.currentTimeMillis(), made.incrementAndGet(), mimeType)
    val out = new FileOutputStream(new File(dir, name))
    try {
      if (NoticeFileRules.typeOf(name) == "image/jpeg") bitmap.compress(Bitmap.CompressFormat.JPEG, 88, out)
      else bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
    }
    finally out.close()
    Some(name)
  }
  catch { case t: Throwable =>
    Platform.logError("notice: picture not kept", t)
    None
  }

  /** Whether the file `name` is still there. */
  def exists(context: Context, name: String): Boolean =
    NoticeFileRules.valid(name) && new File(directory(context), name).isFile

  /** The address the shade reads the file `name` at, read granted to it. */
  def uri(context: Context, name: String): Uri = {
    val uri = Uri.parse(NoticeFileRules.uri(context.getPackageName, name))
    try context.grantUriPermission(shade, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
    catch { case t: Throwable => Platform.log("notice: read of a picture not granted to the shade: " + t.getMessage) }
    uri
  }

  /** `builder`'s notification made to name `names` and, where it names any, to say so when it is dismissed. */
  def named(context: Context, builder: Notification.Builder, names: Set[String], tag: String, id: Int): Unit =
    if (names.nonEmpty) {
      val extras = new Bundle
      extras.putStringArray(NoticeFileRules.extra, names.toArray)
      builder.addExtras(extras)
      val intent = marked(new Intent(context, classOf[NoticeFilesReceiver]).setAction(dismissedAction), names, tag, id)
      builder.setDeleteIntent(PendingIntent.getBroadcast(context, (tag + "#" + id.toString + "#files").hashCode, intent,
        PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT))
    }

  /** `intent` (a notification's delete intent, or its tap's) naming the files the notification shown as `tag` and
    * `id` shows, for `letGo` to read. */
  def marked(intent: Intent, names: Set[String], tag: String, id: Int): Intent =
    if (names.isEmpty) intent
    else intent.putExtra(NoticeFileRules.extra, names.toArray).putExtra(tagExtra, tag).putExtra(idExtra, id)

  /** `intent` naming the notification shown as `tag` and `id`, for `atOf` to read (`NoticeGroups.leaving`). */
  def at(intent: Intent, tag: String, id: Int): Intent = intent.putExtra(tagExtra, tag).putExtra(idExtra, id)

  /** The notification a delete intent names (`marked`, `at`), None where it names none. */
  def atOf(intent: Intent): Option[(String, Int)] =
    if (intent == null || !intent.hasExtra(idExtra)) None
    else Some((Option(intent.getStringExtra(tagExtra)).getOrElse(""), intent.getIntExtra(idExtra, 0)))

  /** The files the notification shown as `tag` and `id` names, where it is shown. */
  def shownAt(notify: NotificationManager, tag: String, id: Int): Set[String] = try {
    notify.getActiveNotifications.toList
      .filter(s => Option(s.getTag).getOrElse("") == tag && s.getId == id)
      .flatMap(s => names(s.getNotification)).toSet
  }
  catch { case _: Throwable => Set.empty }

  /** The files named by what Android shows but `except` (by tag and id: one being replaced or taken away, which
    * Android may still list for a moment); None where it cannot be read. */
  def shown(notify: NotificationManager, except: (String, Int) => Boolean): Option[Set[String]] = try {
    Some(notify.getActiveNotifications.toList
      .filter(s => !except(Option(s.getTag).getOrElse(""), s.getId))
      .flatMap(s => names(s.getNotification)).toSet)
  }
  catch { case t: Throwable =>
    Platform.logError("notice: the notifications shown not read", t)
    None
  }

  private def names(n: Notification): List[String] =
    Option(n.extras).flatMap(e => Option(e.getStringArray(NoticeFileRules.extra))).toList.flatMap(_.toList)

  /** The files of `before` that a notification posted as `tag` and `id`, naming `kept`, no longer shows, deleted
    * unless another notification shows them. */
  def replaced(context: Context, notify: NotificationManager, before: Set[String], kept: Set[String], tag: String,
               id: Int): Unit = {
    val gone = NoticeFileRules.dropped(before, kept)
    if (gone.nonEmpty) {
      val others = shown(notify, (t, i) => t == tag && i == id).getOrElse(gone)
      delete(context, NoticeFileRules.dropped(gone, others))
    }
  }

  /** The files nothing Android shows names, past a minute old, deleted, and, where what it shows cannot be read, those
    * past a day (`NoticeFileRules.swept`): for a notification dismissed or closed while the app's process was not
    * there to hear it. `except` is left out of what is shown (one just taken away), and `keep` added to it (the
    * files of one just posted, which Android may not list yet). */
  def sweep(context: Context, notify: NotificationManager, except: (String, Int) => Boolean = (_, _) => false,
            keep: Set[String] = Set.empty): Unit = try {
    val dir = directory(context)
    val files = Option(dir.listFiles).toList.flatMap(_.toList).filter(_.isFile).map(f => (f.getName, f.lastModified))
    if (files.nonEmpty)
      delete(context, NoticeFileRules.swept(files, shown(notify, except).map(_ ++ keep), System.currentTimeMillis()).toSet)
  }
  catch { case t: Throwable => Platform.logError("notice: pictures not swept", t) }

  /** A notification gone, as `intent` (its delete intent, or its tap's, `marked`) says: the files it showed deleted
    * unless another shows them, and the rest swept. Nothing for an intent that names none. */
  def letGo(context: Context, intent: Intent): Unit = if (intent != null && intent.hasExtra(NoticeFileRules.extra)) {
    val notify = context.getSystemService(classOf[NotificationManager])
    val tag = Option(intent.getStringExtra(tagExtra)).getOrElse("")
    val id = intent.getIntExtra(idExtra, 0)
    val gone = Option(intent.getStringArrayExtra(NoticeFileRules.extra)).toList.flatMap(_.toList).toSet
    val except = (t: String, i: Int) => t == tag && i == id
    val others = shown(notify, except).getOrElse(gone)
    delete(context, NoticeFileRules.dropped(gone, others))
    sweep(context, notify, except)
  }

  /** Every file kept deleted, with none shown any more. */
  def empty(context: Context): Unit =
    delete(context, Option(directory(context).listFiles).toList.flatMap(_.toList).filter(_.isFile).map(_.getName).toSet)

  /** The files `names` deleted, whatever shows them. */
  def delete(context: Context, names: Set[String]): Unit = names.filter(NoticeFileRules.valid).foreach { n =>
    try context.revokeUriPermission(Uri.parse(NoticeFileRules.uri(context.getPackageName, n)),
      Intent.FLAG_GRANT_READ_URI_PERMISSION)
    catch { case _: Throwable => () }
    new File(directory(context), n).delete()
  }
}

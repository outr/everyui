package everyui.render

import android.content.{ContentProvider, ContentValues}
import android.database.{Cursor, MatrixCursor}
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.{File, FileNotFoundException}

/** The pictures of the app's notifications (`NoticeFiles`), read by Android's notification shade at
  * `content://<package>.everyui.notices/<name>`: read-only, one file of the cache's everyui-notices directory a name
  * (`NoticeFileRules.valid`, never a path), and only for whom read is granted (the shade, `NoticeFiles.uri`, and the
  * system as it posts the notification), the provider not being exported. sbt-everyui declares it, with grantUriPermissions,
  * beside `PushService`. EveryUI's own rather than androidx.core's FileProvider, which wants its paths as an XML
  * resource in the app's own resources. */
class NoticeFileProvider extends ContentProvider {
  override def onCreate(): Boolean = true

  private def file(uri: Uri): Option[File] = Option(getContext).flatMap { context =>
    Option(uri.getLastPathSegment).filter(NoticeFileRules.valid).filter(_ => uri.getPathSegments.size == 1)
      .map(n => new File(NoticeFiles.directory(context), n)).filter(_.isFile)
  }

  override def openFile(uri: Uri, mode: String): ParcelFileDescriptor = {
    if (mode != "r") throw new SecurityException("the pictures of notifications are read only")
    file(uri) match {
      case Some(f) => ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)
      case None => throw new FileNotFoundException(uri.toString)
    }
  }

  override def getType(uri: Uri): String =
    Option(uri.getLastPathSegment).filter(NoticeFileRules.valid).map(NoticeFileRules.typeOf).orNull

  // a name and size, as a reader asks of an openable file
  override def query(uri: Uri, projection: Array[String], selection: String, args: Array[String],
                     order: String): Cursor = file(uri) match {
    case Some(f) =>
      val columns = Option(projection).getOrElse(Array(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE))
        .filter(c => c == OpenableColumns.DISPLAY_NAME || c == OpenableColumns.SIZE)
      val cursor = new MatrixCursor(columns)
      val row = new Array[AnyRef](columns.length)
      columns.indices.foreach { i =>
        row(i) = if (columns(i) == OpenableColumns.SIZE) java.lang.Long.valueOf(f.length) else f.getName
      }
      cursor.addRow(row)
      cursor
    case None => null
  }

  override def insert(uri: Uri, values: ContentValues): Uri = throw new UnsupportedOperationException("read only")
  override def update(uri: Uri, values: ContentValues, selection: String, args: Array[String]): Int =
    throw new UnsupportedOperationException("read only")
  override def delete(uri: Uri, selection: String, args: Array[String]): Int =
    throw new UnsupportedOperationException("read only")
}

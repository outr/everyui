package everyui.media

/** Where a PDF comes from (`PdfView.source`): its bytes, a file on the device (the desktop, Qt, Android; on the web a
  * path is read as an address), or an address, fetched (a relative one against `Platform.origin()` on the web, the app's
  * own files elsewhere, as a picture's is). */
sealed trait PdfSource

object PdfSource {
  case class Bytes(bytes: Array[Byte]) extends PdfSource

  case class File(path: String) extends PdfSource

  case class Url(url: String) extends PdfSource
}

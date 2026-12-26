package everyui.render

import everyui.media.{PdfDocument, PdfProblem, PdfSource}

/** PDFs on Android (everyui.media.PdfView): the system's own PdfRenderer (`AndroidPdfDocument`), which draws a page as
  * a bitmap and reads no words before Android 15, so a selection is not offered here. A file is read and an address
  * fetched off the main thread; a site-absolute path is the APK's asset, as a picture's is. Nothing here opens a file of
  * the app's own in another app (it would need a content provider of the app's), so a PDF that does not show is offered
  * for saving alone. */
object PdfAccess {
  def renders(): Boolean = true

  def opensFiles(): Boolean = false

  def read(source: PdfSource, done: Either[String, Array[Byte]] => Unit): Unit = source match {
    case PdfSource.Bytes(b) => done(Right(b))
    case other => Platform.offThread(() => {
      val got = try Right(other match {
        case PdfSource.File(path) => Host.fileBytes(new java.io.File(path.stripPrefix("file://")))
        case PdfSource.Url(url) =>
          val at = Host.address(url)
          if (at.startsWith("http://") || at.startsWith("https://")) everyui.network.PinnedFetch.good(at).map { answer =>
            try Host.bytesOf(answer.body().byteStream()) finally answer.close()
          }.getOrElse {
            val c = new java.net.URL(at).openConnection().asInstanceOf[java.net.HttpURLConnection]
            try {
              if (c.getResponseCode / 100 != 2) throw new java.io.IOException("status " + c.getResponseCode.toString)
              Host.bytesOf(c.getInputStream)
            } finally c.disconnect()
          }
          else {
            val in = Host.activity.getAssets.open(at)
            try Host.bytesOf(in) finally in.close()
          }
        case PdfSource.Bytes(b) => b
      }) catch { case t: Throwable => Left(String.valueOf(t.getMessage)) }
      Platform.later(() => done(got))
    })
  }

  def open(bytes: Array[Byte], done: Either[PdfProblem, PdfDocument] => Unit): Unit = Platform.offThread(() => {
    val opened = AndroidPdfDocument.open(bytes)
    Platform.later(() => done(opened))
  })
}

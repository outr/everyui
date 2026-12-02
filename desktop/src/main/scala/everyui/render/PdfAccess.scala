package everyui.render

import everyui.media.{PdfDocument, PdfProblem, PdfSource}

import java.io.File

/** PDFs on the JavaFX desktop (everyui.media.PdfView): Apache PDFBox (`DesktopPdfDocument`), Apache-2.0 like EveryUI
  * and pure Java, so it adds no native library to an app's distribution and runs wherever the JVM does. A file is read
  * and an address fetched off the thread that draws; a site-absolute path is the app's own file, as a picture's is. */
object PdfAccess {
  def renders(): Boolean = true

  /** A file opens in the desktop's app for it (`Platform.openUrl`). */
  def opensFiles(): Boolean = true

  def read(source: PdfSource, done: Either[String, Array[Byte]] => Unit): Unit = source match {
    case PdfSource.Bytes(b) => done(Right(b))
    case PdfSource.File(path) => off(done)(() => java.nio.file.Files.readAllBytes(new File(path).toPath))
    case PdfSource.Url(url) => off(done) { () =>
      val at = Host.address(url)
      if (at.startsWith("file:")) java.nio.file.Files.readAllBytes(new File(new java.net.URI(at)).toPath)
      else {
        val client = java.net.http.HttpClient.newBuilder().followRedirects(java.net.http.HttpClient.Redirect.NORMAL).build()
        val answer = client.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(at)).GET().build(),
          java.net.http.HttpResponse.BodyHandlers.ofByteArray())
        if (answer.statusCode() / 100 != 2) throw new java.io.IOException("status " + answer.statusCode().toString)
        answer.body()
      }
    }
  }

  def open(bytes: Array[Byte], done: Either[PdfProblem, PdfDocument] => Unit): Unit = {
    val worker = DesktopPdfDocument.worker()
    worker.execute(() => {
      val opened: Either[PdfProblem, PdfDocument] =
        try Right(new DesktopPdfDocument(org.apache.pdfbox.Loader.loadPDF(bytes), worker))
        catch {
          case _: org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException => Left(PdfProblem.Encrypted)
          case t: Throwable => Left(PdfProblem.Damaged(String.valueOf(t.getMessage)))
        }
      if (opened.isLeft) worker.shutdown()
      Platform.later(() => done(opened))
    })
  }

  private def off(done: Either[String, Array[Byte]] => Unit)(read: () => Array[Byte]): Unit = Platform.offThread(() => {
    val got = try Right(read()) catch { case t: Throwable => Left(String.valueOf(t.getMessage)) }
    Platform.later(() => done(got))
  })
}

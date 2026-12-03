package everyui.render

import everyui.media.{PdfDocument, PdfProblem, PdfSource}
import everyui.qt.Host

/** PDFs on Qt (everyui.media.PdfView): Qt PDF's renderer where the build has everyui-qt-media and the machine Qt PDF
  * (`QtPdf`, found by name, as the players are), else none, and the view says so. A file is read and an address
  * fetched off the thread that draws; a relative address is the app's own file, as a picture's is. */
object PdfAccess {
  // (asked by the first PdfView given a source: its library loaded then, and only where the machine has Qt PDF)
  private lazy val found: Option[QtPdf] = everyui.qt.Os.made[QtPdf]("everyui.render.QtPdfDocs").filter(_.loads())

  def renders(): Boolean = found.nonEmpty

  /** A file opens in the desktop's app for it (`Platform.openUrl`). */
  def opensFiles(): Boolean = true

  def read(source: PdfSource, done: Either[String, Array[Byte]] => Unit): Unit = source match {
    case PdfSource.Bytes(b) => done(Right(b))
    case PdfSource.File(path) => file(path, done)
    case PdfSource.Url(url) =>
      val at = Platform.address(url)
      if (at.startsWith("http://") || at.startsWith("https://"))
        everyui.network.NetworkBackend.http(everyui.network.HttpCall("GET", at, binary = true, timeout = 60.0)).attempt.map { r =>
          val answer = r.toOption
          val got: Either[String, Array[Byte]] = answer match {
            case None => Left("no answer")
            case Some(a) if a.status >= 200 && a.status < 300 => a.bytes.toRight("no bytes")
            case Some(a) => Left("status " + a.status.toString)
          }
          Host.after(0.0, () => done(got))
        }.start()
      else file(Host.file(at), done)
  }

  def open(bytes: Array[Byte], done: Either[PdfProblem, PdfDocument] => Unit): Unit = found match {
    case None => done(Left(PdfProblem.NoRenderer))
    case Some(pdf) => pdf.open(bytes, done)
  }

  private def file(path: String, done: Either[String, Array[Byte]] => Unit): Unit = Platform.offThread(() => {
    val got = try Right(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(path.stripPrefix("file://"))))
      catch { case t: Exception => Left(String.valueOf(t.getMessage)) }
    Platform.later(() => done(got))
  })
}

package everyui.render

import android.graphics.pdf.PdfRenderer
import android.graphics.{Bitmap, Color}
import android.os.ParcelFileDescriptor
import everyui.media.{PdfDocument, PdfProblem, PdfWord}

import java.io.File
import java.util.concurrent.{ExecutorService, Executors}

/** A PDF Android's PdfRenderer has open (PdfAccess): its bytes in a file of the app's own (PdfRenderer reads a file
  * descriptor), drawn a page at a time on a thread of its own (PdfRenderer opens one page at once), onto white, as a
  * PNG held as a source (`FileAccess.source`) until `release`. PdfRenderer reads no words before Android 15, and its
  * words since are by the line, not the word, so none are read here. */
class AndroidPdfDocument(file: File, descriptor: ParcelFileDescriptor, renderer: PdfRenderer, worker: ExecutorService)
  extends PdfDocument {
  private var held: Set[String] = Set.empty
  @volatile private var closed = false

  val pageCount: Int = renderer.getPageCount

  private val sizes: Vector[(Double, Double)] = Vector.tabulate(pageCount) { i =>
    val page = renderer.openPage(i)
    try (page.getWidth.toDouble, page.getHeight.toDouble) finally page.close()
  }

  def pageSize(index: Int): (Double, Double) = sizes(index)

  def render(index: Int, scale: Double, done: Option[String] => Unit): Unit = if (closed) done(None) else worker.execute(() => {
    val png: Option[Array[Byte]] = if (closed) None else try {
      val (w, h) = sizes(index)
      val bitmap = Bitmap.createBitmap(math.max(1, math.round(w * scale).toInt), math.max(1, math.round(h * scale).toInt),
        Bitmap.Config.ARGB_8888)
      bitmap.eraseColor(Color.WHITE)
      val page = renderer.openPage(index)
      try page.render(bitmap, null, null, AndroidPdfDocument.forDisplay) finally page.close()
      val out = new java.io.ByteArrayOutputStream()
      bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
      bitmap.recycle()
      Some(out.toByteArray)
    } catch { case _: Throwable => None }
    Platform.later(() => if (closed || png.isEmpty) done(None) else {
      val address = FileAccess.source(png.get, "image/png")
      held += address
      done(Some(address))
    })
  })

  def release(address: String): Unit = if (held.contains(address)) {
    held -= address
    FileAccess.release(address)
  }

  def readsWords: Boolean = false

  def words(index: Int, done: List[PdfWord] => Unit): Unit = done(Nil)

  def close(): Unit = if (!closed) {
    closed = true
    held.foreach(FileAccess.release)
    held = Set.empty
    worker.execute(() => {
      try renderer.close() catch { case _: Throwable => () }
      try descriptor.close() catch { case _: Throwable => () }
      file.delete()
      ()
    })
    worker.shutdown()
  }
}

object AndroidPdfDocument {
  /** PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY (a static of a nested Java class, which Scala does not reach). */
  val forDisplay: Int = 1

  /** `bytes` opened, on the thread asking (not the main one): locked or damaged as PdfRenderer says. */
  def open(bytes: Array[Byte]): Either[PdfProblem, PdfDocument] = {
    val file = File.createTempFile("everyui-pdf-", ".pdf", Host.activity.getCacheDir)
    try {
      Host.writeFile(file, bytes)
      val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
      try {
        val renderer = new PdfRenderer(descriptor)
        val worker = Executors.newSingleThreadExecutor { r =>
          val t = new Thread(r, "everyui-pdf")
          t.setDaemon(true)
          t
        }
        Right(new AndroidPdfDocument(file, descriptor, renderer, worker))
      } catch {
        case _: SecurityException =>
          descriptor.close()
          file.delete()
          Left(PdfProblem.Encrypted)
        case t: Throwable =>
          descriptor.close()
          file.delete()
          Left(PdfProblem.Damaged(String.valueOf(t.getMessage)))
      }
    } catch {
      case t: Throwable =>
        file.delete()
        Left(PdfProblem.Damaged(String.valueOf(t.getMessage)))
    }
  }
}

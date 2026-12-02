package everyui.render

import everyui.media.{PdfDocument, PdfProblem, PdfSource}
import org.scalajs.dom

import scala.scalajs.js
import scala.scalajs.js.typedarray.*

/** PDFs on the web (everyui.media.PdfView): pdf.js (`PdfJs`), loaded the first time one is opened. A source that is not
  * bytes is fetched (a file's path is taken as an address); "open elsewhere" opens the PDF in a tab of its own, as the
  * browser shows one. */
object PdfAccess {
  def renders(): Boolean = true

  def opensFiles(): Boolean = true

  def read(source: PdfSource, done: Either[String, Array[Byte]] => Unit): Unit = source match {
    case PdfSource.Bytes(b) => done(Right(b))
    case PdfSource.File(path) => fetch(path, done)
    case PdfSource.Url(url) => fetch(url, done)
  }

  def open(bytes: Array[Byte], done: Either[PdfProblem, PdfDocument] => Unit): Unit = PdfJs.load { ok =>
    if (!ok) done(Left(PdfProblem.NoRenderer))
    else {
      val task = PdfJs.lib.getDocument(js.Dynamic.literal(
        data = { val b = bytes.toTypedArray; new Uint8Array(b.buffer, b.byteOffset, b.length) },
        cMapUrl = PdfJs.directory("cmaps"), cMapPacked = true,
        standardFontDataUrl = PdfJs.directory("standard_fonts"), wasmUrl = PdfJs.directory("wasm"),
        iccUrl = PdfJs.directory("iccs"), isEvalSupported = false, enableScripting = false))
      var locked = false
      // a password asked for is one the view does not ask the person for: the document is locked
      task.onPassword = (_: js.Any, _: js.Any) => {
        locked = true
        task.destroy()
        ()
      }
      task.promise.asInstanceOf[js.Promise[js.Dynamic]].`then`[Unit]((doc: js.Dynamic) => {
        val count = doc.numPages.asInstanceOf[Int]
        val pages = js.Array((1 to count).map(n => doc.getPage(n).asInstanceOf[js.Promise[js.Dynamic]])*)
        js.Promise.all(pages).`then`[Unit]((loaded: js.Array[js.Dynamic]) => {
          done(Right(new WebPdfDocument(doc, loaded.toVector)))
        }, js.defined((e: Any) => done(Left(PdfProblem.Damaged(String.valueOf(e))))): js.UndefOr[js.Function1[Any, Unit]])
        ()
      }, js.defined((e: Any) => {
        val name = String.valueOf(e.asInstanceOf[js.Dynamic].name)
        done(Left(if (locked || name == "PasswordException") PdfProblem.Encrypted
          else PdfProblem.Damaged(String.valueOf(e.asInstanceOf[js.Dynamic].message))))
      }): js.UndefOr[js.Function1[Any, Unit]])
    }
  }

  private def fetch(url: String, done: Either[String, Array[Byte]] => Unit): Unit =
    dom.fetch(url).`then`[Unit]((r: dom.Response) =>
      if (!r.ok) done(Left("status " + r.status.toString))
      else {
        r.arrayBuffer().`then`[Unit]((b: ArrayBuffer) => done(Right(new Int8Array(b).toArray)),
          js.defined((e: Any) => done(Left(String.valueOf(e)))): js.UndefOr[js.Function1[Any, Unit]])
        ()
      },
      js.defined((e: Any) => done(Left(String.valueOf(e)))): js.UndefOr[js.Function1[Any, Unit]])
}

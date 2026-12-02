package everyui.media

/** Why a PDF is not shown (`PdfView.problem`), each said in the view with what it offers instead (open it elsewhere or
  * save it, where the platform can). */
sealed trait PdfProblem {
  /** The words the view says, in the person's language. */
  def words: String
}

object PdfProblem {
  /** Not a PDF a renderer can read: cut short, or broken. `detail` is the renderer's own word for it, for a log. */
  case class Damaged(detail: String) extends PdfProblem {
    def words: String = everyui.i18n.Words("pdf.damaged")
  }

  /** Locked by a password, which the view does not ask for. */
  case object Encrypted extends PdfProblem {
    def words: String = everyui.i18n.Words("pdf.encrypted")
  }

  /** No renderer here: a Roku, an Apple TV without PDFKit, a Qt build without everyui-qt-pdf. */
  case object NoRenderer extends PdfProblem {
    def words: String = everyui.i18n.Words("pdf.unsupported")
  }

  /** The source could not be read: a file not there, an address that did not answer. */
  case class Unreadable(detail: String) extends PdfProblem {
    def words: String = everyui.i18n.Words("pdf.unreadable")
  }
}

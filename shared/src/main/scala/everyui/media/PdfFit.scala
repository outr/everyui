package everyui.media

/** How a PdfView sizes its pages: as wide as the view (`Width`, the default), a whole page in it (`Page`), or at the
  * view's `zoom` alone (`Zoom`, which setting the zoom chooses). */
sealed trait PdfFit

object PdfFit {
  case object Width extends PdfFit

  case object Page extends PdfFit

  case object Zoom extends PdfFit
}

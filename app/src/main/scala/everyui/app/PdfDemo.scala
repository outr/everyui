package everyui.app

import everyui.media.{PdfFit, PdfSource, PdfView}
import everyui.render.Platform
import everyui.theme.Theme
import everyui.ui

/** `demo=pdf`: the sample PDF (`SamplePdf`, three pages of coloured squares and words) in a PdfView filling the window
  * inside a margin of `margin`, for the checks of every backend. `file=damaged` gives it bytes no renderer opens;
  * `fit=page` fits a whole page; `zoom=<z>` sets a zoom; `page=<n>` goes to a page (from 0); `select=1` selects every
  * word once the document is open; `pages=<n>` makes the sample that many pages long; `unfocused=1` leaves the view
  * unfocused, for a click to focus; `src=<url>` reads it from an address instead. Logs `pdf pages <n>` once it is open,
  * `pdf page <n>` as the page at the top changes, `pdf zoom <z>` as the zoom does, `pdf problem <words>` where it
  * cannot show it, and `pdf selection <words>` (its new lines as `|`) as the selection changes. */
object PdfDemo {
  val margin: Double = 20.0

  def run(): Unit = {
    ui.backgroundColor := Theme.background()
    val view = new PdfView
    view.position.left @= margin
    view.position.top @= margin
    view.size.width := ui.size.width() - 2 * margin
    view.size.height := ui.size.height() - 2 * margin
    ui.children += view
    view.pageCount.attach(n => if (n > 0) Platform.log("pdf pages " + n.toString))
    view.page.attach(p => Platform.log("pdf page " + p.toString))
    view.zoom.attach(z => Platform.log("pdf zoom " + (math.round(z * 100.0) / 100.0).toString))
    view.problem.attach(p => p.foreach(why => Platform.log("pdf problem " + why.words)))
    view.selection.attach(s => if (s.nonEmpty) Platform.log("pdf selection " + s.replace("\n", "|")))
    if (Platform.launchArg("fit") == "page") view.fit @= PdfFit.Page
    view.pageCount.attach { n =>
      if (n > 0) {
        Platform.launchArg("zoom").toDoubleOption.foreach(z => view.zoom @= z)
        Platform.launchArg("page").toIntOption.foreach(p => view.page @= p)
        if (Platform.launchArg("select") == "1") view.selectAll()
      }
    }
    val src = Platform.launchArg("src")
    view.source @= Some(
      if (src.nonEmpty) PdfSource.Url(src)
      else PdfSource.Bytes(if (Platform.launchArg("file") == "damaged") SamplePdf.damaged
        else Platform.launchArg("pages").toIntOption.map(n => SamplePdf.pages(n)).getOrElse(SamplePdf.bytes)))
    if (Platform.launchArg("unfocused") != "1") view.focus()
  }
}

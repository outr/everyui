package everyui.app

import everyui.component.TextView
import everyui.render.Platform
import everyui.ui

/** The page webcheck's PdfCheck drives (sbt `pdfPage/pdfBundle`): `?demo=pdf` is the example's `demo=pdf` (PdfDemo, with
  * its words), anything else a line of words and no PDF, for the check that pdf.js is loaded only once one is opened.
  * The example's own web build is scala-cli's (web/project.scala); this is the part of it the check needs, linked by
  * sbt. */
object PdfPage {
  def main(args: Array[String]): Unit =
    if (Platform.launchArg("demo") == "pdf") PdfDemo.run()
    else ui.children += TextView("No PDF here")
}

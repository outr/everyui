package everyui.render

import everyui.media.PdfWord
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.text.{PDFTextStripper, TextPosition}

/** A page's words as PDFBox's text stripper reads them, in its reading order (`setSortByPosition`), each word's box the
  * letters' boxes put together, in points from the page's top left. */
object DesktopPdfWords {
  def of(doc: PDDocument, index: Int): List[PdfWord] = {
    val out = List.newBuilder[PdfWord]
    val stripper = new PDFTextStripper {
      override def writeString(text: String, positions: java.util.List[TextPosition]): Unit = {
        var word = List.empty[TextPosition]
        def flush(): Unit = if (word.nonEmpty) {
          val letters = word.reverse
          val left = letters.map(_.getXDirAdj.toDouble).min
          val right = letters.map(p => p.getXDirAdj.toDouble + p.getWidthDirAdj.toDouble).max
          val height = letters.map(_.getHeightDir.toDouble).max
          val base = letters.map(_.getYDirAdj.toDouble).max
          out += PdfWord(letters.map(_.getUnicode).mkString, left, base - height, right - left, height)
          word = Nil
        }
        val it = positions.iterator()
        while (it.hasNext) {
          val p = it.next()
          if (p.getUnicode.trim.isEmpty) flush() else word = p :: word
        }
        flush()
      }
    }
    stripper.setSortByPosition(true)
    stripper.setStartPage(index + 1)
    stripper.setEndPage(index + 1)
    stripper.getText(doc)
    out.result()
  }
}

package everyui.app

/** A small PDF made for the demos and the checks, written here so every platform has the same bytes: three pages of
  * 200 by 300 points, each with a square of its own colour (`colours`: red, green, blue) 160 points across, its top
  * left 20 points in and 20 down, and two lines of Helvetica under it, "EveryUI page <n>" and "Select me <n>", as words
  * a renderer can select. `damaged` is the start of one and nothing after it, which no renderer opens. */
object SamplePdf {
  /** Each page's square, as `rrggbb`. */
  val colours: List[String] = List("e61a1a", "1ab333", "1a33e6")
  /** A page's size, in points. */
  val pageWidth: Double = 200.0
  val pageHeight: Double = 300.0
  /** The square's box on its page, in points from the page's top left: left, top, side. */
  val square: (Double, Double, Double) = (20.0, 20.0, 160.0)

  /** The words on page `n` (from 1). */
  def words(n: Int): String = "EveryUI page " + n.toString + "\nSelect me " + n.toString

  lazy val bytes: Array[Byte] = make().getBytes("ISO-8859-1")

  lazy val damaged: Array[Byte] = "%PDF-1.4\n1 0 obj\n<< /Type /Catalog /Pages 2 0 R\nthis file is broken on purpose\n"
    .getBytes("ISO-8859-1")

  private def make(): String = {
    val fills = List("0.9 0.1 0.1", "0.1 0.7 0.2", "0.1 0.2 0.9")
    val objects = new scala.collection.mutable.ArrayBuffer[String]()
    objects += "<< /Type /Catalog /Pages 2 0 R >>"
    objects += "<< /Type /Pages /Kids [4 0 R 6 0 R 8 0 R] /Count 3 >>"
    objects += "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>"
    var n = 1
    while (n <= 3) {
      val page = 2 + 2 * n
      objects += "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 200 300] /Resources << /Font << /F1 3 0 R >> >> " +
        "/Contents " + (page + 1).toString + " 0 R >>"
      val stream = fills(n - 1) + " rg 20 120 160 160 re f BT /F1 18 Tf 0 0 0 rg 20 60 Td (EveryUI page " + n.toString +
        ") Tj ET BT /F1 12 Tf 0 0 0 rg 20 30 Td (Select me " + n.toString + ") Tj ET"
      objects += "<< /Length " + stream.length.toString + " >>\nstream\n" + stream + "\nendstream"
      n += 1
    }
    val out = new StringBuilder("%PDF-1.4\n")
    val offsets = new scala.collection.mutable.ArrayBuffer[Int]()
    var i = 0
    while (i < objects.length) {
      offsets += out.length
      out.append((i + 1).toString).append(" 0 obj\n").append(objects(i)).append("\nendobj\n")
      i += 1
    }
    val xref = out.length
    out.append("xref\n0 ").append((objects.length + 1).toString).append("\n0000000000 65535 f \n")
    offsets.foreach { o =>
      val digits = o.toString
      out.append("0" * (10 - digits.length)).append(digits).append(" 00000 n \n")
    }
    out.append("trailer\n<< /Size ").append((objects.length + 1).toString).append(" /Root 1 0 R >>\nstartxref\n")
      .append(xref.toString).append("\n%%EOF\n")
    out.toString
  }
}

package everyui.app

/** A small PDF made for the demos and the checks, written here so every platform has the same bytes: three pages
  * (`bytes`, or as many as asked: `pages`) of 200 by 300 points, each with a square of its own colour (`colours`: red,
  * green, blue, amber, purple, and from red again after the fifth) 160 points across, its top left 20 points in and 20
  * down, and two lines of Helvetica under it, "EveryUI page <n>" and "Select me <n>", as words a renderer can select.
  * `damaged` is the start of one and nothing after it, which no renderer opens. */
object SamplePdf {
  /** Each page's square, as `rrggbb`. */
  val colours: List[String] = List("e61a1a", "1ab333", "1a33e6", "e6b31a", "991ab3")
  /** A page's size, in points. */
  val pageWidth: Double = 200.0
  val pageHeight: Double = 300.0
  /** The square's box on its page, in points from the page's top left: left, top, side. */
  val square: (Double, Double, Double) = (20.0, 20.0, 160.0)

  /** The words on page `n` (from 1). */
  def words(n: Int): String = "EveryUI page " + n.toString + "\nSelect me " + n.toString

  lazy val bytes: Array[Byte] = pages(3)

  /** The same PDF with `count` pages, each as the three are, its square in the colour of its place in `colours`. */
  def pages(count: Int): Array[Byte] = make(count).getBytes("ISO-8859-1")

  lazy val damaged: Array[Byte] = "%PDF-1.4\n1 0 obj\n<< /Type /Catalog /Pages 2 0 R\nthis file is broken on purpose\n"
    .getBytes("ISO-8859-1")

  private def make(count: Int): String = {
    val fills = List("0.9 0.1 0.1", "0.1 0.7 0.2", "0.1 0.2 0.9", "0.9 0.7 0.1", "0.6 0.1 0.7")
    val numbers = (1 to count).toList
    val leaves = numbers.flatMap { n =>
      val stream = fills((n - 1) % fills.length) + " rg 20 120 160 160 re f BT /F1 18 Tf 0 0 0 rg 20 60 Td " +
        "(EveryUI page " + n.toString + ") Tj ET BT /F1 12 Tf 0 0 0 rg 20 30 Td (Select me " + n.toString + ") Tj ET"
      List("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 200 300] /Resources << /Font << /F1 3 0 R >> >> " +
        "/Contents " + (2 * n + 3).toString + " 0 R >>",
        "<< /Length " + stream.length.toString + " >>\nstream\n" + stream + "\nendstream")
    }
    val kids = numbers.map(n => (2 * n + 2).toString + " 0 R").mkString(" ")
    val objects = List("<< /Type /Catalog /Pages 2 0 R >>",
      "<< /Type /Pages /Kids [" + kids + "] /Count " + count.toString + " >>",
      "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>") ++ leaves
    // each object after the last, its offset where it starts
    var out = "%PDF-1.4\n"
    var offsets: List[Int] = Nil
    var i = 0
    while (i < objects.length) {
      offsets = offsets :+ out.length
      out = out + (i + 1).toString + " 0 obj\n" + objects(i) + "\nendobj\n"
      i += 1
    }
    val xref = out.length
    out = out + "xref\n0 " + (objects.length + 1).toString + "\n0000000000 65535 f \n"
    offsets.foreach { o =>
      val digits = o.toString
      out = out + "0000000000".substring(digits.length) + digits + " 00000 n \n"
    }
    out + "trailer\n<< /Size " + (objects.length + 1).toString + " /Root 1 0 R >>\nstartxref\n" + xref.toString + "\n%%EOF\n"
  }
}
